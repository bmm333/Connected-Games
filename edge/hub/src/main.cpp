#include "cg/hub/adapters/in/console/statistics_screen.hpp"
#include "cg/hub/adapters/out/http/StatsApiRepository.hpp"
#include "cg/hub/adapters/out/mqtt/MqttConnectionStatus.hpp"
#include "cg/hub/application/service/LoadVenueStatsService.hpp"

#include <atomic>
#include <chrono>
#include <csignal>
#include <cstdlib>
#include <exception>
#include <iostream>
#include <optional>
#include <stdexcept>
#include <string>
#include <thread>
#include <utility>

namespace hub = cg::hub;

namespace {
std::atomic<bool> running{true};

void stop(int) {
    running.store(false);
}

std::string requiredEnvironment(const char* name) {
    const char* value = std::getenv(name);
    if (value == nullptr || *value == '\0') {
        throw std::invalid_argument(std::string(name) + " is required");
    }
    return value;
}

std::string environmentOr(const char* name, std::string fallback) {
    const char* value = std::getenv(name);
    return value == nullptr || *value == '\0' ? std::move(fallback) : value;
}
}  // namespace

int main() {
    try {
        const auto venueId = requiredEnvironment("CG_VENUE_ID");
        const auto token = requiredEnvironment("CG_STATS_TOKEN");
        const auto statsBaseUrl = environmentOr(
            "CG_STATS_BASE_URL", "http://127.0.0.1:8105/api/stats");
        const auto brokerUrl = environmentOr("CG_MQTT_URL", "tcp://127.0.0.1:1883");
        const auto mqttClientId = requiredEnvironment("CG_MQTT_CLIENT_ID");

        hub::adapters::out::http::StatsApiRepository statsRepository(statsBaseUrl, token);
        hub::application::service::LoadVenueStatsService loadVenueStats(statsRepository);
        // The current MQTT contract has no Stats snapshot/history channel; MQTT is
        // monitored for availability only until that contract and publisher exist.
        hub::adapters::out::mqtt::MqttConnectionStatus mqttStatus(brokerUrl, mqttClientId);
        std::optional<hub::domain::stats::VenueStats> stats;
        std::string statsError;
        bool statsApiOnline = false;
        auto nextStatsRefresh = std::chrono::steady_clock::time_point::min();
        const auto statsRefreshDelay = std::chrono::seconds(30);

        std::signal(SIGINT, stop);
        std::signal(SIGTERM, stop);

        while (running.load()) {
            mqttStatus.connectIfDue();
            if (std::chrono::steady_clock::now() >= nextStatsRefresh) {
                nextStatsRefresh = std::chrono::steady_clock::now() + statsRefreshDelay;
                try {
                    stats = loadVenueStats.execute(venueId);
                    statsApiOnline = true;
                    statsError.clear();
                } catch (const hub::adapters::out::http::StatsApiError& error) {
                    statsApiOnline = false;
                    statsError = error.what();
                    std::cerr << statsError << '\n';
                }
            }

            std::cout << hub::adapters::in::console::renderStatisticsScreen(
                stats, statsApiOnline, mqttStatus.online(), statsError) << std::flush;
            std::this_thread::sleep_for(std::chrono::seconds(1));
        }

        std::cout << "\033[0m\n";
        return 0;
    } catch (const std::invalid_argument& error) {
        std::cerr << "Configuration error: " << error.what() << '\n';
        return 2;
    } catch (const std::exception& error) {
        std::cerr << "Hub statistics screen failed: " << error.what() << '\n';
        return 1;
    }
}
