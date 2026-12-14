#include <stdexcept>
#include <string>
#include <variant>

#include <gtest/gtest.h>
#include <nlohmann/json.hpp>

#include "cg/hub/event_json.hpp"
#include "contract.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using nlohmann::json;

const std::string TOPIC = "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/commands";

json start() {
    return json{{"commandId", uuid(1)},
                {"type", "StartMatch"},
                {"source", "BUTTON"},
                {"payload",
                 {{"gameTypeId", uuid(7)},
                  {"mode", "TEAM"},
                  {"pointsToWin", 5},
                  {"sides", json::array({{{"side", "RED"}, {"participantId", "squad-r"}, {"displayName", "Rossi"}},
                                         {{"side", "BLUE"}, {"displayName", "Blu"}}})}}}};
}

json command(const std::string& type, const json& payload) {
    return json{{"commandId", uuid(2)}, {"type", type}, {"source", "IR"}, {"payload", payload}};
}

Command parse(const json& document, const std::string& topic = TOPIC) {
    return hub::commandFromJson(topic, document.dump());
}

Game gameOf(const json& document) {
    return std::get<StartMatch>(parse(document).action).game;
}

TEST(TableCommandJson, ReadsAStart) {
    const Command command = parse(start());

    EXPECT_EQ(command.id.value, uuid(1));
    EXPECT_EQ(command.table, REF.table);
    EXPECT_EQ(command.source, Source::Button);
    const Game game = std::get<StartMatch>(command.action).game;
    EXPECT_EQ(game.type.value, uuid(7));
    EXPECT_EQ(game.mode, GameMode::Team);
    EXPECT_EQ(game.pointsToWin, 5);
    EXPECT_EQ(game.red.participantId, "squad-r");
    EXPECT_EQ(game.red.displayName, "Rossi");
    EXPECT_EQ(game.blue.participantId, std::nullopt);
    EXPECT_EQ(game.blue.displayName, "Blu");
    EXPECT_EQ(game.tournamentMatch, std::nullopt);
}

TEST(TableCommandJson, ReadsAGoalAndTheEnd) {
    const Command goal = parse(command("ScoreGoal", {{"side", "BLUE"}}));
    EXPECT_EQ(goal.source, Source::Ir);
    EXPECT_EQ(std::get<ScoreGoal>(goal.action).side, Side::Blue);

    const Command end = parse(command("EndMatch", {{"reason", "CANCELLED"}}));
    EXPECT_EQ(std::get<EndMatch>(end.action).reason, EndReason::Cancelled);
}

TEST(TableCommandJson, TheExamplesMatchTheContract) {
    json tournament = start();
    tournament["payload"]["tournamentMatchId"] = uuid(9);

    EXPECT_NO_THROW(validate("table-command.schema.json", start().dump()));
    EXPECT_NO_THROW(validate("table-command.schema.json", tournament.dump()));
    EXPECT_NO_THROW(validate("table-command.schema.json", command("ScoreGoal", {{"side", "RED"}}).dump()));
    EXPECT_NO_THROW(validate("table-command.schema.json", command("EndMatch", {{"reason", "TIME_EXPIRED"}}).dump()));
    EXPECT_EQ(gameOf(tournament).tournamentMatch->value, uuid(9));
}

TEST(TableCommandJson, TheContractRefusesWhatTheHubRefuses) {
    json noMode = start();
    noMode["payload"].erase("mode");
    EXPECT_ANY_THROW(validate("table-command.schema.json", noMode.dump()));
    EXPECT_ANY_THROW(validate("table-command.schema.json", command("ScoreGoal", {{"reason", "CANCELLED"}}).dump()));
    EXPECT_ANY_THROW(validate("table-command.schema.json", command("EndMatch", {{"reason", "SCORE_REACHED"}}).dump()));
    EXPECT_ANY_THROW(validate("table-command.schema.json", command("Pause", json::object()).dump()));
}

TEST(TableCommandJson, TheSidesAreFoundByNameAndNotByPosition) {
    json document = start();
    json& sides = document["payload"]["sides"];
    std::swap(sides[0], sides[1]);

    const Game game = gameOf(document);

    EXPECT_EQ(game.red.displayName, "Rossi");
    EXPECT_EQ(game.blue.displayName, "Blu");
}

TEST(TableCommandJson, AnEmptyNameIsNoName) {
    json document = start();
    document["payload"]["sides"][0]["displayName"] = "";
    document["payload"]["sides"][0]["participantId"] = "";
    document["payload"]["tournamentMatchId"] = "";

    const Game game = gameOf(document);

    EXPECT_EQ(game.red.displayName, std::nullopt);
    EXPECT_EQ(game.red.participantId, std::nullopt);
    EXPECT_EQ(game.tournamentMatch, std::nullopt);
}

