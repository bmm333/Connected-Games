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
    FakeRandom random;
    FakeLobbyScreen lobbyScreen;
    FakeReplies replies;
    TableController::Time start{};
    TableId table{"table-1"};
    MatchService matches{outbox, clock, ids, listener};
    Lobbies lobbies{outbox, random, lobbyScreen, {table}, start};
    TableController controller{matches, lobbies, outbox, replies, TenantId{"tenant-9"}, VenueId{"venue-9"}};

    static Command cmd(const std::string& id, Action action, Source source = Source::Button,
                       const std::string& table = "table-1") {
        return Command{CommandId{id}, TableId{table}, source, std::move(action)};
    }

    Outcome venue(const Command& command, TableController::Time now) {
        return controller.handle(command, Origin::Venue, now);
    }

    Outcome cloud(const Command& command, TableController::Time now) {
        return controller.handle(command, Origin::Cloud, now);
    }

    void startMatch(const std::string& id = "s", int pointsToWin = 10) {
        ASSERT_EQ(venue(cmd(id, StartMatch{game(pointsToWin)}), start), Outcome::Applied);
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

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Blue}, Source::Camera), start), Outcome::Applied);
    EXPECT_EQ(score(), (Score{0, 1}));
    EXPECT_EQ(outbox.batches.back().at(0).source, Source::Camera);
    EXPECT_EQ(venue(cmd("e", EndMatch{EndReason::TimeExpired}), start), Outcome::Applied);
    EXPECT_EQ(matches.current(table), nullptr);
    EXPECT_EQ(std::get<MatchEnded>(outbox.batches.back().at(0).payload).reason, EndReason::TimeExpired);
}

TEST_F(TableControllerTest, ACommandDeliveredTwiceCountsOnce) {
    startMatch();
    venue(cmd("g", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}), start + 1min), Outcome::Duplicate);
    EXPECT_EQ(venue(cmd("s", StartMatch{game()}), start + 1min), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{1, 0}));
}

TEST_F(TableControllerTest, ASensorCannotScoreTwiceInARow) {
    startMatch();
    venue(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Blue}, Source::Ir), start + 1999ms), Outcome::Bounce);
    EXPECT_EQ(score(), (Score{1, 0}));

    EXPECT_EQ(venue(cmd("g3", ScoreGoal{Side::Blue}), start + 2s), Outcome::Applied);
    EXPECT_EQ(score(), (Score{1, 1}));
}

TEST_F(TableControllerTest, ABouncedCommandStaysIgnoredWhenItComesBack) {
    startMatch();
    venue(cmd("g1", ScoreGoal{Side::Red}), start);
    venue(cmd("g2", ScoreGoal{Side::Red}), start + 100ms);

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Red}), start + 10s), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{1, 0}));
}

TEST_F(TableControllerTest, TheSimulatorIsNeverTakenForABounce) {
    startMatch();
    venue(cmd("g1", ScoreGoal{Side::Red}, Source::Emulated), start);

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Red}, Source::Emulated), start), Outcome::Applied);
}

TEST_F(TableControllerTest, OnlyGoalsBounce) {
    startMatch();
    venue(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(venue(cmd("e", EndMatch{EndReason::Cancelled}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, EveryTableHasItsOwnSensor) {
    startMatch();
    ASSERT_EQ(venue(cmd("s2", StartMatch{game()}, Source::Button, "table-2"), start), Outcome::Applied);
    venue(cmd("g1", ScoreGoal{Side::Red}), start);

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Red}, Source::Button, "table-2"), start), Outcome::Applied);
}

TEST_F(TableControllerTest, ANewMatchDoesNotInheritTheLastGoal) {
    startMatch("s", 1);
    venue(cmd("g1", ScoreGoal{Side::Red}), start);
    startMatch("s2");

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, ARefusedCommandDoesNotCountLaterEither) {
    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}), start), Outcome::Refused);
    startMatch();

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}), start + 10s), Outcome::Duplicate);

    EXPECT_EQ(score(), (Score{0, 0}));
}

