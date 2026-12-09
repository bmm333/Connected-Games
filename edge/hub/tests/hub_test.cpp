#include <atomic>
#include <chrono>
#include <filesystem>
#include <functional>
#include <map>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

#include <SQLiteCpp/Database.h>
#include <gtest/gtest.h>
#include <mosquitto.h>
#include <nlohmann/json.hpp>

#include "broker.hpp"
#include "cg/hub/config.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using nlohmann::json;
using Steady = std::chrono::steady_clock;

struct Message {
    std::string topic;
    std::string payload;
    bool retained;
};

class Device {
public:
    Device(int port, const std::string& name, std::string filter, const std::string& user = "",
           const std::string& password = "secret")
        : filter_(std::move(filter)) {
        mosquitto_lib_init();
        client_ = mosquitto_new(name.c_str(), true, this);
        if (!user.empty()) {
            mosquitto_username_pw_set(client_, user.c_str(), password.c_str());
        }
        mosquitto_connect_callback_set(client_, [](mosquitto* client, void* self, int result) {
            auto& device = *static_cast<Device*>(self);
            if (result != 0) {
                device.refused_ = true;
                return;
            }
            if (!device.filter_.empty()) {
                mosquitto_subscribe(client, nullptr, device.filter_.c_str(), 1);
            }
            device.connected_ = true;
        });
        mosquitto_disconnect_callback_set(client_, [](mosquitto*, void* self, int) {
            static_cast<Device*>(self)->connected_ = false;
        });
        mosquitto_message_callback_set(client_, [](mosquitto*, void* self, const mosquitto_message* message) {
            auto& device = *static_cast<Device*>(self);
            const std::lock_guard lock(device.mutex_);
            device.received_.push_back({message->topic,
                                        std::string(static_cast<const char*>(message->payload),
                                                    static_cast<std::size_t>(message->payloadlen)),
                                        message->retain});
        });
        mosquitto_reconnect_delay_set(client_, 1, 1, false);
        mosquitto_connect_async(client_, "127.0.0.1", port, 30);
        mosquitto_loop_start(client_);
        const auto deadline = Steady::now() + 20s;
        while (!connected_ && !refused_ && Steady::now() < deadline) {
            std::this_thread::sleep_for(20ms);
        }
        std::this_thread::sleep_for(200ms);
    }

    ~Device() {
        const bool listening = connected_;
        mosquitto_disconnect(client_);
        mosquitto_loop_stop(client_, !listening);
        mosquitto_destroy(client_);
        mosquitto_lib_cleanup();
    }

    Device(const Device&) = delete;
    Device& operator=(const Device&) = delete;

    bool connected() const { return connected_; }

    void publish(const std::string& topic, const std::string& payload, bool retain = false) {
        mosquitto_publish(client_, nullptr, topic.c_str(), static_cast<int>(payload.size()), payload.data(), 1,
                          retain);
    }

    std::vector<Message> received() {
        const std::lock_guard lock(mutex_);
        return received_;
    }

    json last() {
        const auto messages = received();
        return messages.empty() || messages.back().payload.empty() ? json() : json::parse(messages.back().payload);
    }

private:
    std::string filter_;
    mosquitto* client_ = nullptr;
    std::atomic<bool> connected_ = false;
    std::atomic<bool> refused_ = false;
    std::mutex mutex_;
    std::vector<Message> received_;
};

class VenueConfiguration {
public:
    VenueConfiguration() {
        std::string pattern = (std::filesystem::temp_directory_path() / "cg-venue-XXXXXX").string();
        if (::mkdtemp(pattern.data()) == nullptr) {
            throw std::runtime_error("no temporary directory");
        }
        path = pattern;
        for (const char* file : {"mosquitto.conf", "acl"}) {
            std::filesystem::copy_file(std::string(CG_VENUE_BROKER) + "/" + file, path + "/" + file);
        }
        std::filesystem::permissions(path, std::filesystem::perms(0755));
        docker("run --rm -v " + path +
               ":/work eclipse-mosquitto:2.0.22 sh -c 'cd /work && mosquitto_passwd -b -c passwords hub secret && "
               "mosquitto_passwd -b passwords console secret && mosquitto_passwd -b passwords sensor secret && "
               "mosquitto_passwd -b passwords kiosk secret && chmod 644 passwords acl mosquitto.conf'");
    }
    ~VenueConfiguration() { std::filesystem::remove_all(path); }

