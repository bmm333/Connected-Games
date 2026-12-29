#include <chrono>
#include <regex>

#include <gtest/gtest.h>

#include "cg/core/lobby.hpp"
#include "cg/core/system.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

const Seat ANNA{"player-1", "Anna"};
const Seat BRUNO{"player-2", "Bruno"};

struct LobbyTest : ::testing::Test {
    FakeRandom random;
    Lobby::Time start{};
    Lobby lobby{random, start};
};

TEST_F(LobbyTest, TheCodeIsSixteenRandomBytesInHex) {
    EXPECT_EQ(lobby.code(), codeOf(1, 2));

    SystemRandom real;
    const Lobby other(real, start);
    EXPECT_TRUE(std::regex_match(other.code(), std::regex("[0-9a-f]{32}"))) << other.code();
    EXPECT_NE(other.code(), Lobby(real, start).code());
}

TEST_F(LobbyTest, TheCodeChangesEveryMinute) {
    EXPECT_FALSE(lobby.tick(start + 59s));
    EXPECT_EQ(lobby.code(), codeOf(1, 2));

    EXPECT_TRUE(lobby.tick(start + 60s));
    EXPECT_EQ(lobby.code(), codeOf(3, 4));

    EXPECT_FALSE(lobby.tick(start + 119s));
    EXPECT_TRUE(lobby.tick(start + 120s));
    EXPECT_EQ(lobby.code(), codeOf(5, 6));
}

TEST_F(LobbyTest, ThePreviousCodeIsStillAccepted) {
    lobby.tick(start + 60s);

    EXPECT_EQ(lobby.join(Side::Red, ANNA, codeOf(1, 2), start + 61s), std::nullopt);
    EXPECT_EQ(lobby.seats().at(Side::Red), ANNA);
}

TEST_F(LobbyTest, AnOlderCodeIsRefused) {
    lobby.tick(start + 60s);
    lobby.tick(start + 120s);

    EXPECT_EQ(lobby.join(Side::Red, ANNA, codeOf(1, 2), start + 121s), Refusal::BadCode);
    EXPECT_EQ(lobby.join(Side::Red, ANNA, codeOf(3, 4), start + 121s), std::nullopt);
}

TEST_F(LobbyTest, AnEmptyOrMadeUpCodeIsRefused) {
    EXPECT_EQ(lobby.join(Side::Red, ANNA, "", start), Refusal::BadCode);
    EXPECT_EQ(lobby.join(Side::Red, ANNA, codeOf(9, 9), start), Refusal::BadCode);
    EXPECT_EQ(lobby.join(Side::Red, ANNA, codeOf(1, 2).substr(1), start), Refusal::BadCode);

    EXPECT_TRUE(lobby.seats().empty());
}

TEST_F(LobbyTest, ASeatChangesTheCodeAndRestartsItsMinute) {
    lobby.join(Side::Red, ANNA, codeOf(1, 2), start + 30s);

    EXPECT_EQ(lobby.code(), codeOf(3, 4));
    EXPECT_FALSE(lobby.tick(start + 89s));
    EXPECT_TRUE(lobby.tick(start + 90s));
}

TEST_F(LobbyTest, TwoSeatChangesMakeTheFirstCodeUseless) {
    const std::string photo = lobby.code();
    lobby.join(Side::Red, ANNA, photo, start);
    lobby.leave(ANNA.participantId, start);

    EXPECT_EQ(lobby.join(Side::Blue, BRUNO, photo, start), Refusal::BadCode);
}

TEST_F(LobbyTest, ATakenSideIsRefused) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    const std::string code = lobby.code();

    EXPECT_EQ(lobby.join(Side::Red, BRUNO, code, start), Refusal::SideTaken);

    EXPECT_EQ(lobby.seats().at(Side::Red), ANNA);
    EXPECT_EQ(lobby.code(), code);
}

