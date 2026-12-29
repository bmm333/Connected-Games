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

json join() {
    return json{{"commandId", uuid(3)},
                {"type", "JoinSide"},
                {"source", "APP"},
                {"payload",
                 {{"side", "BLUE"}, {"participantId", "player-1"}, {"displayName", "Anna"}, {"joinCode", "c0de"}}}};
}

json leave() {
    return json{{"commandId", uuid(4)},
                {"type", "LeaveSide"},
                {"source", "APP"},
                {"payload", {{"participantId", "player-1"}}}};
}

json clear() {
    return json{{"commandId", uuid(5)}, {"type", "ClearSeats"}, {"source", "BUTTON"}, {"payload", json::object()}};
}

Command parse(const json& document) {
    return hub::commandFromJson(TOPIC, document.dump());
}

TEST(SeatCommandJson, TheExamplesMatchTheContract) {
    EXPECT_NO_THROW(validate("table-command.schema.json", join().dump()));
    EXPECT_NO_THROW(validate("table-command.schema.json", leave().dump()));
    EXPECT_NO_THROW(validate("table-command.schema.json", clear().dump()));
}

TEST(SeatCommandJson, ReadsAJoin) {
    const Command command = parse(join());

    EXPECT_EQ(command.id.value, uuid(3));
    EXPECT_EQ(command.table, REF.table);
    EXPECT_EQ(command.source, Source::App);
    const JoinSide seat = std::get<JoinSide>(command.action);
    EXPECT_EQ(seat.side, Side::Blue);
    EXPECT_EQ(seat.seat, (Seat{"player-1", "Anna"}));
    EXPECT_EQ(seat.joinCode, "c0de");
}

TEST(SeatCommandJson, ReadsALeaveAndAClear) {
    EXPECT_EQ(std::get<LeaveSide>(parse(leave()).action).participantId, "player-1");
    EXPECT_TRUE(std::holds_alternative<ClearSeats>(parse(clear()).action));
    EXPECT_EQ(parse(clear()).source, Source::Button);
}

TEST(SeatCommandJson, WhatItWritesItReadsBack) {
    const Command commands[] = {
        Command{CommandId{uuid(3)}, REF.table, Source::App, JoinSide{Side::Red, Seat{"player-9", "Zoe"}, "abc"}},
        Command{CommandId{uuid(4)}, REF.table, Source::App, LeaveSide{"player-9"}},
        Command{CommandId{uuid(5)}, REF.table, Source::Emulated, ClearSeats{}}};
    for (const Command& command : commands) {
        const std::string document = hub::toJson(command);

        EXPECT_NO_THROW(validate("table-command.schema.json", document)) << document;
        const Command back = hub::commandFromJson(TOPIC, document);
        EXPECT_EQ(back.id, command.id);
        EXPECT_EQ(back.source, command.source);
        EXPECT_EQ(back.action.index(), command.action.index());
    }
    const JoinSide back = std::get<JoinSide>(hub::commandFromJson(TOPIC, hub::toJson(commands[0])).action);
    EXPECT_EQ(back.side, Side::Red);
    EXPECT_EQ(back.seat, (Seat{"player-9", "Zoe"}));
    EXPECT_EQ(back.joinCode, "abc");
}

TEST(SeatCommandJson, RefusesWhatTheContractRefuses) {
    const std::pair<const char*, json> wrongs[] = {{"participantId", ""},
                                                   {"participantId", std::string(65, 'p')},
                                                   {"displayName", ""},
                                                   {"displayName", std::string(41, 'n')},
                                                   {"joinCode", ""},
                                                   {"joinCode", std::string(65, 'c')},
                                                   {"side", "GREEN"},
                                                   {"joinCode", 7}};
    for (const auto& [field, value] : wrongs) {
        json wrong = join();
        wrong["payload"][field] = value;
        EXPECT_ANY_THROW(validate("table-command.schema.json", wrong.dump())) << field << value;
        EXPECT_ANY_THROW(parse(wrong)) << field << value;
    }
    for (const char* field : {"side", "participantId", "displayName", "joinCode"}) {
        json missing = join();
        missing["payload"].erase(field);
        EXPECT_ANY_THROW(validate("table-command.schema.json", missing.dump())) << field;
        EXPECT_ANY_THROW(parse(missing)) << field;
    }
    json nobody = leave();
    nobody["payload"]["participantId"] = "";
    EXPECT_ANY_THROW(parse(nobody));
    nobody["payload"].erase("participantId");
    EXPECT_ANY_THROW(parse(nobody));
}

