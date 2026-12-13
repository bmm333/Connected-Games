#include "cg/sim/simulator.hpp"

#include <charconv>
#include <stdexcept>

#include <nlohmann/json.hpp>

#include "cg/hub/event_json.hpp"

namespace cg::sim {

namespace {
    constexpr auto DEMO_GAME = "0192f0c4-7a1e-7c3b-9d2a-000000000007";

std::string uuidSettings(const hub::Lookup& lookup,const std::string& name,const std::string& fallback= ""){
    std::string value= lookup(name);
    if(value.empty()){
        value=fallback;
    }
    if(!hub::isUuid(value)){
        throw std::invalid_argument(name + " is not a UUID: "+ value);
    }
    return value;
}

int pointsOf(const hub::Lookup& lookup) {
    const std::string value = lookup("CG_POINTS");
    if (value.empty()) {
        return 10;
    }
    int points = 0;
    const char* end = value.data() + value.size();
    const auto [stop, error] = std::from_chars(value.data(), end, points);
    if (error != std::errc{} || stop != end || points < 1) {
        throw std::invalid_argument("CG_POINTS is not a positive number: " + value);
    }
    return points;
}

}

Settings settingsFrom(const hub::Lookup& lookup) {
    Settings settings{};
    settings.venue = VenueId{uuidSettings(lookup, "CG_VENUE_ID")};
    settings.table = TableId{uuidSettings(lookup, "CG_TABLE_ID")};
    const GameTypeId type{uuidSettings(lookup, "CG_GAME_TYPE_ID", DEMO_GAME)};
    const int points = pointsOf(lookup);
    settings.game = Game{type, GameMode::Team, points, Player{std::nullopt, "Rossi"}, Player{std::nullopt, "Blu"},
                         std::nullopt};
    settings.broker = hub::localBrokerFrom(lookup);
    settings.broker.clientId = "sim-" + settings.table.value;
    settings.broker.subscription = "venues/" + settings.venue.value + "/tables/" + settings.table.value + "/status";
    return settings;
}

Keyboard::Keyboard(TableId table, Game game, IdGenerator& ids)
    : table_(std::move(table)), game_(std::move(game)), ids_(ids) {}

std::optional<Command> Keyboard::press(char key) {
    switch (key) {
        case 's':
            return make(StartMatch{game_});
        case 'r':
            return make(ScoreGoal{Side::Red});
        case 'b':
            return make(ScoreGoal{Side::Blue});
        case 't':
            return make(EndMatch{EndReason::TimeExpired});
        case 'c':
            return make(EndMatch{EndReason::Cancelled});
        case 'd':
            return last_;
        default:
            return std::nullopt;
    }
}

Command Keyboard::make(std::variant<StartMatch, ScoreGoal, EndMatch> action) {
    last_ = Command{CommandId{ids_.next()}, table_, Source::Emulated, std::move(action)};
    return *last_;
}

std::string scoreLine(const std::string& status) {
    try {
        const nlohmann::json match = nlohmann::json::parse(status);
        const auto& red = match.at("sides").at(0);
        const auto& blue = match.at("sides").at(1);
        const std::string redName = red.value("displayName", "Red");
        const std::string blueName = blue.value("displayName", "Blue");
        const std::string line = redName + " " + std::to_string(red.at("score").get<int>()) + " - " +
                                 std::to_string(blue.at("score").get<int>()) + " " + blueName;
        const std::string state = match.at("status").get<std::string>();
        if (state == "IN_PROGRESS") {
            return line + "   in progress";
        }
        if (state == "CANCELLED") {
            return line + "   cancelled";
        }
        if (!match.contains("winnerSide")) {
            return line + "   finished, draw";
        }
        return line + "   finished, " + (match.at("winnerSide") == "RED" ? redName : blueName) + " wins";
    } catch (const nlohmann::json::exception&) {
        return "Unreadable status";
    }
}

}
