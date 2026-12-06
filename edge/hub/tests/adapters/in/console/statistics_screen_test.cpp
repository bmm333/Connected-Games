#include "cg/hub/adapters/in/console/statistics_screen.hpp"

#include <gtest/gtest.h>

namespace cg::hub::adapters::in::console {
namespace {

TEST(StatisticsScreenTest, RendersOnlineStatusAndExplicitHistoryLimitation) {
    const domain::stats::VenueStats stats{
        .venueId = "venue-1",
        .matches = 4,
        .totalPoints = 32,
        .averageDurationSeconds = 120,
        .lastMatchAt = std::nullopt,
        .byGameType = {},
    };

    const auto screen = renderStatisticsScreen(stats, true, false);

    EXPECT_NE(screen.find("Stats API: ONLINE"), std::string::npos);
    EXPECT_NE(screen.find("MQTT broker: OFFLINE"), std::string::npos);
    EXPECT_NE(screen.find("Partite completate: 4"), std::string::npos);
    EXPECT_NE(screen.find("Storico venue non disponibile"), std::string::npos);
}

TEST(StatisticsScreenTest, ShowsApiErrorWithoutDiscardingPreviouslyLoadedStats) {
    const domain::stats::VenueStats stats{
        .venueId = "venue-1",
        .matches = 2,
        .totalPoints = 10,
        .averageDurationSeconds = 90,
        .lastMatchAt = std::nullopt,
        .byGameType = {},
    };

    const auto screen = renderStatisticsScreen(stats, false, true, "API unreachable");

    EXPECT_NE(screen.find("Stats API: OFFLINE"), std::string::npos);
    EXPECT_NE(screen.find("Partite completate: 2"), std::string::npos);
    EXPECT_NE(screen.find("refresh fallito: API unreachable"), std::string::npos);
}

}  // namespace
}  // namespace cg::hub::adapters::in::console