TEST_F(TableControllerTest, ARefusedGoalDoesNotStartTheBounceWindow) {
    venue(cmd("g1", ScoreGoal{Side::Red}), start);
    startMatch();

    EXPECT_EQ(venue(cmd("g2", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, RefusesWhatTheRulesDoNotAllow) {
    EXPECT_EQ(venue(cmd("a", StartMatch{game(0)}), start), Outcome::Refused);
    EXPECT_EQ(venue(cmd("b", EndMatch{EndReason::Cancelled}), start), Outcome::Refused);
    startMatch();
    EXPECT_EQ(venue(cmd("c", StartMatch{game()}), start), Outcome::Refused);
    EXPECT_EQ(venue(cmd("d", EndMatch{EndReason::ScoreReached}), start), Outcome::Refused);

    EXPECT_NE(matches.current(table), nullptr);
}

TEST_F(TableControllerTest, TheBounceWindowCanBeChosen) {
    TableController slow{matches, lobbies, outbox, replies, TenantId{"t"}, VenueId{"v"}, 5s};
    slow.handle(cmd("s", StartMatch{game()}), Origin::Venue, start);
    slow.handle(cmd("g1", ScoreGoal{Side::Red}), Origin::Venue, start);

    EXPECT_EQ(slow.handle(cmd("g2", ScoreGoal{Side::Red}), Origin::Venue, start + 4s), Outcome::Bounce);
    EXPECT_EQ(slow.handle(cmd("g3", ScoreGoal{Side::Red}), Origin::Venue, start + 5s), Outcome::Applied);
}

TEST_F(TableControllerTest, ASingleDiskErrorIsNotTakenForARefusal) {
    startMatch();
    outbox.failNext = true;

    EXPECT_THROW(venue(cmd("g", ScoreGoal{Side::Red}), start), std::runtime_error);

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
}

TEST_F(TableControllerTest, ACommandThatCannotBeStoredCanBeSentAgain) {
    startMatch();
    outbox.broken = true;
    EXPECT_THROW(venue(cmd("g", ScoreGoal{Side::Red}), start), std::runtime_error);

    outbox.broken = false;

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}), start + 1ms), Outcome::Applied);
    EXPECT_EQ(score(), (Score{1, 0}));
}

const Seat ANNA{"player-1", "Anna"};
const Seat BRUNO{"player-2", "Bruno"};

struct SeatsTest : TableControllerTest {
    std::string code() { return lobbies.find(table)->code(); }

    Command join(const std::string& id, Side side, const Seat& seat, const std::string& table = "table-1") {
        return cmd(id, JoinSide{side, seat, code()}, Source::App, table);
    }

    const Event& lastEvent() { return outbox.batches.back().back(); }
};

TEST_F(SeatsTest, AJoinFromTheCloudSeatsThePlayerAndIsAnswered) {
    EXPECT_EQ(cloud(join("j", Side::Blue, ANNA), start), Outcome::Applied);

    EXPECT_EQ(lobbies.find(table)->seats(), (Seats{{Side::Blue, ANNA}}));
    EXPECT_TRUE(outbox.handled(CommandId{"j"}));
    ASSERT_EQ(replies.answers.size(), 1u);
    EXPECT_EQ(replies.answers[0].command.value, "j");
    EXPECT_EQ(replies.answers[0].table, table);
    EXPECT_EQ(replies.answers[0].refusal, std::nullopt);
}

TEST_F(SeatsTest, TheNextStartGivesTheSeatsToTheSidesWithoutAParticipant) {
    cloud(join("j1", Side::Red, ANNA), start);
    cloud(join("j2", Side::Blue, BRUNO), start);
    const std::string seen = code();
    Game anonymous = game();
    anonymous.red = Player{std::nullopt, "Rossi"};

    ASSERT_EQ(venue(cmd("s", StartMatch{anonymous}), start), Outcome::Applied);

    const Game played = std::get<MatchStarted>(lastEvent().payload).game;
    EXPECT_EQ(played.red.participantId, ANNA.participantId);
    EXPECT_EQ(played.red.displayName, ANNA.displayName);
    EXPECT_EQ(played.blue.participantId, BRUNO.participantId);
    EXPECT_EQ(matches.current(table)->game().blue.participantId, BRUNO.participantId);
    EXPECT_TRUE(lobbies.find(table)->seats().empty());
    EXPECT_FALSE(outbox.seats.contains(table));
    EXPECT_NE(code(), seen);
}

