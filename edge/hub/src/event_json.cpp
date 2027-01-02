#include "cg/hub/event_json.hpp"

#include <array>
#include <cctype>
#include <cstdio>
#include <stdexcept>
#include <utility>

#include <nlohmann/json.hpp>

namespace cg::hub {
namespace{
using nlohmann::json;

//same order as enums of core, and types as payload.
// nlohmann seralize takes unknown->first value in silence

constexpr std::array SIDES{"RED","BLUE"};
constexpr std::array MODES{"INDIVIDUAL","TEAM"};
constexpr std::array REASONS{"SCORE_REACHED", "TIME_EXPIRED", "CANCELLED"};
constexpr std::array SOURCES{"CAMERA", "IR", "BUTTON", "EMULATED", "APP"};
constexpr std::array TYPES{"MatchStarted", "GoalScored", "MatchEnded"};
constexpr std::array STATUSES{"IN_PROGRESS", "COMPLETED", "CANCELLED"};
constexpr std::array REFUSALS{"BAD_CODE", "SIDE_TAKEN", "ALREADY_SEATED", "NOT_SEATED", "UNKNOWN_TABLE"};

template <class Names,class E>
std::string nameOf(const Names& names,E value){
    return names.at(static_cast<std::size_t>(value));
}

template <class E,class Names>
E valueOf(const Names& names,const std::string& name){
    for(std::size_t i=0;i<names.size();i++){
        if(name==names[i]){
            return static_cast<E>(i);
        }
    }
    throw std::invalid_argument("Unknown value: " + name);
}
//RFC 3339 , built from c++20 calendar types
std::string formatTime(Instant at){
    const auto day= std::chrono::floor<std::chrono::days>(at);
    const std::chrono::year_month_day date{day};
    const std::chrono::hh_mm_ss time{at-day};
    char text[64];
    std::snprintf(text, sizeof text, "%04d-%02u-%02uT%02d:%02d:%02d.%03dZ", static_cast<int>(date.year()),
                  static_cast<unsigned>(date.month()), static_cast<unsigned>(date.day()),
                  static_cast<int>(time.hours().count()), static_cast<int>(time.minutes().count()),
                  static_cast<int>(time.seconds().count()), static_cast<int>(time.subseconds().count()));
    return text;
}
Instant parseTime(const std::string& text){
    int year=0,hour=0,minute=0,second=0,millis=0;
    unsigned month=0,day=0;
    if (std::sscanf(text.c_str(), "%d-%u-%uT%d:%d:%d.%dZ", &year, &month, &day, &hour, &minute, &second,
                    &millis) != 7) {
        throw std::invalid_argument("Not a time: " + text);
    }
    const std::chrono::sys_days date{std::chrono::year{year} / std::chrono::month{month} / std::chrono::day{day}};
    return Instant{date} + std::chrono::hours{hour} + std::chrono::minutes{minute} +
           std::chrono::seconds{second} + std::chrono::milliseconds{millis};
}
std::string text(const json& object,const char* key){
    return object.at(key).get<std::string>();
}

std::size_t characters(const std::string& value) {
    std::size_t count = 0;
    for (const char byte : value) {
        if ((static_cast<unsigned char>(byte) & 0xC0) != 0x80) {
            ++count;
        }
    }
    return count;
}

std::string bounded(const json& object, const char* key, std::size_t longest) {
    std::string value = text(object, key);
    const std::size_t length = characters(value);
    if (length < 1 || length > longest) {
        throw std::invalid_argument(std::string(key) + " must have 1 to " + std::to_string(longest) + " characters");
    }
    return value;
}

std::optional<std::string> optionalText(const json& object,const char* key){
    if(!object.contains(key)||text(object,key).empty()){
        return std::nullopt;
    }
    return text(object,key);
}
//missing opt fileds left out. never sent null
json sideJson(Side side,const Player& player){
    json out{{"side",nameOf(SIDES,side)}};
    if(player.participantId){
        out["participantId"]=*player.participantId;
    }
    if(player.displayName){
        out["displayName"]=*player.displayName;
    }
    return out;
}

//readers bellow fill one filed at a time. 
Player playerFrom(const json& side) {
    Player player;
    player.participantId = optionalText(side, "participantId");
    player.displayName = optionalText(side, "displayName");
    return player;
}

Player playerOf(const json& sides, Side side) {
    for (const json& one : sides) {
        if (text(one, "side") == nameOf(SIDES, side)) {
            return playerFrom(one);
        }
    }
    throw std::invalid_argument("A side is missing: " + nameOf(SIDES, side));
}

Game gameFrom(const json& payload) {
    const json& sides = payload.at("sides");
    if (sides.size() != 2) {
        throw std::invalid_argument("A match has two sides");
    }
    if (!payload.at("pointsToWin").is_number_integer()) {
        throw std::invalid_argument("pointsToWin must be a whole number");
    }
    Game game{};
    game.type = GameTypeId{text(payload, "gameTypeId")};
    game.mode = valueOf<GameMode>(MODES, text(payload, "mode"));
    game.pointsToWin = payload.at("pointsToWin").get<int>();
    game.red = playerOf(sides, Side::Red);
    game.blue = playerOf(sides, Side::Blue);
    if (const auto id = optionalText(payload, "tournamentMatchId")) {
        game.tournamentMatch = TournamentMatchId{*id};
    }
    return game;
}

std::string uuidOf(const std::string& value) {
    if (!isUuid(value)) {
        throw std::invalid_argument("Not a UUID: " + value);
    }
    return value;
}

std::string tableOf(const std::string& topic) {
    const std::string before = "/tables/";
    const std::string after = "/commands";
    const auto found = topic.find(before);
    if (found == std::string::npos || !topic.ends_with(after)) {
        throw std::invalid_argument("Not a command topic: " + topic);
    }
    const auto from = found + before.size();
    return uuidOf(topic.substr(from, topic.size() - after.size() - from));
}

struct PayloadJson {
    json operator()(const MatchStarted& started) const {
        const Game& game = started.game;
        json out{{"gameTypeId", game.type.value},
                 {"mode", nameOf(MODES, game.mode)},
                 {"pointsToWin", game.pointsToWin},
                 {"sides", json::array({sideJson(Side::Red, game.red), sideJson(Side::Blue, game.blue)})}};
        if (game.tournamentMatch) {
            out["tournamentMatchId"] = game.tournamentMatch->value;
        }
        return out;
    }

