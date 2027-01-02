#include <chrono>
#include <stdexcept>

#include <gtest/gtest.h>

#include "cg/core/lobbies.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

const Seat ANNA{"player-1", "Anna"};
const Seat BRUNO{"player-2", "Bruno"};

struct LobbiesTest : ::testing::Test {
    FakeOutbox store;
    FakeRandom random;
    FakeLobbyScreen screen;
    Lobbies::Time start{};
    TableId table{"table-1"};
    TableId other{"table-2"};
    Lobbies lobbies{store, random, screen, {table, other}, start};

    const Lobby& lobby(const TableId& which) { return *lobbies.find(which); }

    std::optional<Refusal> join(const Seat& seat, Side side = Side::Red, const std::string& id = "join") {
        return lobbies.join(table, side, seat, lobby(table).code(), CommandId{id}, start);
    }
};

TEST_F(LobbiesTest, ShowsTheLobbyOfEveryTableAtTheStart) {
    ASSERT_EQ(screen.shown.size(), 2u);
    EXPECT_EQ(screen.shown[0].first, table);
    EXPECT_EQ(screen.shown[1].first, other);
    EXPECT_NE(screen.shown[0].second.code(), screen.shown[1].second.code());
    EXPECT_EQ(lobbies.find(TableId{"table-3"}), nullptr);
}

TEST_F(LobbiesTest, TakesBackTheStoredSeatsOfItsTablesOnly) {
    FakeOutbox stored;
    stored.seats = {{table, Seats{{Side::Red, ANNA}}}, {TableId{"gone"}, Seats{{Side::Blue, BRUNO}}}};

    Lobbies restored{stored, random, screen, {table, other}, start};

    EXPECT_EQ(restored.find(table)->seats(), (Seats{{Side::Red, ANNA}}));
    EXPECT_TRUE(restored.find(other)->seats().empty());
    EXPECT_EQ(restored.find(TableId{"gone"}), nullptr);
}

TEST_F(LobbiesTest, ASeatIsStoredWithItsCommandAndShown) {
    EXPECT_EQ(join(ANNA, Side::Red, "join-1"), std::nullopt);

    EXPECT_EQ(store.seats.at(table), (Seats{{Side::Red, ANNA}}));
    EXPECT_TRUE(store.handled(CommandId{"join-1"}));
    EXPECT_EQ(screen.shown.back().first, table);
    EXPECT_EQ(screen.shown.back().second.seats(), (Seats{{Side::Red, ANNA}}));
    EXPECT_EQ(screen.shown.back().second.code(), lobby(table).code());
}

TEST_F(LobbiesTest, ARefusedSeatStoresAndShowsNothing) {
    join(ANNA);
    const auto shown = screen.shown.size();

    EXPECT_EQ(join(BRUNO, Side::Red, "join-2"), Refusal::SideTaken);
    EXPECT_EQ(lobbies.join(table, Side::Blue, BRUNO, "old", CommandId{"join-3"}, start), Refusal::BadCode);
    EXPECT_EQ(lobbies.leave(table, BRUNO.participantId, CommandId{"leave"}, start), Refusal::NotSeated);

    EXPECT_FALSE(store.handled(CommandId{"join-2"}));
    EXPECT_FALSE(store.handled(CommandId{"join-3"}));
    EXPECT_FALSE(store.handled(CommandId{"leave"}));
    EXPECT_EQ(screen.shown.size(), shown);
}

TEST_F(LobbiesTest, ATableThatIsNotOfTheHubIsUnknown) {
    const TableId stranger{"table-3"};

    EXPECT_EQ(lobbies.join(stranger, Side::Red, ANNA, lobby(table).code(), CommandId{"a"}, start),
              Refusal::UnknownTable);
    EXPECT_EQ(lobbies.leave(stranger, ANNA.participantId, CommandId{"b"}, start), Refusal::UnknownTable);
    EXPECT_EQ(lobbies.clear(stranger, CommandId{"c"}, start), Refusal::UnknownTable);

    EXPECT_TRUE(store.causes.empty());
}

TEST_F(LobbiesTest, EveryTableHasItsOwnCode) {
    EXPECT_EQ(lobbies.join(other, Side::Red, ANNA, lobby(table).code(), CommandId{"a"}, start), Refusal::BadCode);
    EXPECT_EQ(lobbies.join(other, Side::Red, ANNA, lobby(other).code(), CommandId{"b"}, start), std::nullopt);
    EXPECT_TRUE(lobby(table).seats().empty());
}

TEST_F(LobbiesTest, LeaveAndClearAreStoredToo) {
    join(ANNA, Side::Red, "join-1");
    join(BRUNO, Side::Blue, "join-2");

    EXPECT_EQ(lobbies.leave(table, ANNA.participantId, CommandId{"leave"}, start), std::nullopt);
    EXPECT_EQ(store.seats.at(table), (Seats{{Side::Blue, BRUNO}}));

    EXPECT_EQ(lobbies.clear(table, CommandId{"clear"}, start), std::nullopt);
    EXPECT_TRUE(store.seats.at(table).empty());
    EXPECT_TRUE(store.handled(CommandId{"clear"}));
    EXPECT_TRUE(screen.shown.back().second.seats().empty());
}

TEST_F(LobbiesTest, ASeatThatCannotBeStoredIsNotTaken) {
    const std::string code = lobby(table).code();
    const auto shown = screen.shown.size();
    store.broken = true;

    EXPECT_THROW(join(ANNA), std::runtime_error);

    EXPECT_TRUE(lobby(table).seats().empty());
    EXPECT_EQ(lobby(table).code(), code);
    EXPECT_EQ(screen.shown.size(), shown);
    store.broken = false;
    EXPECT_EQ(join(ANNA), std::nullopt);
}

TEST_F(LobbiesTest, OnlyTheLobbiesWithANewCodeAreShownAgain) {
    lobbies.clear(table, CommandId{"clear"}, start + 30s);
    const auto shown = screen.shown.size();

    lobbies.tick(start + 60s);

    ASSERT_EQ(screen.shown.size(), shown + 1);
    EXPECT_EQ(screen.shown.back().first, other);
    lobbies.tick(start + 90s);
    ASSERT_EQ(screen.shown.size(), shown + 2);
    EXPECT_EQ(screen.shown.back().first, table);
    lobbies.tick(start + 91s);
    EXPECT_EQ(screen.shown.size(), shown + 2);
}

TEST_F(LobbiesTest, AStartTakesTheSeatsAndChangesTheCode) {
    join(ANNA, Side::Red);
    join(BRUNO, Side::Blue, "join-2");
    const std::string code = lobby(table).code();

    const Game filled = lobbies.fill(table, Game{GameTypeId{"foosball"}, GameMode::Individual, 5, {}, {}, {}});
    lobbies.taken(table, start);

    EXPECT_EQ(filled.red.participantId, ANNA.participantId);
    EXPECT_EQ(filled.blue.participantId, BRUNO.participantId);
    EXPECT_TRUE(lobby(table).seats().empty());
    EXPECT_NE(lobby(table).code(), code);
    EXPECT_TRUE(screen.shown.back().second.seats().empty());
}

TEST_F(LobbiesTest, ATableWithoutLobbyPlaysAsBefore) {
    const TableId stranger{"table-3"};
    const auto shown = screen.shown.size();

    EXPECT_EQ(lobbies.fill(stranger, game()).red.participantId, game().red.participantId);
    lobbies.taken(stranger, start);

    EXPECT_EQ(screen.shown.size(), shown);
}

}
}