TEST(TableCommandJson, AMatchHasExactlyOneRedAndOneBlue) {
    json twice = start();
    twice["payload"]["sides"][1]["side"] = "RED";
    json three = start();
    three["payload"]["sides"].push_back({{"side", "BLUE"}});
    json one = start();
    one["payload"]["sides"].erase(1);

    EXPECT_THROW(parse(twice), std::invalid_argument);
    EXPECT_THROW(parse(three), std::invalid_argument);
    EXPECT_THROW(parse(one), std::invalid_argument);
}

TEST(TableCommandJson, ThePointsAreAWholeNumber) {
    json half = start();
    half["payload"]["pointsToWin"] = 2.5;
    json words = start();
    words["payload"]["pointsToWin"] = "5";

    EXPECT_THROW(parse(half), std::invalid_argument);
    EXPECT_ANY_THROW(parse(words));
}

TEST(TableCommandJson, StopsAWrongIdAtTheDoor) {
    json command = start();
    command["commandId"] = "goal-1";
    json type = start();
    type["payload"]["gameTypeId"] = "foosball";
    json tournament = start();
    tournament["payload"]["tournamentMatchId"] = "final";

    EXPECT_THROW(parse(command), std::invalid_argument);
    EXPECT_THROW(parse(type), std::invalid_argument);
    EXPECT_THROW(parse(tournament), std::invalid_argument);
}

TEST(TableCommandJson, TakesTheTableFromTheTopic) {
    const std::string other = "venues/" + REF.venue.value + "/tables/" + uuid(55) + "/commands";

    EXPECT_EQ(parse(start(), other).table.value, uuid(55));

    EXPECT_THROW(parse(start(), "venues/v/tables/one/commands"), std::invalid_argument);
    EXPECT_THROW(parse(start(), "venues/v/tables/commands"), std::invalid_argument);
    EXPECT_THROW(parse(start(), "venues/v/tables/" + uuid(55) + "/status"), std::invalid_argument);
    EXPECT_THROW(parse(start(), "venues/v/tables/" + uuid(55) + "/commandz"), std::invalid_argument);
    EXPECT_THROW(parse(start(), uuid(55) + "/commands"), std::invalid_argument);
}

TEST(TableCommandJson, RefusesWhatItDoesNotUnderstand) {
    EXPECT_ANY_THROW(hub::commandFromJson(TOPIC, "goal!"));
    EXPECT_ANY_THROW(parse(json::array()));
    EXPECT_THROW(parse(command("Pause", json::object())), std::invalid_argument);
    EXPECT_THROW(parse(command("ScoreGoal", {{"side", "GREEN"}})), std::invalid_argument);
    json source = start();
    source["source"] = "VOICE";
    EXPECT_THROW(parse(source), std::invalid_argument);
    json missing = start();
    missing.erase("commandId");
    EXPECT_ANY_THROW(parse(missing));
}

TEST(TableCommandJson, WhatItWritesItReadsBack) {
    Command start{CommandId{uuid(1)}, REF.table, Source::Emulated,
                  StartMatch{Game{GameTypeId{uuid(7)}, GameMode::Individual, 3, Player{"player-1", "Anna"},
                                  Player{std::nullopt, "Bruno"}, TournamentMatchId{uuid(9)}}}};
    const std::string topic = hub::commandTopicOf(REF.venue, REF.table);
    EXPECT_EQ(topic, TOPIC);

    const std::string document = hub::toJson(start);

    EXPECT_NO_THROW(validate("table-command.schema.json", document));
    const Command back = hub::commandFromJson(topic, document);
    EXPECT_EQ(back.id, start.id);
    EXPECT_EQ(back.table, REF.table);
    EXPECT_EQ(back.source, Source::Emulated);
    const Game game = std::get<StartMatch>(back.action).game;
    EXPECT_EQ(game.type.value, uuid(7));
    EXPECT_EQ(game.mode, GameMode::Individual);
    EXPECT_EQ(game.pointsToWin, 3);
    EXPECT_EQ(game.red.participantId, "player-1");
    EXPECT_EQ(game.blue.displayName, "Bruno");
    EXPECT_EQ(game.tournamentMatch->value, uuid(9));
}

TEST(TableCommandJson, WritesGoalsAndEnds) {
    const std::string goal = hub::toJson(Command{CommandId{uuid(2)}, REF.table, Source::Ir, ScoreGoal{Side::Blue}});
    const std::string end =
        hub::toJson(Command{CommandId{uuid(3)}, REF.table, Source::Camera, EndMatch{EndReason::TimeExpired}});

    EXPECT_NO_THROW(validate("table-command.schema.json", goal));
    EXPECT_NO_THROW(validate("table-command.schema.json", end));
    EXPECT_EQ(std::get<ScoreGoal>(hub::commandFromJson(TOPIC, goal).action).side, Side::Blue);
    EXPECT_EQ(hub::commandFromJson(TOPIC, goal).source, Source::Ir);
    EXPECT_EQ(std::get<EndMatch>(hub::commandFromJson(TOPIC, end).action).reason, EndReason::TimeExpired);
}

