#include <map>
#include <stdexcept>
#include <string>
#include <variant>
#include <vector>

#include <gtest/gtest.h>

#include "cg/sim/simulator.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using Values = std::map<std::string, std::string>;

Values minimal() {
    return {{"CG_VENUE_ID", REF.venue.value}, {"CG_TABLE_ID", REF.table.value}};
}

sim::Settings read(const Values& values) {
    return sim::settingsFrom([&](const std::string& name) {
        const auto found = values.find(name);
        return found == values.end() ? std::string() : found->second;
    });
}

Values with(Values values, const std::string& name, const std::string& value) {
    values[name] = value;
    return values;
}

struct KeyboardTest : ::testing::Test {
    SequenceIds ids;
    sim::Keyboard keyboard{REF.table, game(7), ids};
};

TEST_F(KeyboardTest, SStartsTheConfiguredGame) {
    const Command command = keyboard.press('s').value();

    EXPECT_EQ(command.table, REF.table);
    EXPECT_EQ(command.source, Source::Emulated);
    EXPECT_EQ(command.id.value, "id-1");
    EXPECT_EQ(std::get<StartMatch>(command.action).game.pointsToWin, 7);
}

TEST_F(KeyboardTest, RAndBScore) {
    EXPECT_EQ(std::get<ScoreGoal>(keyboard.press('r').value().action).side, Side::Red);
    EXPECT_EQ(std::get<ScoreGoal>(keyboard.press('b').value().action).side, Side::Blue);
}

TEST_F(KeyboardTest, TAndCEndTheMatch) {
    EXPECT_EQ(std::get<EndMatch>(keyboard.press('t').value().action).reason, EndReason::TimeExpired);
    EXPECT_EQ(std::get<EndMatch>(keyboard.press('c').value().action).reason, EndReason::Cancelled);
}

TEST_F(KeyboardTest, EveryPressIsANewCommand) {
    EXPECT_NE(keyboard.press('r').value().id, keyboard.press('r').value().id);
}

TEST_F(KeyboardTest, DSendsTheSameCommandAgain) {
    EXPECT_FALSE(keyboard.press('d').has_value());
    const Command goal = keyboard.press('b').value();

    const Command again = keyboard.press('d').value();

    EXPECT_EQ(again.id, goal.id);
    EXPECT_EQ(std::get<ScoreGoal>(again.action).side, Side::Blue);
    EXPECT_EQ(keyboard.press('d').value().id, goal.id);
}

TEST_F(KeyboardTest, OtherKeysDoNothing) {
    for (const char key : {'x', 'q', ' ', '\n', 'R'}) {
        EXPECT_FALSE(keyboard.press(key).has_value()) << key;
    }
    EXPECT_EQ(ids.count, 0);
}

TEST(SimulatorSettings, NeedsOnlyTheVenueAndTheTable) {
    const sim::Settings settings = read(minimal());

    EXPECT_EQ(settings.venue, REF.venue);
    EXPECT_EQ(settings.table, REF.table);
    EXPECT_EQ(settings.game.pointsToWin, 10);
    EXPECT_EQ(settings.game.mode, GameMode::Team);
    EXPECT_EQ(settings.game.red.displayName, "Rossi");
    EXPECT_EQ(settings.game.blue.displayName, "Blu");
    EXPECT_EQ(settings.broker.host, "127.0.0.1");
    EXPECT_EQ(settings.broker.port, 1883);
    EXPECT_EQ(settings.broker.clientId, "sim-" + REF.table.value);
    EXPECT_EQ(settings.broker.subscriptions,
              std::vector<std::string>{"venues/" + REF.venue.value + "/tables/" + REF.table.value + "/status"});
}

TEST(SimulatorSettings, TakesTheBrokerAndTheGame) {
    Values values = minimal();
    values["CG_LOCAL_HOST"] = "hub.local";
    values["CG_LOCAL_PORT"] = "1999";
    values["CG_LOCAL_USER"] = "console";
    values["CG_LOCAL_PASSWORD"] = "secret";
    values["CG_POINTS"] = "3";
    values["CG_GAME_TYPE_ID"] = uuid(42);

    const sim::Settings settings = read(values);

    EXPECT_EQ(settings.broker.host, "hub.local");
    EXPECT_EQ(settings.broker.port, 1999);
    EXPECT_EQ(settings.broker.login->username, "console");
    EXPECT_EQ(settings.game.pointsToWin, 3);
    EXPECT_EQ(settings.game.type.value, uuid(42));
}

TEST(SimulatorSettings, RefusesWhatIsWrong) {
    Values noVenue = minimal();
    noVenue.erase("CG_VENUE_ID");
    Values noTable = minimal();
    noTable.erase("CG_TABLE_ID");

    EXPECT_THROW(read(noVenue), std::invalid_argument);
    EXPECT_THROW(read(noTable), std::invalid_argument);
    EXPECT_THROW(read(with(minimal(), "CG_TABLE_ID", "one")), std::invalid_argument);
    EXPECT_THROW(read(with(minimal(), "CG_GAME_TYPE_ID", "foosball")), std::invalid_argument);
    for (const char* points : {"0", "-1", "ten", "3x"}) {
        EXPECT_THROW(read(with(minimal(), "CG_POINTS", points)), std::invalid_argument) << points;
    }
}

std::string status(const std::string& state, const std::string& extra = "") {
    return R"({"sides":[{"side":"RED","displayName":"Rossi","score":2},{"side":"BLUE","displayName":"Blu","score":1}],)"
           R"("status":")" + state + "\"" + extra + "}";
}

TEST(ScoreLine, SaysTheScoreAndHowTheMatchStands) {
    EXPECT_EQ(sim::scoreLine(status("IN_PROGRESS")), "Rossi 2 - 1 Blu   in progress");
    EXPECT_EQ(sim::scoreLine(status("CANCELLED")), "Rossi 2 - 1 Blu   cancelled");
    EXPECT_EQ(sim::scoreLine(status("COMPLETED")), "Rossi 2 - 1 Blu   finished, draw");
    EXPECT_EQ(sim::scoreLine(status("COMPLETED", R"(,"winnerSide":"RED")")),
              "Rossi 2 - 1 Blu   finished, Rossi wins");
    EXPECT_EQ(sim::scoreLine(status("COMPLETED", R"(,"winnerSide":"BLUE")")),
              "Rossi 2 - 1 Blu   finished, Blu wins");
}

TEST(ScoreLine, NamesTheSidesWithoutNamesAndSurvivesGarbage) {
    EXPECT_EQ(sim::scoreLine(R"({"sides":[{"score":0},{"score":4}],"status":"IN_PROGRESS"})"),
              "Red 0 - 4 Blue   in progress");
    EXPECT_EQ(sim::scoreLine("{}"), "Unreadable status");
    EXPECT_EQ(sim::scoreLine("not json"), "Unreadable status");
}

}
}
