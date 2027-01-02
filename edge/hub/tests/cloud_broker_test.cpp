#include <stdlib.h>

#include <chrono>
#include <cstdlib>
#include <filesystem>
#include <functional>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

#include <gtest/gtest.h>
#include <mosquitto.h>

#include "broker.hpp"
#include "cg/hub/bell.hpp"
#include "cg/hub/event_json.hpp"
#include "cg/hub/mqtt_transport.hpp"
#include "venue.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using Steady = std::chrono::steady_clock;

const std::string VENUE_A = "0192f0c4-7a1e-7c3b-9d2a-0000000000a1";
const std::string VENUE_B = "0192f0c4-7a1e-7c3b-9d2a-0000000000a2";

std::string eventsOf(const std::string& venue) {
    return "venues/" + venue + "/tables/0192f0c4-7a1e-7c3b-9d2a-0000000000b1/matches/0192f0c4-7a1e-7c3b-9d2a-0000000000c1/events";
}

std::string answersOf(const std::string& venue) {
    return "venues/" + venue + "/hub/ack";
}

std::string commandsOf(const std::string& venue) {
    return "venues/" + venue + "/tables/0192f0c4-7a1e-7c3b-9d2a-0000000000b1/commands";
}

std::string repliesOf(const std::string& venue) {
    return "venues/" + venue + "/hub/replies";
}

std::string presenceOf(const std::string& venue) {
    return "venues/" + venue + "/hub/presence";
}

std::string statusOf(const std::string& venue) {
    return hub::hubStatusTopicOf(VenueId{venue});
}

class Pki {
public:
    Pki() {
        std::string pattern = (std::filesystem::temp_directory_path() / "cg-pki-XXXXXX").string();
        if (::mkdtemp(pattern.data()) == nullptr) {
            throw std::runtime_error("no temporary directory");
        }
        path_ = pattern;
    }
    ~Pki() { std::filesystem::remove_all(path_); }

    std::string ours() const { return path_ + "/ours"; }
    std::string stranger() const { return path_ + "/stranger"; }

    bool run(const std::string& arguments, const std::string& directory) const {
        return std::system(("PKI_DIR=" + directory + " sh " + std::string(CG_CLOUD_INFRA) + "/pki/pki.sh " + arguments +
                            " > /dev/null 2>&1")
                               .c_str()) == 0;
    }

    void make() const {
        for (const std::string& step : std::vector<std::string>{"ca", "broker 127.0.0.1", "hub " + VENUE_A, "hub " + VENUE_B}) {
            if (!run(step, ours())) {
                throw std::runtime_error("pki.sh " + step + " failed");
            }
        }
        if (!run("ca", stranger()) || !run("hub " + VENUE_A, stranger())) {
            throw std::runtime_error("the other authority failed");
        }
        if (std::system(("chmod -R a+rX " + path_).c_str()) != 0) {
            throw std::runtime_error("chmod failed");
        }
    }

private:
    std::string path_;
};

struct CloudBrokerTest : ::testing::Test {
    Pki pki;
    Broker broker;
    int hubsPort = freePort();
    hub::Bell bell;

    void SetUp() override {
        pki.make();
        broker.options = "-p 127.0.0.1:" + std::to_string(hubsPort) + ":8883 -v " + std::string(CG_CLOUD_INFRA) +
                         "/mosquitto:/mosquitto/config:ro -v " + pki.ours() + ":/mosquitto/certs:ro";
        broker.config = "/mosquitto/config/mosquitto.conf";
        broker.start();
    }

    hub::MqttSettings hubOf(const std::string& venue, const std::string& certificates) const {
        return {"127.0.0.1",
                hubsPort,
                "hub-" + venue,
                {answersOf(venue)},
                hub::TlsFiles{pki.ours() + "/ca.crt", certificates + "/hub-" + venue + ".crt",
                              certificates + "/hub-" + venue + ".key"},
                std::nullopt};
    }

    hub::MqttSettings hubOf(const std::string& venue) const { return hubOf(venue, pki.ours()); }

