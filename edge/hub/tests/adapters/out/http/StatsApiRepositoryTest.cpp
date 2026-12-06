#include "cg/hub/adapters/out/http/StatsApiRepository.hpp"

#include <gtest/gtest.h>

namespace cg::hub::adapters::out::http {
namespace {

TEST(StatsApiRepositoryTest, MapsVenueTotalsAndGameTypeBreakdown) {
    const auto stats = parseVenueStatsResponse(R"({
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

}  // namespace
}  // namespace cg::hub::adapters::out::http
