#include <atomic>
#include <chrono>
#include <cstdio>
#include <functional>
#include <map>
#include <string>
#include <thread>

#include <gtest/gtest.h>

#include "cg/hub/config.hpp"
#include "cg/hub/hub.hpp"
#include "hub_fixtures.hpp"
#include "venue.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

// The venue as it is installed: the broker of infra/venue with its users and ACL, the hub, a kiosk
// and the cloud on its own broker. The simulator plays as the console user, that writes the
// commands and reads the status.
struct SimulatorVenueTest : ::testing::Test {
    TempDirectory directory;
    VenueConfiguration configuration;
    Broker local;
    Broker cloud;
    std::atomic<bool> stop = false;
    std::thread hubThread;
    const std::string venue = REF.venue.value;

    void SetUp() override {
        local.options = "-v " + configuration.path + ":/mosquitto/config:ro";
        local.config = "/mosquitto/config/mosquitto.conf";
        local.start();
        cloud.start();
        const std::map<std::string, std::string> values{{"CG_TENANT_ID", "tenant-a"},
                                                        {"CG_VENUE_ID", venue},
                                                        {"CG_DATABASE", directory.database()},
                                                        {"CG_LOCAL_PORT", std::to_string(local.port)},
                                                        {"CG_LOCAL_USER", "hub"},
                                                        {"CG_LOCAL_PASSWORD", "secret"},
                                                        {"CG_CLOUD_HOST", "127.0.0.1"},
                                                        {"CG_CLOUD_PORT", std::to_string(cloud.port)},
                                                        {"CG_CLOUD_PLAINTEXT", "yes"}};
        const hub::HubSettings settings = hub::settingsFrom([&](const std::string& name) {
            const auto found = values.find(name);
            return found == values.end() ? std::string() : found->second;
        });
        hubThread = std::thread([this, settings] {
            hub::Hub app(settings);
            while (!stop) {
                app.step(50ms);
            }
        });
        std::this_thread::sleep_for(2s);
    }

    void TearDown() override {
        stop = true;
        hubThread.join();
    }

    std::string play(const std::string& keys, const std::string& user) const {
        const std::string command = "(sleep 1; for k in " + keys +
                                    "; do printf $k; sleep 0.4; done; sleep 2) 2>/dev/null | env " +
                                    "CG_VENUE_ID=" + venue + " CG_TABLE_ID=" + REF.table.value +
                                    " CG_LOCAL_PORT=" + std::to_string(local.port) + " CG_LOCAL_USER=" + user +
                                    " CG_LOCAL_PASSWORD=secret CG_POINTS=3 " CG_SIMULATOR;
        FILE* output = ::popen(command.c_str(), "r");
        std::string text;
        char buffer[256];
        while (output != nullptr && std::fgets(buffer, sizeof buffer, output) != nullptr) {
            text += buffer;
        }
        EXPECT_EQ(::pclose(output), 0);
        return text;
    }

    static bool waitFor(const std::function<bool()>& done, std::chrono::seconds limit = 30s) {
        const auto deadline = std::chrono::steady_clock::now() + limit;
        while (!done() && std::chrono::steady_clock::now() < deadline) {
            std::this_thread::sleep_for(50ms);
        }
        return done();
    }
};

TEST_F(SimulatorVenueTest, AMatchOfTheSimulatorReachesTheKioskAndTheCloud) {
    Device kiosk(local.port, "kiosk", "venues/" + venue + "/tables/+/status", "kiosk");
    Device server(cloud.port, "server", "venues/" + venue + "/tables/+/matches/+/events");

    const std::string text = play("s r b r r", "console");

    EXPECT_NE(text.find("Rossi 3 - 1 Blu   finished, Rossi wins"), std::string::npos) << text;
    ASSERT_TRUE(waitFor([&] { return !kiosk.last().is_null() && kiosk.last().at("status") == "COMPLETED"; }));
    EXPECT_EQ(kiosk.last().at("winnerSide"), "RED");
    EXPECT_EQ(kiosk.last().at("sides").at(0).at("score"), 3);
    EXPECT_EQ(kiosk.last().at("sides").at(1).at("score"), 1);
    // MatchStarted, four goals and MatchEnded
    EXPECT_TRUE(waitFor([&] { return server.received().size() == 6; })) << server.received().size();
}

}
}
