#pragma once

#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace cg::hub {

struct GameTypeStats {
    std::string gameTypeId;
    int matches;
    int totalPoints;
    int averageDurationSeconds;
};

struct VenueStats {
    std::string venueId;
    int matches;
    int totalPoints;
    int averageDurationSeconds;
    std::optional<std::string> lastMatchAt;
    std::vector<GameTypeStats> byGameType;
};

VenueStats parseVenueStats(std::string_view payload);

std::string renderStatisticsScreen(
    const std::optional<VenueStats>& stats,
    bool statsApiOnline,
    bool mqttOnline,
    std::string_view error = {});

}  // namespace cg::hub
