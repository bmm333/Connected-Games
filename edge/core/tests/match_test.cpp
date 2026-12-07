#include <stdexcept>
#include <variant>

#include <gtest/gtest.h>

#include "fakes.hpp"

namespace cg::test {
namespace {

std::pair<Match, Event> startMatch(Stamps& stamps, int pointsToWin = 3) {
    return Match::start(MatchId{"match-1"}, tableRef(), game(pointsToWin), Source::Emulated, stamps.stamper());
}

TEST(MatchStart, RecordsTheStartWithEverythingTheCloudNeeds) {
    Stamps stamps;
    auto [match, event] = startMatch(stamps);

    EXPECT_EQ(event.id.value, "event-1");
    EXPECT_EQ(event.occurredAt, at(1000));
    EXPECT_EQ(event.seq, 1);
    EXPECT_EQ(event.source, Source::Emulated);
    EXPECT_EQ(event.match.value, "match-1");
    EXPECT_EQ(event.table.tenant.value, "tenant-1");
    EXPECT_EQ(event.table.venue.value, "venue-1");
    EXPECT_EQ(event.table.table.value, "table-1");
    const Game& started = std::get<MatchStarted>(event.payload).game;
    EXPECT_EQ(started.type.value, "foosball");
    EXPECT_EQ(started.mode, GameMode::Team);
    EXPECT_EQ(started.pointsToWin, 3);
    EXPECT_EQ(started.red.participantId, "squad-r");
    EXPECT_EQ(started.red.displayName, "Rossi");
    EXPECT_EQ(started.blue.participantId, std::nullopt);
    EXPECT_EQ(started.blue.displayName, "Blu");
    EXPECT_EQ(started.tournamentMatch->value, "tm-7");
    EXPECT_EQ(match.id().value, "match-1");
    EXPECT_EQ(match.game().pointsToWin, 3);
    EXPECT_EQ(match.score(), (Score{0, 0}));
    EXPECT_FALSE(match.closed());
}

TEST(MatchStart, NeedsAtLeastOnePointToWin) {
    Stamps stamps;
    EXPECT_THROW(startMatch(stamps, 0), std::invalid_argument);
    EXPECT_THROW(startMatch(stamps, -1), std::invalid_argument);
    EXPECT_EQ(stamps.count, 0);
}

TEST(MatchGoal, CountsForTheScoringSideOnly) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps);

    const auto first = match.goal(Side::Red, Source::Button, stamps.stamper());
    const auto second = match.goal(Side::Blue, Source::Camera, stamps.stamper());
    match.goal(Side::Blue, Source::Camera, stamps.stamper());

    EXPECT_EQ(match.score(), (Score{1, 2}));
    ASSERT_EQ(first.size(), 1u);
    ASSERT_EQ(second.size(), 1u);
    EXPECT_EQ(first[0].seq, 2);
    EXPECT_EQ(second[0].seq, 3);
    EXPECT_EQ(first[0].id.value, "event-2");
    EXPECT_EQ(first[0].occurredAt, at(2000));
    EXPECT_EQ(first[0].source, Source::Button);
    EXPECT_EQ(second[0].source, Source::Camera);
    EXPECT_EQ(first[0].match.value, "match-1");
    EXPECT_EQ(first[0].table.table.value, "table-1");
    EXPECT_EQ(std::get<GoalScored>(first[0].payload).side, Side::Red);
    EXPECT_EQ(std::get<GoalScored>(second[0].payload).side, Side::Blue);
    EXPECT_FALSE(match.closed());
}

TEST(MatchGoal, ReachingThePointsClosesTheMatch) {
    for (const Side side : {Side::Red, Side::Blue}) {
        Stamps stamps;
        auto [match, started] = startMatch(stamps, 2);
        match.goal(side, Source::Ir, stamps.stamper());

        const auto events = match.goal(side, Source::Ir, stamps.stamper());

        ASSERT_EQ(events.size(), 2u);
        EXPECT_EQ(std::get<GoalScored>(events[0].payload).side, side);
        EXPECT_EQ(events[0].seq, 3);
        EXPECT_EQ(events[1].seq, 4);
        EXPECT_NE(events[0].id.value, events[1].id.value);
        EXPECT_EQ(events[1].source, Source::Ir);
        const auto& ended = std::get<MatchEnded>(events[1].payload);
        EXPECT_EQ(ended.reason, EndReason::ScoreReached);
        EXPECT_EQ(ended.winner, side);
        EXPECT_EQ(ended.finalScore, side == Side::Red ? (Score{2, 0}) : (Score{0, 2}));
        EXPECT_TRUE(match.closed());
    }
}

