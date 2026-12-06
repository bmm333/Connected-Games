#pragma once

#include <optional>
#include <string>
#include <string_view>

#include "cg/hub/domain/stats/VenueStats.hpp"

namespace cg::hub::adapters::in::console {

std::string renderStatisticsScreen(
    const std::optional<domain::stats::VenueStats>& stats,
    bool statsApiOnline,
    bool mqttOnline,
    std::string_view error = {});

}  // namespace cg::hub::adapters::in::console
