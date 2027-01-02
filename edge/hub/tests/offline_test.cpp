#include <algorithm>
#include <chrono>
#include <cstdio>
#include <filesystem>
#include <functional>
#include <map>
#include <optional>
#include <set>
#include <string>
#include <thread>
#include <vector>

#include <SQLiteCpp/Database.h>
#include <gtest/gtest.h>
#include <nlohmann/json.hpp>

#include "cg/core/uplink.hpp"
#include "cg/hub/config.hpp"
#include "cg/hub/event_json.hpp"
#include "cg/hub/mqtt_transport.hpp"
#include "cg/hub/sqlite_outbox.hpp"
#include "broker.hpp"
#include "hub_fixtures.hpp"
#include "toxiproxy.hpp"
#include "venue.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using nlohmann::json;
using Steady = std::chrono::steady_clock;

const std::vector<int> IN_ORDER_1_TO_5{1, 2, 3, 4, 5};

// Docker Desktop (Windows, macOS) runs the containers in a virtual machine: "--network host" is the network of
// the machine, not the one of the computer, and the proxy cannot reach the broker on 127.0.0.1.
bool dockerDesktop() {
    std::FILE* pipe = ::popen("docker info --format '{{.OperatingSystem}}' 2>/dev/null", "r");
    if (pipe == nullptr) {
        return false;
    }
    std::string answer;
    char chunk[128];
    while (std::fgets(chunk, sizeof chunk, pipe) != nullptr) {
        answer += chunk;
    }
    ::pclose(pipe);
    return answer.find("Docker Desktop") != std::string::npos;
}

// The hub talks to the cloud through Toxiproxy and a test breaks the link in the way it wants.
// What the cloud does is what the match service does: it answers every copy of an event, also a copy it has already seen.
struct OfflineTest : ::testing::Test {
    TempDirectory directory;
    Broker cloud;
    hub::SqliteOutbox outbox{directory.database()};
    hub::Bell bell;
    std::optional<Toxiproxy> proxy;
    std::optional<Device> server;
    std::size_t answered = 0;

    void SetUp() override {
        if (dockerDesktop()) {
            GTEST_SKIP() << "Toxiproxy needs the host network of Docker, which Docker Desktop does not have";
        }
        cloud.start();
        proxy.emplace(cloud.port);
        server.emplace(cloud.port, "server", "venues/+/tables/+/matches/+/events");
    }

    std::string answerTopic() const { return "venues/" + REF.venue.value + "/hub/ack"; }

    hub::MqttSettings viaProxy() {
        return {"127.0.0.1", proxy->port, "hub-" + REF.venue.value, {answerTopic()}, std::nullopt, std::nullopt};
    }

    void acknowledge() {
        if (!server) {
            return;
        }
        const auto messages = server->received();
        for (; answered < messages.size(); ++answered) {
            const json event = json::parse(messages[answered].payload);
            server->publish(answerTopic(), json{{"venueId", REF.venue.value},
                                                {"acknowledged", json::array({event.at("eventId")})},
                                                {"processedAt", "2026-12-07T10:00:00Z"}}
                                               .dump());
        }
    }

    bool drive(hub::MqttTransport& transport, Uplink& uplink, const std::function<bool()>& done,
               std::chrono::seconds limit = 60s) {
        const auto deadline = Steady::now() + limit;
        while (Steady::now() < deadline) {
            bell.wait(50ms);
            for (const hub::Incoming& message : transport.take()) {
                try {
                    uplink.answered(hub::answerFromJson(message.payload));
                } catch (const std::exception&) {
                }
            }
            acknowledge();
            uplink.tick(Steady::now());
            if (done()) {
                return true;
            }
        }
        return false;
    }

    void idle(hub::MqttTransport& transport, Uplink& uplink, std::chrono::seconds time) {
        drive(transport, uplink, [] { return false; }, time);
    }

