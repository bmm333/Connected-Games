#include <fstream>
#include <regex>
#include <stdexcept>
#include <string>
#include <variant>

#include <gtest/gtest.h>
#include <nlohmann/json-schema.hpp>
#include <nlohmann/json.hpp>

#include "cg/hub/event_json.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using nlohmann::json;
using hub::fromJson;
using hub::toJson;

json load(const std::string& name) {
    std::ifstream file(std::string(CG_SCHEMAS) + "/" + name);
    return json::parse(file);
}

void validate(const std::string& schema, const std::string& document) {
    nlohmann::json_schema::json_validator validator(
        [](const nlohmann::json_uri& uri, json& out) {
            const std::string path = uri.path();
            out = load(path.substr(path.rfind('/') + 1));
        },
        [](const std::string& format, const std::string& value) {
            static const std::regex UUID("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
            static const std::regex TIME("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
            const std::regex* rule = format == "uuid" ? &UUID : format == "date-time" ? &TIME : nullptr;
            if (rule == nullptr || !std::regex_match(value, *rule)) {
                throw std::invalid_argument("bad " + format + ": " + value);
            }
        });
    validator.set_root_schema(load(schema));
    validator.validate(json::parse(document));
}

Event fullStart() {
    return event(1, 1,
                 MatchStarted{Game{GameTypeId{uuid(7)}, GameMode::Individual, 10, Player{"player-1", "Anna"},
                                   Player{"player-2", "Bruno"}, TournamentMatchId{uuid(9)}}});
}

TEST(EventJson, TheStartMatchesItsContract) {
    const std::string document = toJson(fullStart());

    validate("match-started.schema.json", document);
    const json expected{
        {"eventId", uuid(1001)},
        {"tenantId", "tenant-a"},
        {"venueId", REF.venue.value},
        {"tableId", REF.table.value},
        {"matchId", uuid(1)},
        {"seq", 1},
        {"type", "MatchStarted"},
        {"occurredAt", "1970-01-01T00:00:01.000Z"},
        {"source", "BUTTON"},
        {"payload",
         {{"gameTypeId", uuid(7)},
          {"tournamentMatchId", uuid(9)},
          {"mode", "INDIVIDUAL"},
          {"pointsToWin", 10},
          {"sides", json::array({json{{"side", "RED"}, {"participantId", "player-1"}, {"displayName", "Anna"}},
                                 json{{"side", "BLUE"}, {"participantId", "player-2"}, {"displayName", "Bruno"}}})}}}};
    EXPECT_EQ(json::parse(document), expected);
}

TEST(EventJson, MissingOptionalFieldsAreLeftOut) {
    Event offline = event(1, 1, MatchStarted{Game{GameTypeId{uuid(7)}, GameMode::Team, 5, {}, {}, std::nullopt}});

    const std::string document = toJson(offline);

    validate("match-started.schema.json", document);
    const json payload = json::parse(document).at("payload");
    EXPECT_FALSE(payload.contains("tournamentMatchId"));
    EXPECT_EQ(payload.at("mode"), "TEAM");
    EXPECT_EQ(payload.at("sides"), json::array({json{{"side", "RED"}}, json{{"side", "BLUE"}}}));
}

TEST(EventJson, TheGoalMatchesItsContract) {
    for (const Side side : {Side::Red, Side::Blue}) {
        const std::string document = toJson(goal(1, 2, side));

        validate("goal-scored.schema.json", document);
        EXPECT_EQ(json::parse(document).at("type"), "GoalScored");
        EXPECT_EQ(json::parse(document).at("payload"), (json{{"side", side == Side::Red ? "RED" : "BLUE"}}));
    }
}

TEST(EventJson, TheEndMatchesItsContract) {
    const std::string document = toJson(event(1, 9, MatchEnded{EndReason::ScoreReached, Score{3, 5}, Side::Blue}));

    validate("match-ended.schema.json", document);
    const json expected{{"reason", "SCORE_REACHED"},
                        {"finalScore", json::array({json{{"side", "RED"}, {"score", 3}},
                                                    json{{"side", "BLUE"}, {"score", 5}}})},
                        {"winnerSide", "BLUE"}};
    EXPECT_EQ(json::parse(document).at("payload"), expected);
}

TEST(EventJson, ADrawHasNoWinnerSide) {
    const std::string document = toJson(event(1, 9, MatchEnded{EndReason::TimeExpired, Score{2, 2}, std::nullopt}));

    validate("match-ended.schema.json", document);
    EXPECT_FALSE(json::parse(document).at("payload").contains("winnerSide"));
}

TEST(EventJson, TheValidatorReallyRefusesWrongDocuments) {
    json wrong = json::parse(toJson(goal(1, 2)));
    wrong["payload"]["extra"] = 1;
    EXPECT_ANY_THROW(validate("goal-scored.schema.json", wrong.dump()));
    wrong = json::parse(toJson(goal(1, 2)));
    wrong["eventId"] = "nope";
    EXPECT_ANY_THROW(validate("goal-scored.schema.json", wrong.dump()));
}

TEST(EventJson, EverySourceAndReasonHasItsContractName) {
    const std::pair<Source, const char*> sources[] = {
        {Source::Camera, "CAMERA"}, {Source::Ir, "IR"}, {Source::Button, "BUTTON"}, {Source::Emulated, "EMULATED"}};
    for (const auto& [source, name] : sources) {
        Event one = goal(1, 2);
        one.source = source;
        EXPECT_EQ(json::parse(toJson(one)).at("source"), name);
        EXPECT_EQ(fromJson(toJson(one)).source, source);
    }
    const std::pair<EndReason, const char*> reasons[] = {{EndReason::ScoreReached, "SCORE_REACHED"},
                                                         {EndReason::TimeExpired, "TIME_EXPIRED"},
                                                         {EndReason::Cancelled, "CANCELLED"}};
    for (const auto& [reason, name] : reasons) {
        const Event end = event(1, 3, MatchEnded{reason, Score{}, std::nullopt});
        EXPECT_EQ(json::parse(toJson(end)).at("payload").at("reason"), name);
        EXPECT_EQ(std::get<MatchEnded>(fromJson(toJson(end)).payload).reason, reason);
    }
}

TEST(EventJson, TimesAreWrittenInUtcWithMilliseconds) {
    const std::pair<long long, const char*> times[] = {{0, "1970-01-01T00:00:00.000Z"},
                                                       {1796465730007, "2026-12-05T10:15:30.007Z"},
                                                       {1835481599999, "2028-02-29T23:59:59.999Z"},
                                                       {1798761600000, "2027-01-01T00:00:00.000Z"}};
    for (const auto& [millis, text] : times) {
        Event one = goal(1, 2);
        one.occurredAt = at(millis);
        EXPECT_EQ(json::parse(toJson(one)).at("occurredAt"), text);
        EXPECT_EQ(fromJson(toJson(one)).occurredAt, at(millis));
    }
}

TEST(EventJson, ReadsBackExactlyWhatItWrote) {
    const Event events[] = {fullStart(), started(2), goal(1, 2, Side::Blue),
                            event(1, 3, MatchEnded{EndReason::Cancelled, Score{4, 1}, std::nullopt}),
                            event(1, 4, MatchEnded{EndReason::TimeExpired, Score{1, 4}, Side::Blue})};
    for (const Event& original : events) {
        const Event copy = fromJson(toJson(original));
        EXPECT_EQ(toJson(copy), toJson(original));
        EXPECT_EQ(copy.id, original.id);
        EXPECT_EQ(copy.match, original.match);
        EXPECT_EQ(copy.seq, original.seq);
        EXPECT_EQ(copy.table.tenant, original.table.tenant);
        EXPECT_EQ(copy.table.venue, original.table.venue);
        EXPECT_EQ(copy.table.table, original.table.table);
        EXPECT_EQ(copy.payload.index(), original.payload.index());
    }
    const Game game = std::get<MatchStarted>(fromJson(toJson(fullStart())).payload).game;
    EXPECT_EQ(game.type.value, uuid(7));
    EXPECT_EQ(game.mode, GameMode::Individual);
    EXPECT_EQ(game.pointsToWin, 10);
    EXPECT_EQ(game.red.participantId, "player-1");
    EXPECT_EQ(game.red.displayName, "Anna");
    EXPECT_EQ(game.blue.participantId, "player-2");
    EXPECT_EQ(game.tournamentMatch->value, uuid(9));
    const Game bare = std::get<MatchStarted>(fromJson(toJson(started(2))).payload).game;
    EXPECT_EQ(bare.blue.participantId, std::nullopt);
    EXPECT_EQ(bare.tournamentMatch, std::nullopt);
}

TEST(EventJson, RefusesWhatItDoesNotKnow) {
    for (const auto& [field, value] : {std::pair<const char*, const char*>{"type", "GoalCancelled"},
                                       {"source", "PHONE"},
                                       {"occurredAt", "yesterday"}}) {
        json wrong = json::parse(toJson(goal(1, 2)));
        wrong[field] = value;
        EXPECT_THROW(fromJson(wrong.dump()), std::invalid_argument) << field;
    }
    json wrong = json::parse(toJson(goal(1, 2)));
    wrong["payload"]["side"] = "GREEN";
    EXPECT_THROW(fromJson(wrong.dump()), std::invalid_argument);
    for (const char* field : {"tenantId", "matchId", "seq", "payload"}) {
        wrong = json::parse(toJson(fullStart()));
        wrong.erase(field);
        EXPECT_ANY_THROW(fromJson(wrong.dump())) << field;
    }
    wrong = json::parse(toJson(fullStart()));
    wrong["payload"]["mode"] = "TRIPLE";
    EXPECT_THROW(fromJson(wrong.dump()), std::invalid_argument);
    wrong = json::parse(toJson(fullStart()));
    wrong["payload"]["sides"][1]["displayName"] = 7;
    EXPECT_ANY_THROW(fromJson(wrong.dump()));
    wrong = json::parse(toJson(fullStart()));
    wrong["payload"]["sides"][0]["displayName"] = 7;
    EXPECT_ANY_THROW(fromJson(wrong.dump()));
}

TEST(EventTopic, FollowsTheAsyncApiAddress) {
    EXPECT_EQ(hub::topicOf(goal(3, 2)),
              "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/matches/" + uuid(3) + "/events");
    EXPECT_EQ(hub::typeOf(started(1)), "MatchStarted");
    EXPECT_EQ(hub::typeOf(goal(1, 2)), "GoalScored");
    EXPECT_EQ(hub::typeOf(ended(1, 3)), "MatchEnded");
}

TEST(AnswerJson, ReadsWhatTheCloudSends) {
    const std::string document = json{{"venueId", REF.venue.value},
                                      {"acknowledged", json::array({uuid(1), uuid(2)})},
                                      {"rejected", json::array({json{{"eventId", uuid(3)}, {"reason", "bad side"}}})},
                                      {"processedAt", "2026-12-07T10:00:00Z"}}
                                     .dump();
    validate("events-acknowledged.schema.json", document);

    const Answer answer = hub::answerFromJson(document);

    ASSERT_EQ(answer.accepted.size(), 2u);
    EXPECT_EQ(answer.accepted[0].value, uuid(1));
    EXPECT_EQ(answer.accepted[1].value, uuid(2));
    ASSERT_EQ(answer.rejected.size(), 1u);
    EXPECT_EQ(answer.rejected[0].id.value, uuid(3));
    EXPECT_EQ(answer.rejected[0].reason, "bad side");
}

TEST(AnswerJson, TheRejectedListCanBeMissing) {
    const Answer answer = hub::answerFromJson(R"({"venueId":"v","acknowledged":[],"processedAt":"x"})");

    EXPECT_TRUE(answer.accepted.empty());
    EXPECT_TRUE(answer.rejected.empty());
}

TEST(AnswerJson, RefusesADamagedDocument) {
    EXPECT_ANY_THROW(hub::answerFromJson("not json"));
    EXPECT_ANY_THROW(hub::answerFromJson(R"({"venueId":"v"})"));
    EXPECT_ANY_THROW(hub::answerFromJson(R"({"acknowledged":[1]})"));
    EXPECT_ANY_THROW(hub::answerFromJson(R"({"acknowledged":[],"rejected":[{"eventId":"a"}]})"));
}

}
}