    bool connected(hub::MqttTransport& transport, std::chrono::seconds limit = 30s) {
        const auto deadline = Steady::now() + limit;
        while (!transport.connected() && Steady::now() < deadline) {
            bell.wait(50ms);
        }
        return transport.connected();
    }

    bool receives(hub::MqttTransport& transport, const std::string& payload) {
        const auto deadline = Steady::now() + 10s;
        while (Steady::now() < deadline) {
            for (const hub::Incoming& message : transport.take()) {
                if (message.payload == payload) {
                    return true;
                }
            }
            bell.wait(100ms);
        }
        return false;
    }

    static bool until(const std::function<bool()>& done, std::chrono::seconds limit = 10s) {
        const auto deadline = Steady::now() + limit;
        while (!done() && Steady::now() < deadline) {
            std::this_thread::sleep_for(50ms);
        }
        return done();
    }

    bool connectsWithoutACertificate() const {
        mosquitto_lib_init();
        bool accepted = false;
        mosquitto* client = mosquitto_new("no-certificate", true, &accepted);
        mosquitto_connect_callback_set(client, [](mosquitto*, void* flag, int result) {
            *static_cast<bool*>(flag) = result == 0;
        });
        mosquitto_tls_set(client, (pki.ours() + "/ca.crt").c_str(), nullptr, nullptr, nullptr, nullptr);
        if (mosquitto_connect(client, "127.0.0.1", hubsPort, 30) == MOSQ_ERR_SUCCESS) {
            const auto deadline = Steady::now() + 5s;
            while (!accepted && Steady::now() < deadline &&
                   mosquitto_loop(client, 100, 1) == MOSQ_ERR_SUCCESS) {
            }
        }
        mosquitto_destroy(client);
        mosquitto_lib_cleanup();
        return accepted;
    }
};

TEST_F(CloudBrokerTest, AHubWritesTheEventsOfItsVenueAndReadsItsAnswers) {
    Device service(broker.port, "service", "venues/+/tables/+/matches/+/events");
    hub::MqttTransport hub(hubOf(VENUE_A), bell);
    ASSERT_TRUE(connected(hub));

    ASSERT_TRUE(hub.publish(eventsOf(VENUE_A), "goal"));
    ASSERT_TRUE(until([&] { return service.received().size() == 1; }));
    EXPECT_EQ(service.received()[0].topic, eventsOf(VENUE_A));
    service.publish(answersOf(VENUE_A), "saved");

    EXPECT_TRUE(receives(hub, "saved"));
}

TEST_F(CloudBrokerTest, AHubCannotWriteForAnotherVenueNorForThePlatform) {
    Device service(broker.port, "service", "#");
    hub::MqttTransport hub(hubOf(VENUE_A), bell);
    ASSERT_TRUE(connected(hub));

    hub.publish(eventsOf(VENUE_B), "forged");
    hub.publish("platform/matches/completed", "forged");
    hub.publish(answersOf(VENUE_A), "forged");
    hub.publish(eventsOf(VENUE_A), "own");

    ASSERT_TRUE(until([&] { return !service.received().empty(); }));
    std::this_thread::sleep_for(500ms);
    ASSERT_EQ(service.received().size(), 1u);
    EXPECT_EQ(service.received()[0].payload, "own");
}

TEST_F(CloudBrokerTest, AHubCannotReadTheAnswersOfAnotherVenue) {
    Device service(broker.port, "service", "");
    hub::MqttSettings curious = hubOf(VENUE_A);
    curious.subscriptions = {answersOf(VENUE_B)};
    hub::MqttTransport nosy(curious, bell);
    ASSERT_TRUE(connected(nosy));
    hub::MqttTransport owner(hubOf(VENUE_B), bell);
    ASSERT_TRUE(connected(owner));
    std::this_thread::sleep_for(500ms);

    service.publish(answersOf(VENUE_B), "for B");

    EXPECT_TRUE(receives(owner, "for B"));
    EXPECT_TRUE(nosy.take().empty());
}