TEST(MatchGoal, OnePointGameEndsAtTheFirstGoal) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps, 1);
    EXPECT_EQ(match.goal(Side::Blue, Source::Button, stamps.stamper()).size(), 2u);
    EXPECT_TRUE(match.closed());
}

TEST(MatchEnd, TimeExpiredGivesTheMatchToTheLeader) {
    for (const Side side : {Side::Red, Side::Blue}) {
        Stamps stamps;
        auto [match, started] = startMatch(stamps);
        match.goal(side, Source::Button, stamps.stamper());

        const Event event = match.end(EndReason::TimeExpired, Source::Emulated, stamps.stamper());

        const auto& ended = std::get<MatchEnded>(event.payload);
        EXPECT_EQ(ended.reason, EndReason::TimeExpired);
        EXPECT_EQ(ended.winner, side);
        EXPECT_EQ(ended.finalScore, side == Side::Red ? (Score{1, 0}) : (Score{0, 1}));
        EXPECT_EQ(event.seq, 3);
        EXPECT_EQ(event.id.value, "event-3");
        EXPECT_EQ(event.source, Source::Emulated);
        EXPECT_TRUE(match.closed());
    }
}

TEST(MatchEnd, ATieHasNoWinner) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps);
    match.goal(Side::Red, Source::Button, stamps.stamper());
    match.goal(Side::Blue, Source::Button, stamps.stamper());

    const Event event = match.end(EndReason::TimeExpired, Source::Button, stamps.stamper());

    EXPECT_EQ(std::get<MatchEnded>(event.payload).winner, std::nullopt);
}

TEST(MatchEnd, ACancelledMatchHasNoWinner) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps);
    match.goal(Side::Red, Source::Button, stamps.stamper());

    const Event event = match.end(EndReason::Cancelled, Source::Button, stamps.stamper());

    const auto& ended = std::get<MatchEnded>(event.payload);
    EXPECT_EQ(ended.reason, EndReason::Cancelled);
    EXPECT_EQ(ended.winner, std::nullopt);
    EXPECT_EQ(ended.finalScore, (Score{1, 0}));
}

TEST(MatchEnd, CannotClaimTheScoreWasReached) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps);

    EXPECT_THROW(match.end(EndReason::ScoreReached, Source::Button, stamps.stamper()), std::invalid_argument);

    EXPECT_FALSE(match.closed());
    EXPECT_EQ(match.goal(Side::Red, Source::Button, stamps.stamper())[0].seq, 2);
}

TEST(MatchClosedState, AcceptsNothingMore) {
    Stamps stamps;
    auto [match, started] = startMatch(stamps, 1);
    match.goal(Side::Red, Source::Button, stamps.stamper());
    const int used = stamps.count;

    EXPECT_THROW(match.goal(Side::Red, Source::Button, stamps.stamper()), MatchClosed);
    EXPECT_THROW(match.end(EndReason::Cancelled, Source::Button, stamps.stamper()), MatchClosed);

    EXPECT_EQ(match.score(), (Score{1, 0}));
    EXPECT_EQ(stamps.count, used);
}

TEST(MatchReplay, RebuildsTheMatchAndKeepsCounting) {
    const auto events = history("match-9", "table-4", 2, 1);

    Match match = Match::replay(events);

    EXPECT_EQ(match.id().value, "match-9");
    EXPECT_EQ(match.score(), (Score{2, 1}));
    EXPECT_EQ(match.game().pointsToWin, 5);
    EXPECT_EQ(match.game().red.displayName, "Rossi");
    EXPECT_FALSE(match.closed());
    Stamps stamps;
    const auto next = match.goal(Side::Blue, Source::Button, stamps.stamper());
    EXPECT_EQ(next.at(0).seq, 5);
    EXPECT_EQ(next.at(0).table.table.value, "table-4");
    EXPECT_EQ(next.at(0).table.venue.value, "venue-1");
    EXPECT_EQ(next.at(0).match.value, "match-9");
    EXPECT_EQ(stamps.count, 1);
}

TEST(MatchReplay, AFinishedHistoryGivesAClosedMatch) {
    const auto events = history("match-9", "table-4", 0, 2, 2);

    Match match = Match::replay(events);

    EXPECT_TRUE(match.closed());
    EXPECT_EQ(match.score(), (Score{0, 2}));
    Stamps stamps;
    EXPECT_THROW(match.goal(Side::Blue, Source::Button, stamps.stamper()), MatchClosed);
}

TEST(MatchReplay, NeedsAHistoryThatBeginsWithTheStart) {
    auto events = history("match-9", "table-4", 1, 0);
    events.erase(events.begin());

    EXPECT_THROW(Match::replay(events), std::invalid_argument);
    EXPECT_THROW(Match::replay({}), std::invalid_argument);
}

}
}
