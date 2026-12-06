#pragma once

#include <string>

#include "cg/hub/domain/stats/VenueStats.hpp"

namespace cg::hub::application::port::in {

class LoadVenueStatsUseCase {
public:
    virtual ~LoadVenueStatsUseCase() = default;
    virtual domain::stats::VenueStats execute(const std::string& venueId) const = 0;
};

}  // namespace cg::hub::application::port::in