    static int rowsOf(const std::string& database) {
        SQLite::Database db(database, SQLite::OPEN_READONLY, 5000);
        return db.execAndGet("SELECT COUNT(*) FROM outbox").getInt();
    }

    int rows() { return rowsOf(directory.database()); }

    // Every event has its answer. The rows stay in the outbox while the match is open: the hub rebuilds it from them.
    bool delivered() { return outbox.pending(100).empty(); }

    void playUntil(int lastSeq) {
        for (int seq = 2; seq < lastSeq; ++seq) {
            outbox.append({goal(1, seq)}, command());
        }
        outbox.append({ended(1, lastSeq)}, command());
    }

    // The sequence numbers in the order in which each event reached the cloud for the first time.
    std::vector<int> firstArrivals() {
        std::vector<int> order;
        std::set<std::string> seen;
        for (const auto& message : server->received()) {
            const json event = json::parse(message.payload);
            if (seen.insert(event.at("eventId")).second) {
                order.push_back(event.at("seq"));
            }
        }
        return order;
    }

    std::size_t copies() { return server->received().size(); }

    // A copy that is sent again must be the same bytes, or the cloud could see two different events with one id.
    bool everyCopyIsIdentical() {
        std::map<std::string, std::string> first;
        for (const auto& message : server->received()) {
            const std::string id = json::parse(message.payload).at("eventId");
            if (!first.emplace(id, message.payload).second && first[id] != message.payload) {
                return false;
            }
        }
        return true;
    }
};

TEST_F(OfflineTest, ACutLinkDeliversEverythingWhenItComesBack) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 2s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(drive(transport, uplink, [&] { return delivered(); }));

    proxy->cut();
    ASSERT_TRUE(drive(transport, uplink, [&] { return !transport.connected(); }));
    playUntil(5);
    idle(transport, uplink, 3s);
    ASSERT_EQ(outbox.pending(10).size(), 4u);
    EXPECT_EQ(firstArrivals(), (std::vector<int>{1}));

    proxy->restore();

    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, ASilentLinkMakesCopiesButLosesAndChangesNothing) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(drive(transport, uplink, [&] { return delivered(); }));

    proxy->add("silence", "timeout", {{"timeout", 0}});
    playUntil(5);
    idle(transport, uplink, 5s);

    EXPECT_TRUE(transport.connected());
    EXPECT_EQ(firstArrivals(), (std::vector<int>{1}));
    proxy->remove("silence");
    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_GT(copies(), IN_ORDER_1_TO_5.size());
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, ALinkThatStallsAndThenDiesLosesWhatWasOnTheWayButNotTheEvents) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(drive(transport, uplink, [&] { return delivered(); }));

    proxy->add("dying", "timeout", {{"timeout", 2000}});
    playUntil(5);

    ASSERT_TRUE(drive(transport, uplink, [&] { return !transport.connected(); }, 20s));
    idle(transport, uplink, 4s);
    EXPECT_EQ(firstArrivals(), (std::vector<int>{1}));
    proxy->remove("dying");
    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, AResetOfTheConnectionIsRecoveredFrom) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(drive(transport, uplink, [&] { return delivered(); }));

    proxy->add("reset", "reset_peer", {{"timeout", 0}});
    playUntil(5);

    ASSERT_TRUE(drive(transport, uplink, [&] { return !transport.connected(); }, 20s));
    idle(transport, uplink, 3s);
    EXPECT_EQ(firstArrivals(), (std::vector<int>{1}));
    proxy->remove("reset");
    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, AMessageCutInHalfIsSentAgainWhole) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    // The connect and the subscribe fit in the limit, the first event does not: the link dies in the middle of it.
    proxy->add("half", "limit_data", {{"bytes", 200}}, Way::ToBroker);
    outbox.append({started(1)}, command());
    playUntil(5);

    idle(transport, uplink, 6s);

    EXPECT_TRUE(firstArrivals().empty());
    proxy->remove("half");
    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, SlowAnswersMakeCopiesButTheCloudKnowsEachEventOnce) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    proxy->add("slow", "latency", {{"latency", 2500}}, Way::ToHub);
    outbox.append({started(1)}, command());
    playUntil(5);

    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));

    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_GT(copies(), IN_ORDER_1_TO_5.size());
    EXPECT_TRUE(everyCopyIsIdentical());
}