TEST_F(SeatsTest, ASideChosenByTheConsoleIsKept) {
    cloud(join("j", Side::Red, ANNA), start);

    startMatch();

    const Game played = std::get<MatchStarted>(lastEvent().payload).game;
    EXPECT_EQ(played.red.participantId, "squad-r");
    EXPECT_EQ(played.blue.participantId, std::nullopt);
}

TEST_F(SeatsTest, EveryStartChangesTheCode) {
    const std::string seen = code();

    startMatch();

    EXPECT_NE(code(), seen);
}

TEST_F(SeatsTest, ARefusedStartKeepsTheSeats) {
    startMatch();
    cloud(join("j", Side::Red, ANNA), start);
    const std::string seen = code();

    EXPECT_EQ(venue(cmd("s2", StartMatch{game()}), start), Outcome::Refused);

    EXPECT_EQ(lobbies.find(table)->seats(), (Seats{{Side::Red, ANNA}}));
    EXPECT_EQ(code(), seen);
}

TEST_F(SeatsTest, PlayersCanSitForTheNextMatchWhileOneIsPlayed) {
    startMatch("s", 1);

    EXPECT_EQ(cloud(join("j", Side::Red, ANNA), start), Outcome::Applied);
    venue(cmd("g", ScoreGoal{Side::Blue}), start);
    ASSERT_EQ(venue(cmd("s2", StartMatch{Game{GameTypeId{"foosball"}, GameMode::Individual, 3, {}, {}, {}}}), start),
              Outcome::Applied);

    EXPECT_EQ(std::get<MatchStarted>(lastEvent().payload).game.red.participantId, ANNA.participantId);
}

TEST_F(SeatsTest, TheCloudCannotStartScoreOrEnd) {
    EXPECT_EQ(cloud(cmd("s", StartMatch{game()}, Source::App), start), Outcome::Refused);
    EXPECT_EQ(cloud(cmd("s2", StartMatch{game()}, Source::Button), start), Outcome::Refused);
    EXPECT_EQ(matches.current(table), nullptr);
    startMatch("s3");

    EXPECT_EQ(cloud(cmd("g", ScoreGoal{Side::Red}), start), Outcome::Refused);
    EXPECT_EQ(cloud(cmd("e", EndMatch{EndReason::Cancelled}), start), Outcome::Refused);
    EXPECT_EQ(cloud(cmd("c", ClearSeats{}), start), Outcome::Refused);

    EXPECT_EQ(matches.current(table)->score(), (Score{0, 0}));
    EXPECT_EQ(outbox.batches.size(), 1u);
    EXPECT_TRUE(replies.answers.empty());
    for (const char* id : {"s", "s2", "g", "e", "c"}) {
        EXPECT_TRUE(outbox.handled(CommandId{id})) << id;
    }
    EXPECT_EQ(cloud(cmd("g", ScoreGoal{Side::Red}), start), Outcome::Duplicate);
}

TEST_F(SeatsTest, TheVenueCannotJoinOrLeave) {
    EXPECT_EQ(venue(join("j", Side::Red, ANNA), start), Outcome::Refused);
    cloud(join("j2", Side::Red, ANNA), start);
    EXPECT_EQ(venue(cmd("l", LeaveSide{ANNA.participantId}), start), Outcome::Refused);

    EXPECT_EQ(lobbies.find(table)->seats(), (Seats{{Side::Red, ANNA}}));
    EXPECT_TRUE(outbox.handled(CommandId{"j"}));
    EXPECT_TRUE(outbox.handled(CommandId{"l"}));
    EXPECT_EQ(replies.answers.size(), 1u);
}