TEST(Uuid, IsCheckedCharacterByCharacter) {
    EXPECT_TRUE(hub::isUuid(uuid(1)));
    EXPECT_TRUE(hub::isUuid("0192F0C4-7A1E-7C3B-9D2A-0000000000A1"));
    EXPECT_FALSE(hub::isUuid(""));
    EXPECT_FALSE(hub::isUuid(uuid(1) + "0"));
    EXPECT_FALSE(hub::isUuid(uuid(1).substr(1)));
    EXPECT_FALSE(hub::isUuid("0192f0c4-7a1e-7c3b-9d2a-00000000000g"));
    EXPECT_FALSE(hub::isUuid("0192f0c4-7a1e-7c3b-9d2a0-0000000000a"));
    for (const int dash : {8, 13, 18, 23}) {
        std::string broken = uuid(1);
        broken[dash] = '0';
        EXPECT_FALSE(hub::isUuid(broken)) << dash;
    }
}

TableState playing() {
    return TableState{REF,
                      MatchId{uuid(1)},
                      Game{GameTypeId{uuid(7)}, GameMode::Team, 5, Player{"squad-r", "Rossi"},
                           Player{std::nullopt, "Blu"}, std::nullopt},
                      MatchStatus::InProgress,
                      Score{2, 1},
                      std::nullopt,
                      at(1000),
                      std::nullopt};
}

TEST(TableStatusJson, HasTheFieldsOfTheRestMatch) {
    const std::string document = hub::toJson(playing());

    EXPECT_NO_THROW(validate("table-status.schema.json", document));
    const json expected{{"id", uuid(1)},
                        {"tableId", REF.table.value},
                        {"venueId", REF.venue.value},
                        {"gameTypeId", uuid(7)},
                        {"status", "IN_PROGRESS"},
                        {"mode", "TEAM"},
                        {"pointsToWin", 5},
                        {"sides", json::array({{{"side", "RED"},
                                                {"participantId", "squad-r"},
                                                {"displayName", "Rossi"},
                                                {"score", 2}},
                                               {{"side", "BLUE"}, {"displayName", "Blu"}, {"score", 1}}})},
                        {"startedAt", "1970-01-01T00:00:01.000Z"}};
    EXPECT_EQ(json::parse(document), expected);
}

TEST(PresenceJson, FollowsTheContract) {
    EXPECT_NO_THROW(validate("hub-presence.schema.json", hub::presenceJson(true)));
    EXPECT_NO_THROW(validate("hub-presence.schema.json", hub::presenceJson(false)));
    EXPECT_EQ(json::parse(hub::presenceJson(true)), (json{{"online", true}}));
    EXPECT_EQ(json::parse(hub::presenceJson(false)), (json{{"online", false}}));
    EXPECT_ANY_THROW(validate("hub-presence.schema.json", "{}"));
    EXPECT_ANY_THROW(validate("hub-presence.schema.json", R"({"online":"yes"})"));
    EXPECT_ANY_THROW(validate("hub-presence.schema.json", R"({"online":true,"since":"now"})"));
}

TEST(PresenceJson, LivesNextToTheStatusOfTheVenue) {
    EXPECT_EQ(hub::presenceTopicOf(REF.venue), "venues/" + REF.venue.value + "/hub/presence");
}

TEST(TableStatusJson, AFinishedMatchSaysWhoWonAndWhen) {
    TableState state = playing();
    state.status = MatchStatus::Completed;
    state.winner = Side::Red;
    state.endedAt = at(61000);
    state.game.tournamentMatch = TournamentMatchId{uuid(9)};

    const std::string document = hub::toJson(state);

    EXPECT_NO_THROW(validate("table-status.schema.json", document));
    const json out = json::parse(document);
    EXPECT_EQ(out.at("status"), "COMPLETED");
    EXPECT_EQ(out.at("winnerSide"), "RED");
    EXPECT_EQ(out.at("endedAt"), "1970-01-01T00:01:01.000Z");
    EXPECT_EQ(out.at("tournamentMatchId"), uuid(9));
    state.status = MatchStatus::Cancelled;
    EXPECT_EQ(json::parse(hub::toJson(state)).at("status"), "CANCELLED");
}

TEST(TableStatusJson, EveryTableHasItsOwnTopic) {
    EXPECT_EQ(hub::statusTopicOf(playing()),
              "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/status");
}

}
}
