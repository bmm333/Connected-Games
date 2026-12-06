#include "cg/hub/adapters/out/http/StatsApiRepository.hpp"

#include <curl/curl.h>

#include <cstddef>
#include <memory>
#include <stdexcept>
#include <string_view>
#include <utility>

#include <nlohmann/json.hpp>

namespace cg::hub::adapters::out::http {
namespace {

struct CurlDeleter {
    void operator()(CURL* handle) const {
        if (handle != nullptr) {
            curl_easy_cleanup(handle);
        }
    }
};

struct HeaderListDeleter {
    void operator()(curl_slist* headers) const {
        if (headers != nullptr) {
            curl_slist_free_all(headers);
        }
    }
};

std::size_t appendResponse(char* data, std::size_t size, std::size_t count, void* context) noexcept {
    const auto bytes = size * count;
    try {
        static_cast<std::string*>(context)->append(data, bytes);
        return bytes;
    } catch (const std::exception&) {
        return 0;
    }
}

void requireUuid(std::string_view value) {
    if (value.size() != 36) {
        throw std::invalid_argument("CG_VENUE_ID must be a UUID");
    }
    for (std::size_t index = 0; index < value.size(); ++index) {
        const bool separator = index == 8 || index == 13 || index == 18 || index == 23;
        const char character = value[index];
        const bool hex = (character >= '0' && character <= '9')
            || (character >= 'a' && character <= 'f')
            || (character >= 'A' && character <= 'F');
        if ((separator && character != '-') || (!separator && !hex)) {
            throw std::invalid_argument("CG_VENUE_ID must be a UUID");
        }
    }
}

}  // namespace

domain::stats::VenueStats parseVenueStatsResponse(std::string_view payload) {
    const auto json = nlohmann::json::parse(payload);
    domain::stats::VenueStats stats{
        .venueId = json.at("venueId").get<std::string>(),
        .matches = json.at("matches").get<int>(),
        .totalPoints = json.at("totalPoints").get<int>(),
        .averageDurationSeconds = json.at("averageDurationSeconds").get<int>(),
        .lastMatchAt = json.contains("lastMatchAt")
            ? std::optional<std::string>(json.at("lastMatchAt").get<std::string>())
            : std::nullopt,
        .byGameType = {},
    };

    for (const auto& game : json.at("byGameType")) {
        stats.byGameType.push_back({
            .gameTypeId = game.at("gameTypeId").get<std::string>(),
            .matches = game.at("matches").get<int>(),
            .totalPoints = game.at("totalPoints").get<int>(),
            .averageDurationSeconds = game.at("averageDurationSeconds").get<int>(),
        });
    }

    return stats;
}

StatsApiRepository::StatsApiRepository(std::string baseUrl, std::string bearerToken)
    : baseUrl_(std::move(baseUrl)),
      bearerToken_(std::move(bearerToken)) {
    if (baseUrl_.empty() || bearerToken_.empty()) {
        throw std::invalid_argument("CG_STATS_BASE_URL and CG_STATS_TOKEN are required");
    }
    if (bearerToken_.find_first_of("\r\n") != std::string::npos) {
        throw std::invalid_argument("CG_STATS_TOKEN contains invalid header characters");
    }
    while (!baseUrl_.empty() && baseUrl_.back() == '/') {
        baseUrl_.pop_back();
    }
}

domain::stats::VenueStats StatsApiRepository::getVenueSummary(const std::string& venueId) const {
    requireUuid(venueId);
    static const int curlInitialized = [] {
        if (curl_global_init(CURL_GLOBAL_DEFAULT) != CURLE_OK) {
            throw StatsApiError("Unable to initialize the HTTP client");
        }
        return 1;
    }();
    static_cast<void>(curlInitialized);

    std::unique_ptr<CURL, CurlDeleter> handle(curl_easy_init());
    if (!handle) {
        throw StatsApiError("Unable to create the Stats API request");
    }

    std::string response;
    const std::string url = baseUrl_ + "/venues/" + venueId + "/summary";
    const std::string authorization = "Authorization: Bearer " + bearerToken_;
    std::unique_ptr<curl_slist, HeaderListDeleter> headers(
        curl_slist_append(nullptr, "Accept: application/json"));
    if (!headers) {
        throw StatsApiError("Unable to create HTTP request headers");
    }
    auto* withAuthorization = curl_slist_append(headers.get(), authorization.c_str());
    if (withAuthorization == nullptr) {
        throw StatsApiError("Unable to create HTTP request headers");
    }
    headers.release();
    headers.reset(withAuthorization);

    curl_easy_setopt(handle.get(), CURLOPT_URL, url.c_str());
    curl_easy_setopt(handle.get(), CURLOPT_HTTPHEADER, headers.get());
    curl_easy_setopt(handle.get(), CURLOPT_WRITEFUNCTION, appendResponse);
    curl_easy_setopt(handle.get(), CURLOPT_WRITEDATA, &response);
    curl_easy_setopt(handle.get(), CURLOPT_CONNECTTIMEOUT, 5L);
    curl_easy_setopt(handle.get(), CURLOPT_TIMEOUT, 10L);
    curl_easy_setopt(handle.get(), CURLOPT_NOSIGNAL, 1L);
    curl_easy_setopt(handle.get(), CURLOPT_FOLLOWLOCATION, 0L);

    const auto result = curl_easy_perform(handle.get());
    if (result != CURLE_OK) {
        throw StatsApiError(std::string("Stats API request failed: ") + curl_easy_strerror(result));
    }

    long status = 0;
    curl_easy_getinfo(handle.get(), CURLINFO_RESPONSE_CODE, &status);
    if (status < 200 || status >= 300) {
        throw StatsApiError("Stats API returned HTTP " + std::to_string(status));
    }

    try {
        return parseVenueStatsResponse(response);
    } catch (const nlohmann::json::exception& error) {
        throw StatsApiError(std::string("Stats API returned an invalid response: ") + error.what());
    }
}

}  // namespace cg::hub::adapters::out::http
