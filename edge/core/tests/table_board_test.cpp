#include <vector>

#include <gtest/gtest.h>

#include "cg/core/match_service.hpp"
#include "cg/core/table_board.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

struct FakeScreen : Screen {
    std::vector<TableState> shown;

    void show(const TableState& state) override { shown.push_back(state); }
};

struct TableBoardTest : ::testing::Test {
    FakeScreen screen;
    TableBoard board{screen};
    FakeOutbox outbox;
    FakeClock clock;
    SequenceIds ids;
    MatchService service{outbox, clock, ids, board};
    TableId table{"table-1"};
};

TEST_F(TableBoardTest, ShowsAMatchAsSoonAsItStarts) {
    const MatchId id = service.start(tableRef(), game(2), Source::Button, command());

    ASSERT_EQ(screen.shown.size(), 1u);
    const TableState& state = screen.shown.back();
    EXPECT_EQ(state.match, id);
    EXPECT_EQ(state.table.table, table);
    EXPECT_EQ(state.table.venue.value, "venue-1");
    EXPECT_EQ(state.game.pointsToWin, 2);
    EXPECT_EQ(state.game.red.displayName, "Rossi");
    EXPECT_EQ(state.status, MatchStatus::InProgress);
    EXPECT_EQ(state.score, (Score{0, 0}));
    EXPECT_EQ(state.winner, std::nullopt);
    EXPECT_EQ(state.startedAt, at(5000));
    EXPECT_EQ(state.endedAt, std::nullopt);
}

TEST_F(TableBoardTest, FollowsTheScore) {
    service.start(tableRef(), game(), Source::Button, command());

    service.goal(table, Side::Blue, Source::Button, command());
    service.goal(table, Side::Red, Source::Button, command());
    service.goal(table, Side::Blue, Source::Button, command());

    ASSERT_EQ(screen.shown.size(), 4u);
    EXPECT_EQ(screen.shown.back().score, (Score{1, 2}));
    EXPECT_EQ(screen.shown.back().status, MatchStatus::InProgress);
}

TEST_F(TableBoardTest, ShowsTheWinningGoalAndTheEndAtOnce) {
    service.start(tableRef(), game(1), Source::Button, command());
    clock.time = at(9000);

    service.goal(table, Side::Blue, Source::Button, command());

    ASSERT_EQ(screen.shown.size(), 2u);
    const TableState& state = screen.shown.back();
    EXPECT_EQ(state.status, MatchStatus::Completed);
    EXPECT_EQ(state.score, (Score{0, 1}));
    EXPECT_EQ(state.winner, Side::Blue);
    EXPECT_EQ(state.endedAt, at(9000));
    EXPECT_EQ(state.startedAt, at(5000));
}

TEST_F(TableBoardTest, TellsACancelledMatchFromACompletedOne) {
    service.start(tableRef(), game(), Source::Button, command());
    service.end(table, EndReason::Cancelled, Source::Button, command());
    EXPECT_EQ(screen.shown.back().status, MatchStatus::Cancelled);

    service.start(tableRef(), game(), Source::Button, command());
    EXPECT_EQ(screen.shown.back().status, MatchStatus::InProgress);
    EXPECT_EQ(screen.shown.back().endedAt, std::nullopt);
    service.end(table, EndReason::TimeExpired, Source::Button, command());
    EXPECT_EQ(screen.shown.back().status, MatchStatus::Completed);
}

TEST_F(TableBoardTest, KeepsEveryTableApart) {
    service.start(tableRef("table-1"), game(), Source::Button, command());
    service.start(tableRef("table-2"), game(), Source::Button, command());

    service.goal(TableId{"table-2"}, Side::Red, Source::Button, command());

    EXPECT_EQ(screen.shown.back().table.table.value, "table-2");
    EXPECT_EQ(screen.shown.back().score, (Score{1, 0}));

    service.goal(TableId{"table-1"}, Side::Blue, Source::Button, command());

    EXPECT_EQ(screen.shown.back().table.table.value, "table-1");
    EXPECT_EQ(screen.shown.back().score, (Score{0, 1}));
}

TEST_F(TableBoardTest, ShowsTheRestoredMatch) {
    outbox.stored = {history("match-a", "table-1", 2, 1)};
    FakeScreen after;
    TableBoard restoredBoard{after};

    MatchService restored{outbox, clock, ids, restoredBoard};

    ASSERT_EQ(after.shown.size(), 1u);
    EXPECT_EQ(after.shown[0].match.value, "match-a");
    EXPECT_EQ(after.shown[0].score, (Score{2, 1}));
}

TEST_F(TableBoardTest, TheScoreOfTheEndIsTheOfficialOne) {
    auto events = history("match-a", "table-1", 1, 0);
    Event end = events.back();
    end.seq = 3;
    end.payload = MatchEnded{EndReason::TimeExpired, Score{4, 2}, Side::Red};
    events.push_back(end);

    board.committed(events);

    EXPECT_EQ(screen.shown.back().score, (Score{4, 2}));
}

TEST_F(TableBoardTest, DoesNothingWithAnEmptyBatch) {
    board.committed({});

    EXPECT_TRUE(screen.shown.empty());
}

}
}
