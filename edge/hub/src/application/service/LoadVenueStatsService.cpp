#include "cg/hub/application/service/LoadVenueStatsService.hpp"

#include <utility>

namespace cg::hub::application::service {

LoadVenueStatsService::LoadVenueStatsService(port::out::StatsRepository& repository)
    : repository_(repository) {
}

domain::stats::VenueStats LoadVenueStatsService::execute(const std::string& venueId) const {
    return repository_.getVenueSummary(venueId);
}

}  // namespace cg::hub::application::service
