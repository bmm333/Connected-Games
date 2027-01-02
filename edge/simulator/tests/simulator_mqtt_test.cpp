#include <atomic>
#include <chrono>
#include <cstdio>
#include <map>
#include <string>
#include <thread>

#include <gtest/gtest.h>

#include "broker.hpp"
#include "cg/hub/config.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

struct SimulatorMqttTest : ::testing::Test {
    TempDirectory directory;
    Broker broker;
    Broker cloud;
    std::atomic<bool> stop = false;
    std::thread hubThread;

    void SetUp() override {
        broker.start();
        cloud.start();
        const std::map<std::string, std::string> values{{"CG_TENANT_ID", "tenant-a"},
                                                        {"CG_VENUE_ID", REF.venue.value},
                                                        {"CG_DATABASE", directory.database()},
                                                        {"CG_LOCAL_PORT", std::to_string(broker.port)},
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

    std::string play(const std::string& keys, const std::string& pause = "1") const {
        const std::string command = "(sleep " + pause + "; for k in " + keys +
                                    "; do printf $k; sleep 0.4; done; sleep 2) 2>/dev/null | env " +
                                    "CG_VENUE_ID=" + REF.venue.value + " CG_TABLE_ID=" + REF.table.value +
                                    " CG_LOCAL_PORT=" + std::to_string(broker.port) + " CG_POINTS=3 " CG_SIMULATOR;
        FILE* output = ::popen(command.c_str(), "r");
        std::string text;
        char buffer[256];
        while (output != nullptr && std::fgets(buffer, sizeof buffer, output) != nullptr) {
            text += buffer;
        }
        EXPECT_EQ(::pclose(output), 0);
        return text;
    }
};

TEST_F(SimulatorMqttTest, PlaysAWholeMatchOnTheRealHub) {
    const std::string text = play("s r b d r r");

    EXPECT_NE(text.find("Rossi 0 - 0 Blu   in progress"), std::string::npos) << text;
    EXPECT_NE(text.find("Rossi 1 - 1 Blu   in progress"), std::string::npos) << text;
    EXPECT_NE(text.find("Rossi 3 - 1 Blu   finished, Rossi wins"), std::string::npos) << text;
    EXPECT_EQ(text.find("1 - 2 Blu"), std::string::npos) << text;
}

TEST_F(SimulatorMqttTest, QLeavesAtOnce) {
    const std::string text = play("s r q r");

    EXPECT_NE(text.find("Rossi 1 - 0 Blu"), std::string::npos) << text;
    EXPECT_EQ(text.find("Rossi 2 - 0 Blu"), std::string::npos) << text;
}

TEST_F(SimulatorMqttTest, KeysPressedBeforeTheConnectionWaitForIt) {
    const std::string text = play("s r", "0");

    EXPECT_EQ(text.find("Broker unreachable"), std::string::npos) << text;
    EXPECT_NE(text.find("Rossi 1 - 0 Blu"), std::string::npos) << text;
}

}
}
