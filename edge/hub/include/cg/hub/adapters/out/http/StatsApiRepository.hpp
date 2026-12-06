#pragma once

#include <stdexcept>
#include <string>
#include <string_view>

#include "cg/hub/application/port/out/StatsRepository.hpp"

namespace cg::hub::adapters::out::http {

class StatsApiError : public std::runtime_error {
public:
    using std::runtime_error::runtime_error;
};

class StatsApiRepository final : public application::port::out::StatsRepository {
public:
    StatsApiRepository(std::string baseUrl, std::string bearerToken);

    domain::stats::VenueStats getVenueSummary(const std::string& venueId) const override;

private:
    std::string baseUrl_;
    std::string bearerToken_;
};

domain::stats::VenueStats parseVenueStatsResponse(std::string_view payload);

}  // namespace cg::hub::adapters::out::http