TEST_F(LobbyTest, APlayerSitsOnlyOnce) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);

    EXPECT_EQ(lobby.join(Side::Blue, ANNA, lobby.code(), start), Refusal::AlreadySeated);
    EXPECT_EQ(lobby.join(Side::Red, ANNA, lobby.code(), start), Refusal::AlreadySeated);
    EXPECT_EQ(lobby.join(Side::Blue, Seat{ANNA.participantId, "Another name"}, lobby.code(), start),
              Refusal::AlreadySeated);

    EXPECT_EQ(lobby.seats().size(), 1u);
}

TEST_F(LobbyTest, TwoPlayersFillBothSides) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);

    EXPECT_EQ(lobby.join(Side::Blue, BRUNO, lobby.code(), start), std::nullopt);

    EXPECT_EQ(lobby.seats(), (Seats{{Side::Red, ANNA}, {Side::Blue, BRUNO}}));
}

TEST_F(LobbyTest, APlayerLeavesItsSeat) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    lobby.join(Side::Blue, BRUNO, lobby.code(), start);
    const std::string code = lobby.code();

    EXPECT_EQ(lobby.leave(ANNA.participantId, start), std::nullopt);

    EXPECT_EQ(lobby.seats(), (Seats{{Side::Blue, BRUNO}}));
    EXPECT_NE(lobby.code(), code);
    EXPECT_EQ(lobby.join(Side::Red, ANNA, lobby.code(), start), std::nullopt);
}

TEST_F(LobbyTest, OnlyASeatedPlayerCanLeave) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    const std::string code = lobby.code();

    EXPECT_EQ(lobby.leave(BRUNO.participantId, start), Refusal::NotSeated);

    EXPECT_EQ(lobby.seats().size(), 1u);
    EXPECT_EQ(lobby.code(), code);
}

TEST_F(LobbyTest, ClearFreesBothSeatsAndChangesTheCode) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    lobby.join(Side::Blue, BRUNO, lobby.code(), start);
    const std::string code = lobby.code();

    lobby.clear(start);

    EXPECT_TRUE(lobby.seats().empty());
    EXPECT_NE(lobby.code(), code);
}

TEST_F(LobbyTest, ClearChangesTheCodeAlsoWithNobodySeated) {
    lobby.clear(start);

    EXPECT_EQ(lobby.code(), codeOf(3, 4));
}

TEST_F(LobbyTest, TheSeatsGoToTheSidesWithoutAParticipant) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    lobby.join(Side::Blue, BRUNO, lobby.code(), start);

    const Game filled = lobby.fill(game());

    EXPECT_EQ(filled.red.participantId, "squad-r");
    EXPECT_EQ(filled.red.displayName, "Rossi");
    EXPECT_EQ(filled.blue.participantId, BRUNO.participantId);
    EXPECT_EQ(filled.blue.displayName, BRUNO.displayName);
    EXPECT_EQ(filled.pointsToWin, game().pointsToWin);
    EXPECT_EQ(filled.tournamentMatch, game().tournamentMatch);
}

TEST_F(LobbyTest, AnEmptySeatLeavesTheSideAsItIs) {
    lobby.join(Side::Red, ANNA, lobby.code(), start);
    Game anonymous = game();
    anonymous.red = Player{std::nullopt, "Rossi"};

    const Game filled = lobby.fill(anonymous);

    EXPECT_EQ(filled.red.participantId, ANNA.participantId);
    EXPECT_EQ(filled.red.displayName, ANNA.displayName);
    EXPECT_EQ(filled.blue.participantId, std::nullopt);
    EXPECT_EQ(filled.blue.displayName, "Blu");
}

TEST_F(LobbyTest, StartsWithTheSeatsItIsGiven) {
    const Lobby restored(random, start, Seats{{Side::Blue, BRUNO}});

    EXPECT_EQ(restored.seats(), (Seats{{Side::Blue, BRUNO}}));
}

}
}