TEST(SeatCommandJson, TheLongestValuesAreAccepted) {
    json longest = join();
    longest["payload"]["participantId"] = std::string(64, 'p');
    longest["payload"]["displayName"] = std::string(40, 'n');
    longest["payload"]["joinCode"] = std::string(64, 'c');

    EXPECT_NO_THROW(validate("table-command.schema.json", longest.dump()));
    EXPECT_EQ(std::get<JoinSide>(parse(longest).action).seat.displayName, std::string(40, 'n'));
}

TEST(SeatCommandJson, ANameIsCountedInCharactersNotBytes) {
    std::string accented;
    for (int i = 0; i < 40; ++i) {
        accented += "\u00e8";
    }
    json document = join();
    document["payload"]["displayName"] = accented;

    EXPECT_NO_THROW(validate("table-command.schema.json", document.dump()));
    EXPECT_EQ(std::get<JoinSide>(parse(document).action).seat.displayName, accented);
    document["payload"]["displayName"] = accented + "\u00e8";
    EXPECT_ANY_THROW(parse(document));
}

Lobby seated(Random& random) {
    Lobby lobby(random, Lobby::Time{});
    lobby.join(Side::Blue, Seat{"player-2", "Bruno"}, lobby.code(), Lobby::Time{});
    lobby.join(Side::Red, Seat{"player-1", "Anna"}, lobby.code(), Lobby::Time{});
    return lobby;
}

TEST(LobbyJson, FollowsTheContract) {
    FakeRandom random;
    const Lobby lobby = seated(random);

    const std::string document = hub::toJson(lobby);

    EXPECT_NO_THROW(validate("table-lobby.schema.json", document));
    const json expected{
        {"joinCode", lobby.code()},
        {"seats", json::array({json{{"side", "RED"}, {"participantId", "player-1"}, {"displayName", "Anna"}},
                               json{{"side", "BLUE"}, {"participantId", "player-2"}, {"displayName", "Bruno"}}})}};
    EXPECT_EQ(json::parse(document), expected);
}

TEST(LobbyJson, AnEmptyLobbyHasOnlyItsCode) {
    FakeRandom random;
    const Lobby lobby(random, Lobby::Time{});

    const std::string document = hub::toJson(lobby);

    EXPECT_NO_THROW(validate("table-lobby.schema.json", document));
    EXPECT_EQ(json::parse(document), (json{{"joinCode", lobby.code()}, {"seats", json::array()}}));
}

TEST(LobbyJson, LivesNextToTheStatusOfItsTable) {
    EXPECT_EQ(hub::lobbyTopicOf(REF.venue, REF.table),
              "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/lobby");
}

TEST(SeatReplyJson, AnAcceptedSeatHasNoReason) {
    const std::string document = hub::toJson(SeatAnswer{CommandId{uuid(3)}, REF.table, std::nullopt});

    EXPECT_NO_THROW(validate("seat-reply.schema.json", document));
    EXPECT_EQ(json::parse(document),
              (json{{"commandId", uuid(3)}, {"tableId", REF.table.value}, {"outcome", "ACCEPTED"}}));
}

TEST(SeatReplyJson, ARefusalSaysWhy) {
    const std::pair<Refusal, const char*> reasons[] = {{Refusal::BadCode, "BAD_CODE"},
                                                       {Refusal::SideTaken, "SIDE_TAKEN"},
                                                       {Refusal::AlreadySeated, "ALREADY_SEATED"},
                                                       {Refusal::NotSeated, "NOT_SEATED"},
                                                       {Refusal::UnknownTable, "UNKNOWN_TABLE"}};
    for (const auto& [refusal, name] : reasons) {
        const std::string document = hub::toJson(SeatAnswer{CommandId{uuid(3)}, REF.table, refusal});

        EXPECT_NO_THROW(validate("seat-reply.schema.json", document)) << name;
        EXPECT_EQ(json::parse(document).at("outcome"), "REFUSED");
        EXPECT_EQ(json::parse(document).at("reason"), name);
    }
}

TEST(SeatReplyJson, GoesToTheCloudOfTheVenue) {
    EXPECT_EQ(hub::repliesTopicOf(REF.venue), "venues/" + REF.venue.value + "/hub/replies");
    EXPECT_EQ(hub::ackTopicOf(REF.venue), "venues/" + REF.venue.value + "/hub/ack");
    EXPECT_EQ(hub::commandsTopicOf(REF.venue), "venues/" + REF.venue.value + "/tables/+/commands");
}

TEST(SideJson, HasTheContractNames) {
    EXPECT_EQ(hub::sideName(Side::Red), "RED");
    EXPECT_EQ(hub::sideName(Side::Blue), "BLUE");
    EXPECT_EQ(hub::sideNamed("RED"), Side::Red);
    EXPECT_EQ(hub::sideNamed("BLUE"), Side::Blue);
    EXPECT_THROW(hub::sideNamed("GREEN"), std::invalid_argument);
}

}
}