TEST_F(SeatsTest, TheAppCannotPlay) {
    EXPECT_EQ(venue(cmd("s", StartMatch{game()}, Source::App), start), Outcome::Refused);
    startMatch("s2");

    EXPECT_EQ(venue(cmd("g", ScoreGoal{Side::Red}, Source::App), start), Outcome::Refused);
    EXPECT_EQ(venue(cmd("e", EndMatch{EndReason::Cancelled}, Source::App), start), Outcome::Refused);

    EXPECT_EQ(outbox.batches.size(), 1u);
}

TEST_F(SeatsTest, TheConsoleClearsTheSeats) {
    cloud(join("j", Side::Red, ANNA), start);
    const std::string seen = code();

    EXPECT_EQ(venue(cmd("c", ClearSeats{}), start), Outcome::Applied);

    EXPECT_TRUE(lobbies.find(table)->seats().empty());
    EXPECT_TRUE(outbox.seats.at(table).empty());
    EXPECT_NE(code(), seen);
    EXPECT_EQ(replies.answers.size(), 1u);
    EXPECT_EQ(venue(cmd("c", ClearSeats{}), start), Outcome::Duplicate);
    EXPECT_EQ(venue(cmd("c2", ClearSeats{}, Source::Button, "table-2"), start), Outcome::Refused);
}

TEST_F(SeatsTest, ARefusedSeatIsAnsweredWithItsReasonAndCountsOnce) {
    cloud(join("j1", Side::Red, ANNA), start);

    EXPECT_EQ(cloud(join("j2", Side::Red, BRUNO), start), Outcome::Refused);
    EXPECT_EQ(cloud(cmd("j3", JoinSide{Side::Blue, BRUNO, "photo"}, Source::App), start), Outcome::Refused);
    EXPECT_EQ(cloud(join("j4", Side::Blue, ANNA), start), Outcome::Refused);
    EXPECT_EQ(cloud(cmd("l", LeaveSide{BRUNO.participantId}, Source::App), start), Outcome::Refused);
    EXPECT_EQ(cloud(join("j5", Side::Blue, BRUNO, "table-2"), start), Outcome::Refused);
    EXPECT_EQ(cloud(join("j2", Side::Blue, BRUNO), start), Outcome::Duplicate);

    ASSERT_EQ(replies.answers.size(), 6u);
    EXPECT_EQ(replies.answers[1].refusal, Refusal::SideTaken);
    EXPECT_EQ(replies.answers[2].refusal, Refusal::BadCode);
    EXPECT_EQ(replies.answers[3].refusal, Refusal::AlreadySeated);
    EXPECT_EQ(replies.answers[4].refusal, Refusal::NotSeated);
    EXPECT_EQ(replies.answers[5].refusal, Refusal::UnknownTable);
    EXPECT_EQ(replies.answers[5].table.value, "table-2");
    for (const char* id : {"j2", "j3", "j4", "l", "j5"}) {
        EXPECT_TRUE(outbox.handled(CommandId{id})) << id;
    }
    EXPECT_EQ(lobbies.find(table)->seats(), (Seats{{Side::Red, ANNA}}));
}

TEST_F(SeatsTest, APlayerLeavesFromTheCloud) {
    cloud(join("j", Side::Red, ANNA), start);

    EXPECT_EQ(cloud(cmd("l", LeaveSide{ANNA.participantId}, Source::App), start), Outcome::Applied);

    EXPECT_TRUE(lobbies.find(table)->seats().empty());
    EXPECT_EQ(replies.answers.back().refusal, std::nullopt);
    EXPECT_EQ(replies.answers.back().command.value, "l");
}

TEST_F(SeatsTest, ASeatThatCannotBeStoredIsAnsweredOnlyWhenItIs) {
    outbox.failNext = true;

    EXPECT_THROW(cloud(join("j", Side::Red, ANNA), start), std::runtime_error);
    EXPECT_TRUE(replies.answers.empty());
    EXPECT_TRUE(lobbies.find(table)->seats().empty());

    EXPECT_EQ(cloud(cmd("j", JoinSide{Side::Red, ANNA, code()}, Source::App), start), Outcome::Applied);
    EXPECT_EQ(replies.answers.size(), 1u);
}

}
}