TEST_F(CloudBrokerTest, AClientWithoutACertificateIsRefused) {
    hub::MqttTransport hub(hubOf(VENUE_A), bell);
    ASSERT_TRUE(connected(hub));

    EXPECT_FALSE(connectsWithoutACertificate());
}

TEST_F(CloudBrokerTest, ACertificateOfAnotherAuthorityIsRefused) {
    hub::MqttTransport stranger(hubOf(VENUE_A, pki.stranger()), bell);

    EXPECT_FALSE(connected(stranger, 5s));
    hub::MqttTransport real(hubOf(VENUE_A), bell);
    EXPECT_TRUE(connected(real));
}

TEST_F(CloudBrokerTest, TheScriptRefusesAHubNameThatWouldOpenOtherTopics) {
    for (const std::string name : {"'+'", "'#'", "'a/b'", "0192F0C4-7A1E-7C3B-9D2A-0000000000A1", "''"}) {
        EXPECT_FALSE(pki.run("hub " + name, pki.ours())) << name;
    }
    EXPECT_FALSE(pki.run("ca", pki.ours()));
}

TEST_F(CloudBrokerTest, AHubReadsTheSeatCommandsOfItsVenueAndAnswersThem) {
    Device service(broker.port, "service", "venues/+/hub/#");
    hub::MqttSettings settings = hubOf(VENUE_A);
    settings.subscriptions = {answersOf(VENUE_A), commandsOf(VENUE_A)};
    settings.presence = hub::Presence{presenceOf(VENUE_A), "online", "offline"};
    hub::MqttTransport hub(settings, bell);
    ASSERT_TRUE(connected(hub));
    ASSERT_TRUE(until([&] { return !service.received().empty(); }));
    EXPECT_EQ(service.received()[0].topic, presenceOf(VENUE_A));
    EXPECT_EQ(service.received()[0].payload, "online");

    service.publish(commandsOf(VENUE_A), "join");
    EXPECT_TRUE(receives(hub, "join"));
    hub.publish(repliesOf(VENUE_B), "forged");
    hub.publish(presenceOf(VENUE_B), "forged");
    hub.publish(commandsOf(VENUE_A), "forged");
    hub.publish(repliesOf(VENUE_A), "accepted");

    ASSERT_TRUE(until([&] { return service.received().size() >= 2; }));
    std::this_thread::sleep_for(500ms);
    ASSERT_EQ(service.received().size(), 2u);
    EXPECT_EQ(service.received()[1].topic, repliesOf(VENUE_A));
    EXPECT_EQ(service.received()[1].payload, "accepted");
}

TEST_F(CloudBrokerTest, AHubCannotReadTheSeatCommandsOfAnotherVenue) {
    Device service(broker.port, "service", "");
    hub::MqttSettings curious = hubOf(VENUE_A);
    curious.subscriptions = {commandsOf(VENUE_B)};
    hub::MqttTransport nosy(curious, bell);
    ASSERT_TRUE(connected(nosy));
    hub::MqttSettings own = hubOf(VENUE_B);
    own.subscriptions = {commandsOf(VENUE_B)};
    hub::MqttTransport owner(own, bell);
    ASSERT_TRUE(connected(owner));
    std::this_thread::sleep_for(500ms);

    service.publish(commandsOf(VENUE_B), "for B");

    EXPECT_TRUE(receives(owner, "for B"));
    EXPECT_TRUE(nosy.take().empty());
}

TEST_F(CloudBrokerTest, AHubWritesOnlyItsOwnStatus) {
    Device service(broker.port, "service", "venues/+/hub/status");
    hub::MqttTransport hub(hubOf(VENUE_A), bell);
    ASSERT_TRUE(connected(hub));

    hub.publish(statusOf(VENUE_B), "forged");
    hub.publish(statusOf(VENUE_A), "own");

    ASSERT_TRUE(until([&] { return !service.received().empty(); }));
    std::this_thread::sleep_for(500ms);
    ASSERT_EQ(service.received().size(), 1u);
    EXPECT_EQ(service.received()[0].topic, "venues/" + VENUE_A + "/hub/status");
    EXPECT_EQ(service.received()[0].payload, "own");
}

}
}
