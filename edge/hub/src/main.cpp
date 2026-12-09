#include <atomic>
#include <csignal>
#include <cstdlib>
#include <iostream>

#include "cg/hub/config.hpp"

namespace {

std::atomic<bool> stopRequested = false;

void requestStop(int) {
    stopRequested = true;
}

}

int main() {
    try {
        const cg::hub::HubSettings settings = cg::hub::settingsFrom([](const std::string& name) {
            const char* value = std::getenv(name.c_str());
            return std::string(value == nullptr ? "" : value);
        });
        std::signal(SIGINT, requestStop);
        std::signal(SIGTERM, requestStop);
        cg::hub::Hub hub(settings);
        std::clog << "Hub of venue " << settings.venue.value << " started\n";
        while (!stopRequested) {
            hub.step(std::chrono::seconds(1));
        }
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return EXIT_FAILURE;
    }
    return EXIT_SUCCESS;
}