TEST_F(OfflineTest, AnEventTheBrokerTookButNobodyReadIsSentAgain) {
    hub::MqttTransport transport(viaProxy(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(drive(transport, uplink, [&] { return delivered(); }));

    server.reset();
    answered = 0;
    playUntil(5);
    idle(transport, uplink, 3s);

    ASSERT_EQ(outbox.pending(10).size(), 4u);
    server.emplace(cloud.port, "server", "venues/+/tables/+/matches/+/events");
    ASSERT_TRUE(drive(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(firstArrivals(), (std::vector<int>{2, 3, 4, 5}));
    EXPECT_TRUE(everyCopyIsIdentical());
}

std::string startCommand(int pointsToWin) {
    return json{{"commandId", uuid(100)},
                {"type", "StartMatch"},
                {"source", "EMULATED"},
                {"payload",
                 {{"gameTypeId", uuid(7)},
                  {"mode", "TEAM"},
                  {"pointsToWin", pointsToWin},
                  {"sides", json::array({{{"side", "RED"}, {"displayName", "Rossi"}},
                                         {{"side", "BLUE"}, {"displayName", "Blu"}}})}}}}
        .dump();
}

std::string goalCommand(int id) {
    return json{{"commandId", uuid(id)}, {"type", "ScoreGoal"}, {"source", "EMULATED"}, {"payload", {{"side", "RED"}}}}
        .dump();
}

TEST_F(OfflineTest, AWholeMatchPlayedWhileTheLinkIsCutIsCompleteInTheCloud) {
    Broker local;
    local.start();
    const std::string database = (std::filesystem::path(directory.database()).parent_path() / "hub.db").string();
    const std::map<std::string, std::string> values{{"CG_TENANT_ID", "tenant-a"},
                                                    {"CG_VENUE_ID", REF.venue.value},
                                                    {"CG_DATABASE", database},
                                                    {"CG_LOCAL_PORT", std::to_string(local.port)},
                                                    {"CG_CLOUD_HOST", "127.0.0.1"},
                                                    {"CG_CLOUD_PORT", std::to_string(proxy->port)},
                                                    {"CG_CLOUD_PLAINTEXT", "yes"}};
    hub::Hub app(hub::settingsFrom([&](const std::string& name) {
        const auto found = values.find(name);
        return found == values.end() ? std::string() : found->second;
    }));
    Device console(local.port, "console", "");
    const std::string commands = "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/commands";
    auto run = [&](const std::function<bool()>& done, std::chrono::seconds limit = 60s) {
        const auto deadline = Steady::now() + limit;
        while (Steady::now() < deadline) {
            app.step(50ms);
            acknowledge();
            if (done()) {
                return true;
            }
        }
        return false;
    };
    // The same command, so the hub counts it once, until the hub is subscribed and the match has started.
    const auto begin = Steady::now();
    while (firstArrivals().empty() && Steady::now() - begin < 30s) {
        console.publish(commands, startCommand(3));
        run([&] { return !firstArrivals().empty(); }, 1s);
    }
    ASSERT_EQ(firstArrivals(), (std::vector<int>{1}));

    proxy->cut();
    for (int id = 1; id <= 3; ++id) {
        console.publish(commands, goalCommand(id));
    }
    run([] { return false; }, 4s);
    EXPECT_EQ(firstArrivals(), (std::vector<int>{1}));
    proxy->restore();

    ASSERT_TRUE(run([&] { return rowsOf(database) == 0; }));
    EXPECT_EQ(firstArrivals(), IN_ORDER_1_TO_5);
    EXPECT_TRUE(everyCopyIsIdentical());
}

}
}
