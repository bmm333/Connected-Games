#include <set>
#include <stdexcept>
#include <variant>

#include <gtest/gtest.h>

#include "cg/core/match_service.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

struct MatchServiceTest : ::testing::Test {
    FakeOutbox outbox;
    FakeClock clock;
    SequenceIds ids;
    FakeListener listener;
    MatchService service{outbox, clock, ids, listener};
    TableId table{"table-1"};
};

TEST_F(MatchServiceTest, StartStoresTheStartEventAndOccupiesTheTable) {
    const MatchId id = service.start(tableRef(), game(), Source::Emulated, command());

    ASSERT_EQ(outbox.batches.size(), 1u);
    ASSERT_EQ(outbox.batches[0].size(), 1u);
    const Event& event = outbox.batches[0][0];
    EXPECT_TRUE(std::holds_alternative<MatchStarted>(event.payload));
    EXPECT_EQ(event.match, id);
    EXPECT_EQ(event.occurredAt, at(5000));
    EXPECT_EQ(event.source, Source::Emulated);
    EXPECT_NE(event.id.value, id.value);
    EXPECT_FALSE(id.value.empty());
    ASSERT_NE(service.current(table), nullptr);
    EXPECT_EQ(service.current(table)->id(), id);
}

TEST_F(MatchServiceTest, AnEmptyTableHasNoMatch) {
    EXPECT_EQ(service.current(table), nullptr);
    EXPECT_THROW(service.goal(table, Side::Red, Source::Button, command()), NoActiveMatch);
    EXPECT_THROW(service.end(table, EndReason::Cancelled, Source::Button, command()), NoActiveMatch);
    EXPECT_TRUE(outbox.batches.empty());
}

TEST_F(MatchServiceTest, ABusyTableRefusesASecondMatch) {
    const MatchId first = service.start(tableRef(), game(), Source::Button, command());

    EXPECT_THROW(service.start(tableRef(), game(), Source::Button, command()), TableBusy);

    EXPECT_EQ(outbox.batches.size(), 1u);
    EXPECT_EQ(service.current(table)->id(), first);
}

TEST_F(MatchServiceTest, TablesAreIndependent) {
    const MatchId one = service.start(tableRef("table-1"), game(), Source::Button, command());
    const MatchId two = service.start(tableRef("table-2"), game(), Source::Button, command());

    service.goal(TableId{"table-2"}, Side::Blue, Source::Button, command());

    EXPECT_NE(one, two);
    EXPECT_EQ(service.current(table)->score(), (Score{0, 0}));
    EXPECT_EQ(service.current(TableId{"table-2"})->score(), (Score{0, 1}));
    EXPECT_EQ(outbox.batches.back()[0].match, two);
}

TEST_F(MatchServiceTest, GoalStoresTheEventAndMovesTheScore) {
    service.start(tableRef(), game(), Source::Button, command());
    clock.time = at(9000);

    const Score score = service.goal(table, Side::Red, Source::Camera, command());

    EXPECT_EQ(score, (Score{1, 0}));
    EXPECT_EQ(service.current(table)->score(), (Score{1, 0}));
    const Event& event = outbox.batches.back().at(0);
    EXPECT_EQ(event.seq, 2);
    EXPECT_EQ(event.occurredAt, at(9000));
    EXPECT_EQ(event.source, Source::Camera);
}

TEST_F(MatchServiceTest, TheWinningGoalIsStoredWithTheEndInOneBatchAndFreesTheTable) {
    const MatchId first = service.start(tableRef(), game(1), Source::Button, command());

    const Score score = service.goal(table, Side::Blue, Source::Button, command());

    EXPECT_EQ(score, (Score{0, 1}));
    ASSERT_EQ(outbox.batches.size(), 2u);
    ASSERT_EQ(outbox.batches[1].size(), 2u);
    EXPECT_TRUE(std::holds_alternative<GoalScored>(outbox.batches[1][0].payload));
    EXPECT_TRUE(std::holds_alternative<MatchEnded>(outbox.batches[1][1].payload));
    EXPECT_EQ(service.current(table), nullptr);
    EXPECT_NE(service.start(tableRef(), game(), Source::Button, command()), first);
}

TEST_F(MatchServiceTest, EndStoresTheEventAndFreesTheTable) {
    service.start(tableRef(), game(), Source::Button, command());
    service.goal(table, Side::Red, Source::Button, command());

    const Score score = service.end(table, EndReason::TimeExpired, Source::Emulated, command());

    EXPECT_EQ(score, (Score{1, 0}));
    const Event& event = outbox.batches.back().at(0);
    EXPECT_EQ(std::get<MatchEnded>(event.payload).reason, EndReason::TimeExpired);
    EXPECT_EQ(event.source, Source::Emulated);
    EXPECT_EQ(event.seq, 3);
    EXPECT_EQ(service.current(table), nullptr);
}

TEST_F(MatchServiceTest, EveryEventHasItsOwnId) {
    service.start(tableRef(), game(1), Source::Button, command());
    service.goal(table, Side::Red, Source::Button, command());

    std::set<std::string> seen;
    for (const auto& batch : outbox.batches) {
        for (const auto& event : batch) {
            seen.insert(event.id.value);
        }
    }
    EXPECT_EQ(seen.size(), 3u);
}

TEST_F(MatchServiceTest, AStartThatIsNotStoredDoesNotHappen) {
    outbox.broken = true;
    EXPECT_THROW(service.start(tableRef(), game(), Source::Button, command()), std::runtime_error);
    EXPECT_EQ(service.current(table), nullptr);

    outbox.broken = false;
    service.start(tableRef(), game(), Source::Button, command());
    EXPECT_EQ(outbox.batches.at(0).at(0).seq, 1);
}

