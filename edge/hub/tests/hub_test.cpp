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
#include "venue.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using nlohmann::json;
using Steady = std::chrono::steady_clock;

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

std::string joinCommand(int id, const std::string& side, const std::string& player, const std::string& code) {
    return command(uuid(id), "JoinSide",
                   {{"side", side}, {"participantId", player}, {"displayName", "Anna"}, {"joinCode", code}}, "APP");
}

std::string clearCommand(int id) {
    return command(uuid(id), "ClearSeats", json::object(), "BUTTON");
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
    const std::string lobby = "venues/" + REF.venue.value + "/tables/" + REF.table.value + "/lobby";
    const std::string replies = "venues/" + REF.venue.value + "/hub/replies";
    const std::string presence = "venues/" + REF.venue.value + "/hub/presence";
    const std::string hubStatus = "venues/" + REF.venue.value + "/hub/status";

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
                                                        {"CG_CLOUD_PLAINTEXT", "yes"},
                                                        {"CG_TABLES", REF.table.value}};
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

bool says(Device& screen, bool online, std::chrono::seconds limit = 20s) {
    const auto deadline = Steady::now() + limit;
    auto now = [&] {
        const json last = screen.last();
        return last.is_object() && last.at("online") == online;
    };
    while (!now() && Steady::now() < deadline) {
        std::this_thread::sleep_for(50ms);
    }
    return now();
}

TEST_F(HubTest, OnlyTheHubSaysIfItIsAliveAndTheScreensHearIt) {
    const std::string presence = "venues/" + venue + "/hub/presence";
    Device console(local.port, "console", presence, "console");
    Device kiosk(local.port, "kiosk", presence, "kiosk");
    Device sensor(local.port, "sensor", presence, "sensor");
    {
        hub::Hub app(settings());
        ASSERT_TRUE(run(app, [&] { return says(kiosk, true, 0s) && says(console, true, 0s); }));

        console.publish(presence, R"({"online":false})", true);
        idle(app);

        EXPECT_TRUE(says(kiosk, true, 0s));
        EXPECT_TRUE(sensor.received().empty());
        Device latecomer(local.port, "latecomer", presence, "kiosk");
        EXPECT_TRUE(says(latecomer, true));
    }

    EXPECT_TRUE(says(kiosk, false));
}

