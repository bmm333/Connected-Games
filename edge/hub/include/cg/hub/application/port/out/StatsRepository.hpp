#pragma once

#include <string>

#include "cg/hub/domain/stats/VenueStats.hpp"

namespace cg::hub::application::port::out {

class StatsRepository {
public:
    virtual ~StatsRepository() = default;
    virtual domain::stats::VenueStats getVenueSummary(const std::string& venueId) const = 0;
};

}  // namespace cg::hub::application::port::out
