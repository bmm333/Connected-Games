#pragma once

#include "cg/hub/application/port/in/LoadVenueStatsUseCase.hpp"
#include "cg/hub/application/port/out/StatsRepository.hpp"

namespace cg::hub::application::service {

class LoadVenueStatsService final : public port::in::LoadVenueStatsUseCase {
public:
    explicit LoadVenueStatsService(port::out::StatsRepository& repository);

    domain::stats::VenueStats execute(const std::string& venueId) const override;

private:
    port::out::StatsRepository& repository_;
};

}  // namespace cg::hub::application::service