    std::string path;
};

std::string command(const std::string& id, const std::string& type, const json& payload,
                    const std::string& source = "EMULATED") {
    return json{{"commandId", id}, {"type", type}, {"source", source}, {"payload", payload}}.dump();
}

std::string startCommand(int pointsToWin = 5, const std::string& id = uuid(100)) {
    return command(id, "StartMatch",
                   {{"gameTypeId", uuid(7)},
                    {"mode", "TEAM"},
                    {"pointsToWin", pointsToWin},
                    {"sides", json::array({{{"side", "RED"}, {"displayName", "Rossi"}},
                                           {{"side", "BLUE"}, {"displayName", "Blu"}}})}});
}

std::string goalCommand(int id, const std::string& side = "RED", const std::string& source = "EMULATED") {
    return command(uuid(id), "ScoreGoal", {{"side", side}}, source);
}

int red(const json& status) {
    return status.is_null() ? -1 : status.at("sides").at(0).at("score").get<int>();
}

struct HubTest : ::testing::Test {
    TempDirectory directory;
    VenueConfiguration configuration;
    Broker local;
    Broker cloud;
    const std::string venue = REF.venue.value;
    const std::string commands = "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/commands";
    const std::string statuses = "venues/" + REF.venue.value + "/tables/+/status";
    const std::string status = "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/status";
    const std::string events = "venues/" + REF.venue.value + "/tables/+/matches/+/events";

    void SetUp() override {
        local.options = "-v " + configuration.path + ":/mosquitto/config:ro";
        local.config = "/mosquitto/config/mosquitto.conf";
        local.start();
        cloud.start();
    }

    hub::HubSettings settings(const std::string& password = "secret") {
        const std::map<std::string, std::string> values{{"CG_TENANT_ID", "tenant-a"},
                                                        {"CG_VENUE_ID", venue},
                                                        {"CG_DATABASE", directory.database()},
                                                        {"CG_LOCAL_PORT", std::to_string(local.port)},
                                                        {"CG_LOCAL_USER", "hub"},
                                                        {"CG_LOCAL_PASSWORD", password},
                                                        {"CG_CLOUD_HOST", "127.0.0.1"},
                                                        {"CG_CLOUD_PORT", std::to_string(cloud.port)},
                                                        {"CG_CLOUD_PLAINTEXT", "yes"}};
        return hub::settingsFrom([&](const std::string& name) {
            const auto found = values.find(name);
            return found == values.end() ? std::string() : found->second;
        });
    }

    static bool run(hub::Hub& app, const std::function<bool()>& done, std::chrono::seconds limit = 30s) {
        const auto deadline = Steady::now() + limit;
        while (Steady::now() < deadline) {
            app.step(50ms);
            if (done()) {
                return true;
            }
        }
        return false;
    }

    static void idle(hub::Hub& app, std::chrono::seconds time = 2s) {
        run(app, [] { return false; }, time);
    }

    void startMatch(hub::Hub& app, Device& console, Device& kiosk, int pointsToWin = 5) {
        const std::string document = startCommand(pointsToWin);
        const auto deadline = Steady::now() + 30s;
        while (kiosk.last().is_null() && Steady::now() < deadline) {
            console.publish(commands, document);
            run(app, [&] { return !kiosk.last().is_null(); }, 1s);
        }
        ASSERT_FALSE(kiosk.last().is_null());
    }

    int rows() {
        SQLite::Database db(directory.database(), SQLite::OPEN_READONLY, 5000);
        return db.execAndGet("SELECT COUNT(*) FROM outbox").getInt();
    }
};

