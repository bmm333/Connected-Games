#pragma once

#include <stdexcept>
#include <string>

#include "cg/hub/statistics_screen.hpp"

namespace cg::hub {

class StatsApiError : public std::runtime_error {
public:
    using std::runtime_error::runtime_error;
};

class StatsApiClient {
public:
    StatsApiClient(std::string baseUrl, std::string venueId, std::string bearerToken);

    VenueStats getVenueSummary() const;

private:
    std::string baseUrl_;
    std::string venueId_;
    std::string bearerToken_;
};

}  // namespace cg::hub