    json operator()(const GoalScored& goal) const {
        return json{{"side", nameOf(SIDES, goal.side)}};
    }

    json operator()(const MatchEnded& ended) const {
        const json red{{"side", "RED"}, {"score", ended.finalScore.red}};
        const json blue{{"side", "BLUE"}, {"score", ended.finalScore.blue}};
        json out{{"reason", nameOf(REASONS, ended.reason)}, {"finalScore", json::array({red, blue})}};
        if (ended.winner) {
            out["winnerSide"] = nameOf(SIDES, *ended.winner);
        }
        return out;
    }
};

struct ActionJson {
    std::pair<std::string, json> operator()(const StartMatch& start) const {
        return {"StartMatch", PayloadJson{}(MatchStarted{start.game})};
    }

    std::pair<std::string, json> operator()(const ScoreGoal& goal) const {
        return {"ScoreGoal", PayloadJson{}(GoalScored{goal.side})};
    }

    std::pair<std::string, json> operator()(const EndMatch& end) const {
        return {"EndMatch", json{{"reason", nameOf(REASONS, end.reason)}}};
    }

    std::pair<std::string, json> operator()(const ClearSeats&) const { return {"ClearSeats", json::object()}; }

    std::pair<std::string, json> operator()(const JoinSide& join) const {
        return {"JoinSide", json{{"side", nameOf(SIDES, join.side)},
                                 {"participantId", join.seat.participantId},
                                 {"displayName", join.seat.displayName},
                                 {"joinCode", join.joinCode}}};
    }

