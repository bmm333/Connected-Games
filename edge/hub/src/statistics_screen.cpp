#include "cg/hub/statistics_screen.hpp"

#include <sstream>

#include <nlohmann/json.hpp>

namespace cg::hub {

VenueStats parseVenueStats(std::string_view payload) {
    const auto json = nlohmann::json::parse(payload);
    VenueStats stats{
        .venueId = json.at("venueId").get<std::string>(),
        .matches = json.at("matches").get<int>(),
        .totalPoints = json.at("totalPoints").get<int>(),
        .averageDurationSeconds = json.at("averageDurationSeconds").get<int>(),
        .lastMatchAt = json.contains("lastMatchAt")
            ? std::optional<std::string>(json.at("lastMatchAt").get<std::string>())
            : std::nullopt,
        .byGameType = {},
    };

    for (const auto& game : json.at("byGameType")) {
        stats.byGameType.push_back({
            .gameTypeId = game.at("gameTypeId").get<std::string>(),
            .matches = game.at("matches").get<int>(),
            .totalPoints = game.at("totalPoints").get<int>(),
            .averageDurationSeconds = game.at("averageDurationSeconds").get<int>(),
        });
    }

    return stats;
}

std::string renderStatisticsScreen(
    const std::optional<VenueStats>& stats,
    bool statsApiOnline,
    bool mqttOnline,
    std::string_view error) {
    std::ostringstream screen;
    screen << "\033[2J\033[H";
    screen << "STATISTICS & HISTORICAL ENTRIES\n";
    screen << "Stats API: " << (statsApiOnline ? "ONLINE" : "OFFLINE")
           << " | MQTT broker: " << (mqttOnline ? "ONLINE" : "OFFLINE") << "\n";
    screen << "============================================================\n";

    if (!stats) {
        screen << (error.empty() ? "Statistiche non ancora disponibili.\n"
                                 : "Errore Stats API: " + std::string(error) + "\n");
    } else {
        screen << "Venue: " << stats->venueId << "\n"
               << "Partite completate: " << stats->matches << "\n"
               << "Punti totali: " << stats->totalPoints << "\n"
               << "Durata media: " << stats->averageDurationSeconds << " s\n"
               << "Ultima partita: " << stats->lastMatchAt.value_or("n/d") << "\n\n"
               << "PER TIPOLOGIA\n";
        if (!error.empty()) {
            screen << "Ultimo dato ricevuto resta in memoria; refresh fallito: " << error << "\n";
        }
        if (stats->byGameType.empty()) {
            screen << "Nessun dato per tipologia.\n";
        } else {
            screen << "Game type                         Partite  Punti  Durata media\n";
            for (const auto& game : stats->byGameType) {
                screen << game.gameTypeId << "  "
                       << game.matches << "       "
                       << game.totalPoints << "      "
                       << game.averageDurationSeconds << " s\n";
            }
        }
        // TODO(#35): Resolve gameTypeId labels through Catalog when the Hub's
        // device-authenticated Catalog client is defined.
    }

    screen << "\nSTORICO PARTITE\n";
    // TODO(#35): Stats exposes participant history, but no venue-level match-history
    // endpoint or MQTT snapshot exists. Do not present future-only events as history.
    screen << "Storico venue non disponibile: endpoint da definire nel contratto Stats.\n";
    screen << "============================================================\n";
    screen << "Ctrl+C per uscire\n";
    return screen.str();
}

}  // namespace cg::hub
