#include "cg/hub/statistics_screen.hpp"

#include <gtest/gtest.h>

namespace cg::hub {
namespace {

TEST(StatisticsScreenTest, ParsesVenueTotalsAndGameTypeBreakdown) {
    const auto stats = parseVenueStats(R"({
        "venueId":"b39a9230-b130-4d79-a497-8e4a5ba0c0c6",
        "matches":4,
        "totalPoints":32,
        "averageDurationSeconds":120,
        "lastMatchAt":"2026-12-01T10:00:00Z",
        "byGameType":[{"gameTypeId":"game-1","matches":4,"totalPoints":32,"averageDurationSeconds":120}]
    })");

    EXPECT_EQ(stats.matches, 4);
    EXPECT_EQ(stats.totalPoints, 32);
    ASSERT_EQ(stats.byGameType.size(), 1U);
    EXPECT_EQ(stats.byGameType.front().gameTypeId, "game-1");
}

TEST(StatisticsScreenTest, RendersOnlineStatusAndExplicitHistoryLimitation) {
    const VenueStats stats{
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
    const VenueStats stats{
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
}  // namespace cg::hub