TEST_F(HubTest, AGoalReachesTheScreenAndTheCloud) {
    Device server(cloud.port, "server", events);
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    console.publish(commands, goalCommand(1));

    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1 && server.received().size() >= 2; }));
    EXPECT_EQ(kiosk.received().back().topic, status);
    EXPECT_EQ(kiosk.last().at("status"), "IN_PROGRESS");
    const json goal = json::parse(server.received().back().payload);
    EXPECT_EQ(goal.at("type"), "GoalScored");
    EXPECT_EQ(goal.at("tenantId"), "tenant-a");
    EXPECT_EQ(goal.at("matchId"), kiosk.last().at("id"));
}

TEST_F(HubTest, TheAnswersOfTheCloudEmptyTheOutbox) {
    Device server(cloud.port, "server", events);
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk, 1);
    console.publish(commands, goalCommand(1));
    ASSERT_TRUE(run(app, [&] { return server.received().size() >= 3; }));
    ASSERT_EQ(rows(), 3);
    EXPECT_EQ(kiosk.last().at("status"), "COMPLETED");
    EXPECT_EQ(kiosk.last().at("winnerSide"), "RED");

    json acknowledged = json::array();
    for (const Message& message : server.received()) {
        acknowledged.push_back(json::parse(message.payload).at("eventId"));
    }
    server.publish("venues/" + venue + "/hub/ack", "garbage");
    server.publish("venues/" + venue + "/hub/ack",
                   json{{"venueId", venue}, {"acknowledged", acknowledged}, {"processedAt", "2026-12-08T10:00:00Z"}}
                       .dump());

    EXPECT_TRUE(run(app, [&] { return rows() == 0; }));
}

TEST_F(HubTest, TheTableGoesOnWithoutTheCloud) {
    cloud.stop();
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    console.publish(commands, goalCommand(1));

    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));
    EXPECT_EQ(rows(), 2);
    cloud.start();
    Device server(cloud.port, "server", events);
    EXPECT_TRUE(run(app, [&] { return server.received().size() >= 2; }, 90s));
}

TEST_F(HubTest, AKioskThatArrivesLaterGetsTheScoreAtOnce) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);
    console.publish(commands, goalCommand(1));
    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));

    Device late(local.port, "late", statuses, "kiosk");

    ASSERT_EQ(late.received().size(), 1u);
    EXPECT_TRUE(late.received()[0].retained);
    EXPECT_EQ(red(late.last()), 1);
}

TEST_F(HubTest, TheSameCommandCountsOnce) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    console.publish(commands, goalCommand(1));
    console.publish(commands, goalCommand(1));
    console.publish(commands, goalCommand(2));
    idle(app);

    EXPECT_EQ(red(kiosk.last()), 2);
}

TEST_F(HubTest, ASensorCannotScoreTwiceInARow) {
    Device console(local.port, "console", "", "console");
    Device sensor(local.port, "sensor", "", "sensor");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    sensor.publish(commands, goalCommand(1, "RED", "IR"));
    sensor.publish(commands, goalCommand(2, "RED", "IR"));
    idle(app, 3s);
    EXPECT_EQ(red(kiosk.last()), 1);

    sensor.publish(commands, goalCommand(3, "RED", "IR"));
    idle(app);
    EXPECT_EQ(red(kiosk.last()), 2);
}

TEST_F(HubTest, TheTimeOfAGoalIsWhenItArrives) {
    Device console(local.port, "console", "", "console");
    Device sensor(local.port, "sensor", "", "sensor");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    sensor.publish(commands, goalCommand(1, "RED", "IR"));
    std::this_thread::sleep_for(3s);
    sensor.publish(commands, goalCommand(2, "RED", "IR"));
    std::this_thread::sleep_for(500ms);
    idle(app);

    EXPECT_EQ(red(kiosk.last()), 2);
}

TEST_F(HubTest, ARetainedCommandIsIgnored) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    console.publish(commands, startCommand(3, uuid(555)), true);
    std::this_thread::sleep_for(300ms);
    hub::Hub app(settings());

    idle(app, 3s);

    EXPECT_TRUE(kiosk.received().empty());
    EXPECT_EQ(rows(), 0);
}

