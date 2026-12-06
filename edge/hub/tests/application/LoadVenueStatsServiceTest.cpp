#include "cg/hub/application/service/LoadVenueStatsService.hpp"

#include <gtest/gtest.h>

namespace cg::hub::application::service {
namespace {

class FakeStatsRepository final : public port::out::StatsRepository {
public:
    domain::stats::VenueStats getVenueSummary(const std::string& venueId) const override {
        requestedVenueId = venueId;
        return {
            .venueId = venueId,
            .matches = 3,
            .totalPoints = 20,
            .averageDurationSeconds = 90,
            .lastMatchAt = std::nullopt,
            .byGameType = {},
        };
    }

    mutable std::string requestedVenueId;
};

TEST(LoadVenueStatsServiceTest, LoadsVenueSummaryThroughRepositoryPort) {
    FakeStatsRepository repository;
    const LoadVenueStatsService service(repository);

    const auto stats = service.execute("venue-1");

    EXPECT_EQ(repository.requestedVenueId, "venue-1");
    EXPECT_EQ(stats.matches, 3);
    EXPECT_EQ(stats.totalPoints, 20);
}

}  // namespace
}  // namespace cg::hub::application::service