TEST_F(MatchServiceTest, AGoalThatIsNotStoredDoesNotCountAndLeavesNoGap) {
    service.start(tableRef(), game(), Source::Button, command());
    outbox.broken = true;

    EXPECT_THROW(service.goal(table, Side::Red, Source::Button, command()), std::runtime_error);
    EXPECT_EQ(service.current(table)->score(), (Score{0, 0}));

    outbox.broken = false;
    service.goal(table, Side::Red, Source::Button, command());
    EXPECT_EQ(outbox.batches.back().at(0).seq, 2);
    EXPECT_EQ(service.current(table)->score(), (Score{1, 0}));
}

TEST_F(MatchServiceTest, AWinningGoalThatIsNotStoredKeepsTheMatchOpen) {
    service.start(tableRef(), game(1), Source::Button, command());
    outbox.broken = true;

    EXPECT_THROW(service.goal(table, Side::Red, Source::Button, command()), std::runtime_error);

    ASSERT_NE(service.current(table), nullptr);
    EXPECT_FALSE(service.current(table)->closed());
}

TEST_F(MatchServiceTest, AnEndThatIsNotStoredKeepsTheMatchOpen) {
    service.start(tableRef(), game(), Source::Button, command());
    outbox.broken = true;

    EXPECT_THROW(service.end(table, EndReason::Cancelled, Source::Button, command()), std::runtime_error);

    ASSERT_NE(service.current(table), nullptr);
    EXPECT_FALSE(service.current(table)->closed());
}

TEST_F(MatchServiceTest, AnInvalidGameLeavesTheTableFree) {
    EXPECT_THROW(service.start(tableRef(), game(0), Source::Button, command()), std::invalid_argument);
    EXPECT_EQ(service.current(table), nullptr);
    EXPECT_TRUE(outbox.batches.empty());
}

TEST_F(MatchServiceTest, ANewServiceTakesBackTheOpenMatches) {
    outbox.stored = {history("match-a", "table-1", 2, 0), history("match-b", "table-2", 0, 1)};

    MatchService restored{outbox, clock, ids, listener};

    ASSERT_NE(restored.current(table), nullptr);
    ASSERT_NE(restored.current(TableId{"table-2"}), nullptr);
    EXPECT_EQ(restored.current(table)->id().value, "match-a");
    EXPECT_EQ(restored.current(table)->score(), (Score{2, 0}));
    EXPECT_EQ(restored.current(TableId{"table-2"})->score(), (Score{0, 1}));
    EXPECT_THROW(restored.start(tableRef("table-1"), game(), Source::Button, command()), TableBusy);
    EXPECT_TRUE(outbox.batches.empty());
    restored.goal(table, Side::Red, Source::Button, command());
    EXPECT_EQ(outbox.batches.back().at(0).seq, 4);
}

TEST_F(MatchServiceTest, AServiceThatCannotReadTheOutboxDoesNotStart) {
    outbox.unreadable = true;

    EXPECT_THROW((MatchService{outbox, clock, ids, listener}), std::runtime_error);
}

TEST_F(MatchServiceTest, TheCommandIsStoredWithTheEventsItCaused) {
    service.start(tableRef(), game(1), Source::Button, CommandId{"start-1"});
    service.goal(table, Side::Red, Source::Button, CommandId{"goal-1"});

    EXPECT_EQ(outbox.causes, (std::set<std::string>{"start-1", "goal-1"}));
}

TEST_F(MatchServiceTest, TheListenerIsToldWhatWasStored) {
    service.start(tableRef(), game(1), Source::Button, command());
    service.goal(table, Side::Red, Source::Button, command());

    ASSERT_EQ(listener.batches.size(), 2u);
    EXPECT_EQ(listener.batches[0].at(0).id, outbox.batches[0].at(0).id);
    ASSERT_EQ(listener.batches[1].size(), 2u);
    EXPECT_EQ(listener.batches[1][1].id, outbox.batches[1].at(1).id);
}

TEST_F(MatchServiceTest, TheListenerHearsNothingThatWasNotStored) {
    service.start(tableRef(), game(), Source::Button, command());
    outbox.broken = true;

    EXPECT_THROW(service.goal(table, Side::Red, Source::Button, command()), std::runtime_error);
    EXPECT_THROW(service.start(tableRef("table-2"), game(), Source::Button, command()), std::runtime_error);

    EXPECT_EQ(listener.batches.size(), 1u);
}

TEST_F(MatchServiceTest, AFailingScreenDoesNotLoseWhatWasStored) {
    struct Broken : MatchListener {
        void committed(const std::vector<Event>&) override { throw std::runtime_error("screen"); }
    } broken;
    MatchService fragile{outbox, clock, ids, broken};

    EXPECT_THROW(fragile.start(tableRef(), game(), Source::Button, command()), std::runtime_error);
    ASSERT_NE(fragile.current(table), nullptr);
    EXPECT_THROW(fragile.goal(table, Side::Red, Source::Button, command()), std::runtime_error);

    EXPECT_EQ(fragile.current(table)->score(), (Score{1, 0}));
}

TEST_F(MatchServiceTest, TheListenerHearsTheRestoredMatches) {
    outbox.stored = {history("match-a", "table-1", 2, 0)};

    MatchService restored{outbox, clock, ids, listener};

    ASSERT_EQ(listener.batches.size(), 1u);
    EXPECT_EQ(listener.batches[0].size(), 3u);
}

}
}