TEST_F(HubTest, AnUnreadableCommandDoesNotStopTheTable) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    console.publish(commands, "goal!");
    console.publish("venues/" + venue + "/tables/one/commands", goalCommand(1));
    console.publish(commands, goalCommand(2));

    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));
}

TEST_F(HubTest, CommandsSentWhileTheHubWasOffAreApplied) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    {
        hub::Hub app(settings());
        startMatch(app, console, kiosk);
        idle(app, 1s);
    }
    console.publish(commands, goalCommand(1));
    std::this_thread::sleep_for(500ms);

    hub::Hub again(settings());

    EXPECT_TRUE(run(again, [&] { return red(kiosk.last()) == 1; }));
}

TEST_F(HubTest, ARestartedHubShowsItsMatchAgain) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    {
        hub::Hub app(settings());
        startMatch(app, console, kiosk);
        console.publish(commands, goalCommand(1));
        ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));
        idle(app, 1s);
    }
    {
        Device eraser(local.port, "eraser", "", "hub");
        eraser.publish(status, "", true);
        std::this_thread::sleep_for(500ms);
    }
    ASSERT_TRUE(kiosk.last().is_null());

    hub::Hub again(settings());

    EXPECT_TRUE(run(again, [&] { return red(kiosk.last()) == 1; }));
}

TEST_F(HubTest, ABrokerThatLostEverythingGetsTheStatusAgain) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);
    console.publish(commands, goalCommand(1));
    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));

    local.recreate();
    std::this_thread::sleep_for(1s);
    Device late(local.port, "late", statuses, "kiosk");

    EXPECT_TRUE(run(app, [&] { return red(late.last()) == 1; }));
}

TEST_F(HubTest, AGoalThatCannotBeStoredIsAppliedWhenTheDiskIsBack) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);
    SQLite::Database other(directory.database(), SQLite::OPEN_READWRITE, 5000);
    other.exec("BEGIN IMMEDIATE");

    console.publish(commands, goalCommand(1));
    console.publish(commands, goalCommand(2, "BLUE"));
    idle(app, 7s);
    ASSERT_EQ(red(kiosk.last()), 0);
    other.exec("COMMIT");

    ASSERT_TRUE(run(app, [&] { return kiosk.last().at("sides").at(1).at("score") == 1; }));
    EXPECT_EQ(red(kiosk.last()), 1);
}

TEST_F(HubTest, TheKioskCanOnlyRead) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    kiosk.publish(commands, goalCommand(1));
    idle(app);
    EXPECT_EQ(red(kiosk.last()), 0);

    kiosk.publish(status, "{}", true);
    std::this_thread::sleep_for(500ms);
    Device late(local.port, "late", statuses, "kiosk");
    EXPECT_EQ(red(late.last()), 0);
}

TEST_F(HubTest, ASensorCannotReadTheScreensNorAConsoleFakeOne) {
    Device console(local.port, "console", "", "console");
    Device sensor(local.port, "sensor", statuses, "sensor");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);

    console.publish(status, "{}", true);
    idle(app);

    EXPECT_TRUE(sensor.received().empty());
    EXPECT_EQ(red(kiosk.last()), 0);
}

TEST_F(HubTest, AHugeCommandIsStoppedByTheBroker) {
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    startMatch(app, console, kiosk);
    json huge = json::parse(goalCommand(1));
    huge["padding"] = std::string(20000, 'x');

    console.publish(commands, huge.dump());
    console.publish(commands, goalCommand(2));
    idle(app);

    EXPECT_EQ(red(kiosk.last()), 1);
}

TEST_F(HubTest, NobodyGetsInWithoutAPassword) {
    Device anonymous(local.port, "anonymous", "");
    Device guesser(local.port, "guesser", "", "console", "wrong");
    EXPECT_FALSE(anonymous.connected());
    EXPECT_FALSE(guesser.connected());

    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings("wrong"));
    console.publish(commands, startCommand());
    idle(app, 3s);

    EXPECT_TRUE(console.connected());
    EXPECT_TRUE(kiosk.received().empty());
}

}
}
