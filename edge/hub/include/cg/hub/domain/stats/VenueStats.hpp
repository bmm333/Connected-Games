#pragma once

#include <optional>
#include <string>
#include <vector>

namespace cg::hub::domain::stats {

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

}  // namespace cg::hub::domain::stats