    std::pair<std::string, json> operator()(const LeaveSide& leave) const {
        return {"LeaveSide", json{{"participantId", leave.participantId}}};
    }
};

Payload payloadFrom(const std::string& type, const json& payload) {
    if (type == "MatchStarted") {
        return MatchStarted{gameFrom(payload)};
    }
    if (type == "GoalScored") {
        return GoalScored{valueOf<Side>(SIDES, text(payload, "side"))};
    }
    if (type == "MatchEnded") {
        std::optional<Side> winner;
        if (const auto side = optionalText(payload, "winnerSide")) {
            winner = valueOf<Side>(SIDES, *side);
        }
        const json& score = payload.at("finalScore");
        return MatchEnded{valueOf<EndReason>(REASONS, text(payload, "reason")),
                          Score{score.at(0).at("score").get<int>(), score.at(1).at("score").get<int>()}, winner};
    }
    throw std::invalid_argument("Unknown event type: " + type);
}

}

std::string typeOf(const Event& event) {
    return TYPES.at(event.payload.index());
}

std::string topicOf(const Event& event) {
    return "venues/" + event.table.venue.value + "/tables/" + event.table.table.value + "/matches/" +
           event.match.value + "/events";
}

std::string toJson(const Event& event) {
    const json document{{"eventId", event.id.value},
                        {"tenantId", event.table.tenant.value},
                        {"venueId", event.table.venue.value},
                        {"tableId", event.table.table.value},
                        {"matchId", event.match.value},
                        {"seq", event.seq},
                        {"type", typeOf(event)},
                        {"occurredAt", formatTime(event.occurredAt)},
                        {"source", nameOf(SOURCES, event.source)},
                        {"payload", std::visit(PayloadJson{}, event.payload)}};
    return document.dump();
}

Event fromJson(const std::string& document) {
    const json in = json::parse(document);
    Event event{};
    event.id = EventId{text(in, "eventId")};
    event.table.tenant = TenantId{text(in, "tenantId")};
    event.table.venue = VenueId{text(in, "venueId")};
    event.table.table = TableId{text(in, "tableId")};
    event.match = MatchId{text(in, "matchId")};
    event.seq = in.at("seq").get<int>();
    event.occurredAt = parseTime(text(in, "occurredAt"));
    event.source = valueOf<Source>(SOURCES, text(in, "source"));
    event.payload = payloadFrom(text(in, "type"), in.at("payload"));
    return event;
}

Answer answerFromJson(const std::string& document){
    const json in =json::parse(document);
    Answer answer;
    for (const json& id : in.at("acknowledged")) {
        answer.accepted.push_back(EventId{id.get<std::string>()});
    }
    // The schema leaves "rejected" optional.
    if (in.contains("rejected")) {
        for (const json& item : in.at("rejected")) {
            Rejection rejection;
            rejection.id = EventId{text(item, "eventId")};
            rejection.reason = text(item, "reason");
            answer.rejected.push_back(std::move(rejection));
        }
    }
    return answer;
}

bool isUuid(const std::string& value) {
    if (value.size() != 36) {
        return false;
    }
    for (std::size_t i = 0; i < value.size(); i++) {
        const bool dash = i == 8 || i == 13 || i == 18 || i == 23;
        if (dash ? value[i] != '-' : std::isxdigit(static_cast<unsigned char>(value[i])) == 0) {
            return false;
        }
    }
    return true;
}

Command commandFromJson(const std::string& topic, const std::string& document) {
    const json in = json::parse(document);
    const json& payload = in.at("payload");
    Command command{};
    command.id = CommandId{uuidOf(text(in, "commandId"))};
    command.table = TableId{tableOf(topic)};
    command.source = valueOf<Source>(SOURCES, text(in, "source"));
    const std::string type = text(in, "type");
    if (type == "StartMatch") {
        Game game = gameFrom(payload);
        uuidOf(game.type.value);
        if (game.tournamentMatch) {
            uuidOf(game.tournamentMatch->value);
        }
        command.action = StartMatch{std::move(game)};
    } else if (type == "ScoreGoal") {
        command.action = ScoreGoal{valueOf<Side>(SIDES, text(payload, "side"))};
    } else if (type == "EndMatch") {
        command.action = EndMatch{valueOf<EndReason>(REASONS, text(payload, "reason"))};
    } else if (type == "ClearSeats") {
        command.action = ClearSeats{};
    } else if (type == "JoinSide") {
        command.action = JoinSide{valueOf<Side>(SIDES, text(payload, "side")),
                                  Seat{bounded(payload, "participantId", 64), bounded(payload, "displayName", 40)},
                                  bounded(payload, "joinCode", 64)};
    } else if (type == "LeaveSide") {
        command.action = LeaveSide{bounded(payload, "participantId", 64)};
    } else {
        throw std::invalid_argument("Unknown command: " + type);
    }
    return command;
}

std::string toJson(const TableState& state) {
    json red = sideJson(Side::Red, state.game.red);
    red["score"] = state.score.red;
    json blue = sideJson(Side::Blue, state.game.blue);
    blue["score"] = state.score.blue;
    json out{{"id", state.match.value},
             {"tableId", state.table.table.value},
             {"venueId", state.table.venue.value},
             {"gameTypeId", state.game.type.value},
             {"status", nameOf(STATUSES, state.status)},
             {"mode", nameOf(MODES, state.game.mode)},
             {"pointsToWin", state.game.pointsToWin},
             {"sides", json::array({red, blue})},
             {"startedAt", formatTime(state.startedAt)}};
    if (state.game.tournamentMatch) {
        out["tournamentMatchId"] = state.game.tournamentMatch->value;
    }
    if (state.winner) {
        out["winnerSide"] = nameOf(SIDES, *state.winner);
    }
    if (state.endedAt) {
        out["endedAt"] = formatTime(*state.endedAt);
    }
    return out.dump();
}

std::string statusTopicOf(const TableState& state) {
    return "venues/" + state.table.venue.value + "/tables/" + state.table.table.value + "/status";
}

std::string toJson(const Command& command) {
    const auto [type, payload] = std::visit(ActionJson{}, command.action);
    return json{{"commandId", command.id.value},
                {"type", type},
                {"source", nameOf(SOURCES, command.source)},
                {"payload", payload}}
        .dump();
}

std::string commandTopicOf(const VenueId& venue, const TableId& table) {
    return "venues/" + venue.value + "/tables/" + table.value + "/commands";
}

std::string presenceTopicOf(const VenueId& venue) {
    return "venues/" + venue.value + "/hub/presence";
}

std::string presenceJson(bool online) {
    return json{{"online", online}}.dump();
}

std::string commandsTopicOf(const VenueId& venue) {
    return "venues/" + venue.value + "/tables/+/commands";
}

std::string ackTopicOf(const VenueId& venue) {
    return "venues/" + venue.value + "/hub/ack";
}

std::string toJson(const Lobby& lobby) {
    json seats = json::array();
    for (const auto& [side, seat] : lobby.seats()) {
        seats.push_back(json{{"side", nameOf(SIDES, side)},
                             {"participantId", seat.participantId},
                             {"displayName", seat.displayName}});
    }
    return json{{"joinCode", lobby.code()}, {"seats", seats}}.dump();
}

std::string lobbyTopicOf(const VenueId& venue, const TableId& table) {
    return "venues/" + venue.value + "/tables/" + table.value + "/lobby";
}

std::string toJson(const SeatAnswer& answer) {
    json out{{"commandId", answer.command.value},
             {"tableId", answer.table.value},
             {"outcome", answer.refusal ? "REFUSED" : "ACCEPTED"}};
    if (answer.refusal) {
        out["reason"] = nameOf(REFUSALS, *answer.refusal);
    }
    return out.dump();
}

std::string repliesTopicOf(const VenueId& venue) {
    return "venues/" + venue.value + "/hub/replies";
}

std::string toJson(const HubStatus& status) {
    json tables = json::array();
    for (const TableId& table : status.tables) {
        tables.push_back(table.value);
    }
    return json{{"version", status.version},
                {"tables", tables},
                {"pendingEvents", status.pendingEvents},
                {"localBroker", status.localBroker}}
        .dump();
}

std::string hubStatusTopicOf(const VenueId& venue) {
    return "venues/" + venue.value + "/hub/status";
}

std::string sideName(Side side) {
    return nameOf(SIDES, side);
}

Side sideNamed(const std::string& name) {
    return valueOf<Side>(SIDES, name);
}

}