TEST_F(HubTest, AnOldAclCostsThePresenceNotTheHub) {
    hub::MqttSettings forbidden = settings().local;
    forbidden.presence = hub::Presence{"venues/" + venue + "/somewhere/else", "{}", "{}"};
    hub::Bell bell;

    hub::MqttTransport transport(forbidden, bell);
    const auto deadline = Steady::now() + 20s;
    while (!transport.connected() && Steady::now() < deadline) {
        bell.wait(100ms);
    }

    EXPECT_TRUE(transport.connected());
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

std::string codeOf(Device& screen) {
    const json last = screen.last();
    return last.is_object() ? last.at("joinCode").get<std::string>() : "";
}

TEST_F(HubTest, AJoinFromTheCloudSeatsThePlayerOfTheNextMatch) {
    Device server(cloud.port, "server", events);
    Device answers(cloud.port, "answers", replies);
    Device alive(cloud.port, "alive", presence);
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    Device qr(local.port, "qr", lobby, "kiosk");
    hub::Hub app(settings());
    ASSERT_TRUE(run(app, [&] { return says(alive, true, 0s) && !codeOf(qr).empty(); }));
    const std::string code = codeOf(qr);

    server.publish(commands, joinCommand(300, "RED", "player-1", code));

    ASSERT_TRUE(run(app, [&] { return !answers.received().empty(); }));
    EXPECT_EQ(answers.last(), (json{{"commandId", uuid(300)}, {"tableId", REF.table.value}, {"outcome", "ACCEPTED"}}));
    ASSERT_TRUE(run(app, [&] { return !qr.last().at("seats").empty(); }));
    EXPECT_EQ(qr.last().at("seats"),
              json::array({json{{"side", "RED"}, {"participantId", "player-1"}, {"displayName", "Anna"}}}));
    EXPECT_NE(codeOf(qr), code);
    EXPECT_EQ(answers.received().back().payload.find(code), std::string::npos);

    startMatch(app, console, kiosk);

    ASSERT_TRUE(run(app, [&] { return !server.received().empty(); }));
    const json started = json::parse(server.received().front().payload);
    EXPECT_EQ(started.at("type"), "MatchStarted");
    EXPECT_EQ(started.at("payload").at("sides").at(0),
              (json{{"side", "RED"}, {"participantId", "player-1"}, {"displayName", "Anna"}}));
    EXPECT_EQ(started.at("payload").at("sides").at(1), (json{{"side", "BLUE"}, {"displayName", "Blu"}}));
    EXPECT_EQ(kiosk.last().at("sides").at(0).at("participantId"), "player-1");
    ASSERT_TRUE(run(app, [&] { return qr.last().at("seats").empty(); }));
    EXPECT_EQ(answers.received().size(), 1u);
}

TEST_F(HubTest, AJoinWithAnOldCodeOrForAnotherTableIsRefused) {
    Device server(cloud.port, "server", "");
    Device answers(cloud.port, "answers", replies);
    Device alive(cloud.port, "alive", presence);
    Device console(local.port, "console", "", "console");
    Device qr(local.port, "qr", lobby, "kiosk");
    hub::Hub app(settings());
    ASSERT_TRUE(run(app, [&] { return says(alive, true, 0s) && !codeOf(qr).empty(); }));
    const std::string photo = codeOf(qr);
    console.publish(commands, clearCommand(301));
    ASSERT_TRUE(run(app, [&] { return codeOf(qr) != photo; }));
    const std::string second = codeOf(qr);
    console.publish(commands, clearCommand(302));
    ASSERT_TRUE(run(app, [&] { return codeOf(qr) != second; }));

    server.publish(commands, joinCommand(303, "RED", "player-1", photo));
    server.publish("venues/" + venue + "/tables/" + uuid(999) + "/commands",
                   joinCommand(304, "RED", "player-1", codeOf(qr)));

    ASSERT_TRUE(run(app, [&] { return answers.received().size() >= 2; }));
    const auto received = answers.received();
    EXPECT_EQ(json::parse(received[0].payload),
              (json{{"commandId", uuid(303)},
                    {"tableId", REF.table.value},
                    {"outcome", "REFUSED"},
                    {"reason", "BAD_CODE"}}));
    EXPECT_EQ(json::parse(received[1].payload).at("reason"), "UNKNOWN_TABLE");
    EXPECT_EQ(json::parse(received[1].payload).at("tableId"), uuid(999));
    EXPECT_TRUE(qr.last().at("seats").empty());
}

TEST_F(HubTest, TheCloudCanNeitherPlayNorClearAndTheVenueCannotSeat) {
    Device server(cloud.port, "server", "");
    Device answers(cloud.port, "answers", replies);
    Device alive(cloud.port, "alive", presence);
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    Device qr(local.port, "qr", lobby, "kiosk");
    hub::Hub app(settings());
    ASSERT_TRUE(run(app, [&] { return says(alive, true, 0s) && !codeOf(qr).empty(); }));
    const std::string code = codeOf(qr);

    server.publish(commands, startCommand(5, uuid(310)));
    server.publish(commands, clearCommand(311));
    console.publish(commands, joinCommand(312, "RED", "player-1", code));
    idle(app, 3s);

    EXPECT_TRUE(kiosk.received().empty());
    EXPECT_EQ(rows(), 0);
    EXPECT_EQ(codeOf(qr), code);
    EXPECT_TRUE(answers.received().empty());
}

TEST_F(HubTest, TheLobbyWaitsRetainedForTheScreensAndSurvivesARestart) {
    Device server(cloud.port, "server", "");
    Device alive(cloud.port, "alive", presence);
    std::string code;
    {
        Device qr(local.port, "qr", lobby, "kiosk");
        hub::Hub app(settings());
        ASSERT_TRUE(run(app, [&] { return says(alive, true, 0s) && !codeOf(qr).empty(); }));
        server.publish(commands, joinCommand(320, "BLUE", "player-1", codeOf(qr)));
        ASSERT_TRUE(run(app, [&] { return !qr.last().at("seats").empty(); }));
        code = codeOf(qr);

        Device late(local.port, "late", lobby, "kiosk");
        ASSERT_EQ(late.received().size(), 1u);
        EXPECT_TRUE(late.received()[0].retained);
        EXPECT_EQ(codeOf(late), code);
    }

    Device console(local.port, "console", lobby, "console");
    hub::Hub again(settings());

    ASSERT_TRUE(run(again, [&] { return codeOf(console) != code && !codeOf(console).empty(); }));
    EXPECT_EQ(console.last().at("seats"),
              json::array({json{{"side", "BLUE"}, {"participantId", "player-1"}, {"displayName", "Anna"}}}));
    local.recreate();
    std::this_thread::sleep_for(1s);
    Device late(local.port, "late", lobby, "kiosk");
    EXPECT_TRUE(run(again, [&] { return !codeOf(late).empty(); }));
}

TEST_F(HubTest, TheHubSaysOnTheCloudIfItIsAlive) {
    Device service(cloud.port, "service", presence);
    {
        hub::Hub app(settings());
        ASSERT_TRUE(run(app, [&] { return says(service, true, 0s); }));
        Device latecomer(cloud.port, "latecomer", presence);
        EXPECT_TRUE(says(latecomer, true));
    }

    EXPECT_TRUE(says(service, false));
}

TEST_F(HubTest, TheHubSaysItsStateOnTheCloudAtEveryConnection) {
    Device service(cloud.port, "service", hubStatus);
    Device console(local.port, "console", "", "console");
    Device kiosk(local.port, "kiosk", statuses, "kiosk");
    hub::Hub app(settings());
    ASSERT_TRUE(run(app, [&] { return !service.received().empty(); }));
    EXPECT_FALSE(service.received().front().retained);
    const json first = json::parse(service.received().front().payload);
    EXPECT_EQ(first.at("version"), CG_HUB_VERSION);
    EXPECT_EQ(first.at("tables"), json::array({REF.table.value}));
    EXPECT_EQ(first.at("pendingEvents"), 0);
    startMatch(app, console, kiosk);
    console.publish(commands, goalCommand(1));
    ASSERT_TRUE(run(app, [&] { return red(kiosk.last()) == 1; }));
    const std::size_t before = service.received().size();

    { Device impostor(cloud.port, "hub-" + venue, ""); }

    ASSERT_TRUE(run(app, [&] { return service.received().size() > before; }));
    EXPECT_FALSE(service.received().back().retained);
    EXPECT_EQ(service.last(), (json{{"version", CG_HUB_VERSION},
                                    {"tables", json::array({REF.table.value})},
                                    {"pendingEvents", 2},
                                    {"localBroker", true}}));
}

TEST_F(HubTest, OnlyTheHubWritesTheLobbyAndASensorCannotReadIt) {
    Device console(local.port, "console", "", "console");
    Device sensor(local.port, "sensor", lobby, "sensor");
    Device qr(local.port, "qr", lobby, "kiosk");
    hub::Hub app(settings());
    ASSERT_TRUE(run(app, [&] { return !codeOf(qr).empty(); }));
    const std::string code = codeOf(qr);

    console.publish(lobby, R"({"joinCode":"forged","seats":[]})", true);
    qr.publish(lobby, R"({"joinCode":"forged","seats":[]})", true);
    idle(app);

    EXPECT_EQ(codeOf(qr), code);
    EXPECT_TRUE(sensor.received().empty());
    Device late(local.port, "late", lobby, "kiosk");
    EXPECT_EQ(codeOf(late), code);
}

}
}
