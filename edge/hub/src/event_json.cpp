#include "cg/hub/event_json.hpp"

#include <array>
#include <cstdio>
#include <stdexcept>

#include <nlohmann/json.hpp>

namespace cg::hub {
namespace{
using nlohmann::json;

//same order as enums of core, and types as payload.
// nlohmann seralize takes unknown->first value in silence

constexpr std::array SIDES{"RED","BLUE"};
constexpr std::array MODES{"INDIVIDUAL","TEAM"};
constexpr std::array REASONS{"SCORE_REACHED", "TIME_EXPIRED", "CANCELLED"};
constexpr std::array SOURCES{"CAMERA", "IR", "BUTTON", "EMULATED"};
constexpr std::array TYPES{"MatchStarted", "GoalScored", "MatchEnded"};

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

std::optional<std::string> optionalText(const json& object,const char* key){
    if(!object.contains(key)){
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
Payload payloadFrom(const std::string& type, const json& payload) {
    if (type == "MatchStarted") {
        MatchStarted started{};
        Game& game = started.game;
        game.type = GameTypeId{text(payload, "gameTypeId")};
        game.mode = valueOf<GameMode>(MODES, text(payload, "mode"));
        game.pointsToWin = payload.at("pointsToWin").get<int>();
        game.red = playerFrom(payload.at("sides").at(0));
        game.blue = playerFrom(payload.at("sides").at(1));
        if (const auto id = optionalText(payload, "tournamentMatchId")) {
            game.tournamentMatch = TournamentMatchId{*id};
        }
        return started;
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

}
