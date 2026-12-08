#include <chrono>
#include <stdexcept>
#include <variant>

#include <gtest/gtest.h>

#include "cg/core/table_controller.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

struct TableControllerTest : ::testing::Test {
    FakeOutbox outbox;
    FakeClock clock;
    SequenceIds ids;
    FakeListener listener;
    MatchService matches{outbox, clock, ids, listener};
    TableController controller{matches, outbox, TenantId{"tenant-9"}, VenueId{"venue-9"}};
    TableController::Time start{};
    TableId table{"table-1"};

    static Command cmd(const std::string& id, std::variant<StartMatch, ScoreGoal, EndMatch> action,
                       Source source = Source::Button, const std::string& table = "table-1") {
        return Command{CommandId{id}, TableId{table}, source, std::move(action)};
    }

    void startMatch(const std::string& id = "s", int pointsToWin = 10) {
        ASSERT_EQ(controller.handle(cmd(id, StartMatch{game(pointsToWin)}), start), Outcome::Applied);
    }

    Score score() { return matches.current(table)->score(); }
};

TEST_F(TableControllerTest, StartsAMatchOfThisVenue) {
    startMatch();

    const Event& event = outbox.batches.at(0).at(0);
    EXPECT_EQ(event.table.tenant.value, "tenant-9");
    EXPECT_EQ(event.table.venue.value, "venue-9");
    EXPECT_EQ(event.table.table, table);
    EXPECT_EQ(event.source, Source::Button);
    EXPECT_TRUE(outbox.handled(CommandId{"s"}));
}

TEST_F(TableControllerTest, AppliesGoalsAndTheEnd) {
    startMatch();

    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Blue}, Source::Camera), start), Outcome::Applied);
    EXPECT_EQ(score(), (Score{0, 1}));
    EXPECT_EQ(outbox.batches.back().at(0).source, Source::Camera);
    EXPECT_EQ(controller.handle(cmd("e", EndMatch{EndReason::TimeExpired}), start), Outcome::Applied);
    EXPECT_EQ(matches.current(table), nullptr);
    EXPECT_EQ(std::get<MatchEnded>(outbox.batches.back().at(0).payload).reason, EndReason::TimeExpired);
}

TEST_F(TableControllerTest, ACommandDeliveredTwiceCountsOnce) {
    startMatch();
    controller.handle(cmd("g", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Red}), start + 1min), Outcome::Duplicate);
    EXPECT_EQ(controller.handle(cmd("s", StartMatch{game()}), start + 1min), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{1, 0}));
}

TEST_F(TableControllerTest, ASensorCannotScoreTwiceInARow) {
    startMatch();
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Blue}, Source::Ir), start + 1999ms), Outcome::Bounce);
    EXPECT_EQ(score(), (Score{1, 0}));

    EXPECT_EQ(controller.handle(cmd("g3", ScoreGoal{Side::Blue}), start + 2s), Outcome::Applied);
    EXPECT_EQ(score(), (Score{1, 1}));
}

TEST_F(TableControllerTest, ABouncedCommandStaysIgnoredWhenItComesBack) {
    startMatch();
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);
    controller.handle(cmd("g2", ScoreGoal{Side::Red}), start + 100ms);

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Red}), start + 10s), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{1, 0}));
}

TEST_F(TableControllerTest, TheSimulatorIsNeverTakenForABounce) {
    startMatch();
    controller.handle(cmd("g1", ScoreGoal{Side::Red}, Source::Emulated), start);

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Red}, Source::Emulated), start), Outcome::Applied);
}

TEST_F(TableControllerTest, OnlyGoalsBounce) {
    startMatch();
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(controller.handle(cmd("e", EndMatch{EndReason::Cancelled}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, EveryTableHasItsOwnSensor) {
    startMatch();
    ASSERT_EQ(controller.handle(cmd("s2", StartMatch{game()}, Source::Button, "table-2"), start), Outcome::Applied);
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Red}, Source::Button, "table-2"), start), Outcome::Applied);
}

TEST_F(TableControllerTest, ANewMatchDoesNotInheritTheLastGoal) {
    startMatch("s", 1);
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);
    startMatch("s2");

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, ARefusedCommandDoesNotCountLaterEither) {
    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Red}), start), Outcome::Refused);
    startMatch();

    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Red}), start + 10s), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{0, 0}));
}

TEST_F(TableControllerTest, ARefusedGoalDoesNotStartTheBounceWindow) {
    controller.handle(cmd("g1", ScoreGoal{Side::Red}), start);
    startMatch();

    EXPECT_EQ(controller.handle(cmd("g2", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, RefusesWhatTheRulesDoNotAllow) {
    EXPECT_EQ(controller.handle(cmd("a", StartMatch{game(0)}), start), Outcome::Refused);
    EXPECT_EQ(controller.handle(cmd("b", EndMatch{EndReason::Cancelled}), start), Outcome::Refused);
    startMatch();
    EXPECT_EQ(controller.handle(cmd("c", StartMatch{game()}), start), Outcome::Refused);
    EXPECT_EQ(controller.handle(cmd("d", EndMatch{EndReason::ScoreReached}), start), Outcome::Refused);

    EXPECT_NE(matches.current(table), nullptr);
}

TEST_F(TableControllerTest, TheBounceWindowCanBeChosen) {
    TableController slow{matches, outbox, TenantId{"t"}, VenueId{"v"}, 5s};
    slow.handle(cmd("s", StartMatch{game()}), start);
    slow.handle(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(slow.handle(cmd("g2", ScoreGoal{Side::Red}), start + 4s), Outcome::Bounce);
    EXPECT_EQ(slow.handle(cmd("g3", ScoreGoal{Side::Red}), start + 5s), Outcome::Applied);
}

TEST_F(TableControllerTest, ASingleDiskErrorIsNotTakenForARefusal) {
    startMatch();
    outbox.failNext = true;

    EXPECT_THROW(controller.handle(cmd("g", ScoreGoal{Side::Red}), start), std::runtime_error);

    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, ACommandThatCannotBeStoredCanBeSentAgain) {
    startMatch();
    outbox.broken = true;
    EXPECT_THROW(controller.handle(cmd("g", ScoreGoal{Side::Red}), start), std::runtime_error);

    outbox.broken = false;

    EXPECT_EQ(controller.handle(cmd("g", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
    EXPECT_EQ(score(), (Score{1, 0}));
}

}
}
