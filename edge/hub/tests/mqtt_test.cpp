#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

#include <chrono>
#include <csignal>
#include <sys/wait.h>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <functional>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

#include <SQLiteCpp/Database.h>
#include <gtest/gtest.h>
#include <mosquitto.h>
#include <nlohmann/json.hpp>

#include "cg/core/uplink.hpp"
#include "cg/hub/event_json.hpp"
#include "cg/hub/mqtt_transport.hpp"
#include "cg/hub/sqlite_outbox.hpp"
#include "broker.hpp"
#include "hub_fixtures.hpp"
#include "venue.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using nlohmann::json;
using Steady = std::chrono::steady_clock;

class FakeCloud {
public:
    bool answers = true;

    explicit FakeCloud(int port, const char* name = "fake-cloud") {
        mosquitto_lib_init();
        client_ = mosquitto_new(name, false, this);
        mosquitto_connect_callback_set(client_, [](mosquitto* client, void* self, int) {
            mosquitto_subscribe(client, nullptr, "venues/+/tables/+/matches/+/events", 1);
            static_cast<FakeCloud*>(self)->ready_ = true;
        });
        mosquitto_disconnect_callback_set(client_, [](mosquitto*, void* self, int) {
            static_cast<FakeCloud*>(self)->ready_ = false;
        });
        mosquitto_message_callback_set(client_, [](mosquitto*, void* self, const mosquitto_message* message) {
            static_cast<FakeCloud*>(self)->handle(
                {message->topic, std::string(static_cast<const char*>(message->payload),
                                             static_cast<std::size_t>(message->payloadlen)),
                 message->qos});
        });
        mosquitto_reconnect_delay_set(client_, 1, 1, false);
        mosquitto_connect_async(client_, "127.0.0.1", port, 30);
        mosquitto_loop_start(client_);
    }

    ~FakeCloud() {
        const bool listening = ready_;
        mosquitto_disconnect(client_);
        mosquitto_loop_stop(client_, !listening);
        mosquitto_destroy(client_);
        mosquitto_lib_cleanup();
    }

    void waitUntilListening() {
        const auto deadline = Steady::now() + 30s;
        while (!ready_ && Steady::now() < deadline) {
            std::this_thread::sleep_for(20ms);
        }
        std::this_thread::sleep_for(200ms);
        ASSERT_TRUE(ready_);
    }

    void publish(const std::string& topic, const std::string& payload) {
        ASSERT_EQ(mosquitto_publish(client_, nullptr, topic.c_str(), static_cast<int>(payload.size()),
                                    payload.data(), 1, false),
                  MOSQ_ERR_SUCCESS);
    }

    std::vector<Received> received() {
        const std::lock_guard lock(mutex_);
        return received_;
    }

    std::size_t distinct() {
        std::vector<std::string> ids;
        for (const auto& one : received()) {
            const std::string id = json::parse(one.payload).at("eventId");
            if (std::find(ids.begin(), ids.end(), id) == ids.end()) {
                ids.push_back(id);
            }
        }
        return ids.size();
    }

private:
    void handle(const Received& message) {
        {
            const std::lock_guard lock(mutex_);
            received_.push_back(message);
        }
        if (answers) {
            const json event = json::parse(message.payload);
            const json answer{{"venueId", event.at("venueId")},
                              {"acknowledged", json::array({event.at("eventId")})},
                              {"processedAt", "2026-12-07T10:00:00Z"}};
            const std::string topic = "venues/" + event.at("venueId").get<std::string>() + "/hub/ack";
            const std::string payload = answer.dump();
            mosquitto_publish(client_, nullptr, topic.c_str(), static_cast<int>(payload.size()), payload.data(), 1,
                              false);
        }
    }

    mosquitto* client_ = nullptr;
    std::atomic<bool> ready_ = false;
    std::mutex mutex_;
    std::vector<Received> received_;
};

struct MqttTest : ::testing::Test {
    TempDirectory directory;
    Broker broker;
    hub::SqliteOutbox outbox{directory.database()};

    hub::Bell bell;

    hub::MqttSettings settings() {
        return {"127.0.0.1", broker.port, "hub-" + REF.venue.value, {answerTopic()}, std::nullopt, std::nullopt};
    }

    std::vector<Answer> receive(hub::MqttTransport& transport, std::chrono::milliseconds patience) {
        bell.wait(patience);
        std::vector<Answer> answers;
        for (const hub::Incoming& message : transport.take()) {
            try {
                answers.push_back(hub::answerFromJson(message.payload));
            } catch (const std::exception&) {
            }
        }
        return answers;
    }

    bool run(hub::MqttTransport& transport, Uplink& uplink, const std::function<bool()>& done,
             std::chrono::seconds limit = 40s) {
        const auto deadline = Steady::now() + limit;
        while (Steady::now() < deadline) {
            for (const Answer& answer : receive(transport, 50ms)) {
                uplink.answered(answer);
            }
            uplink.tick(Steady::now());
            if (done()) {
                return true;
            }
        }
        return false;
    }

    bool waitConnected(hub::MqttTransport& transport) {
        const auto deadline = Steady::now() + 30s;
        while (!transport.connected() && Steady::now() < deadline) {
            receive(transport, 50ms);
        }
        return transport.connected();
    }

    int rows() {
        SQLite::Database db(directory.database(), SQLite::OPEN_READONLY, 5000);
        return db.execAndGet("SELECT COUNT(*) FROM outbox").getInt();
    }

    std::string answerTopic() const { return "venues/" + REF.venue.value + "/hub/ack"; }

    std::string accepting(const Event& event) const {
        return json{{"venueId", REF.venue.value},
                    {"acknowledged", json::array({event.id.value})},
                    {"processedAt", "2026-12-07T10:00:00Z"}}
            .dump();
    }
};

TEST_F(MqttTest, TheEventsReachTheCloudInOrderAndLeaveTheOutbox) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    outbox.append({started(1)}, command());
    outbox.append({goal(1, 2)}, command());
    outbox.append({ended(1, 3)}, command());
    hub::MqttTransport transport(settings(), bell);
    Uplink uplink(outbox, transport);

    ASSERT_TRUE(run(transport, uplink, [&] { return rows() == 0; }));

    const auto messages = cloud.received();
    ASSERT_EQ(messages.size(), 3u);
    for (int i = 0; i < 3; ++i) {
        EXPECT_EQ(json::parse(messages[i].payload).at("seq"), i + 1);
        EXPECT_EQ(messages[i].topic, hub::topicOf(goal(1, 2)));
    }
    EXPECT_EQ(messages[1].payload, hub::toJson(goal(1, 2)));
    EXPECT_EQ(messages[1].qos, 1);
    FakeCloud latecomer(broker.port, "latecomer");
    latecomer.waitUntilListening();
    EXPECT_TRUE(latecomer.received().empty());
}

TEST_F(MqttTest, AHubStartedWithoutABrokerDeliversWhenItAppears) {
    outbox.append({started(1), goal(1, 2)}, command());
    hub::MqttTransport transport(settings(), bell);
    Uplink uplink(outbox, transport);
    run(transport, uplink, [] { return false; }, 3s);
    ASSERT_FALSE(transport.connected());
    ASSERT_EQ(outbox.pending(10).size(), 2u);

    broker.start();
    FakeCloud cloud(broker.port);

    ASSERT_TRUE(run(transport, uplink, [&] { return outbox.pending(10).empty(); }));
    EXPECT_EQ(cloud.distinct(), 2u);
}

TEST_F(MqttTest, NothingIsLostWhenTheBrokerGoesDownInTheMiddle) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    hub::MqttTransport transport(settings(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 2s});
    outbox.append({started(1)}, command());
    ASSERT_TRUE(run(transport, uplink, [&] { return outbox.pending(10).empty(); }));

    broker.stop();
    ASSERT_TRUE(run(transport, uplink, [&] { return !transport.connected(); }));
    outbox.append({goal(1, 2)}, command());
    outbox.append({goal(1, 3)}, command());
    outbox.append({ended(1, 4)}, command());
    run(transport, uplink, [] { return false; }, 3s);
    ASSERT_EQ(outbox.pending(10).size(), 3u);
    broker.start();

    ASSERT_TRUE(run(transport, uplink, [&] { return rows() == 0; }));
    EXPECT_EQ(cloud.distinct(), 4u);
}

TEST_F(MqttTest, AnEventWithoutAnswerIsSentAgain) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.answers = false;
    cloud.waitUntilListening();
    outbox.append({started(1)}, command());
    hub::MqttTransport transport(settings(), bell);
    Uplink uplink(outbox, transport, UplinkPolicy{20, 1s});

    ASSERT_TRUE(run(transport, uplink, [&] { return cloud.received().size() >= 2; }));

    EXPECT_EQ(cloud.received()[0].payload, cloud.received()[1].payload);
    EXPECT_EQ(outbox.pending(10).size(), 1u);
}

TEST_F(MqttTest, AnswersSentWhileTheHubWasOffAreStillDelivered) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    {
        hub::MqttTransport first(settings(), bell);
        ASSERT_TRUE(waitConnected(first));
        receive(first, 500ms);
    }
    cloud.publish(answerTopic(), accepting(started(1)));
    std::this_thread::sleep_for(500ms);

    hub::MqttTransport second(settings(), bell);
    std::vector<Answer> answers;
    const auto deadline = Steady::now() + 20s;
    while (answers.empty() && Steady::now() < deadline) {
        answers = receive(second, 100ms);
    }

    ASSERT_EQ(answers.size(), 1u);
    EXPECT_EQ(answers[0].accepted.at(0), started(1).id);
}

TEST_F(MqttTest, TheBellRingsWhenSomethingArrives) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    hub::MqttTransport transport(settings(), bell);
    ASSERT_TRUE(waitConnected(transport));
    receive(transport, 500ms);

    std::thread later([&] {
        std::this_thread::sleep_for(200ms);
        cloud.publish(answerTopic(), accepting(started(1)));
    });
    const auto before = Steady::now();
    bell.wait(10s);
    later.join();

    EXPECT_LT(Steady::now() - before, 5s);
    const auto messages = transport.take();
    ASSERT_EQ(messages.size(), 1u);
    EXPECT_EQ(messages[0].topic, answerTopic());
    EXPECT_EQ(messages[0].payload, accepting(started(1)));
    EXPECT_FALSE(messages[0].retained);
    EXPECT_GE(messages[0].at, before);
    EXPECT_TRUE(transport.take().empty());
}

TEST_F(MqttTest, ARetainedMessageReachesWhoSubscribesLater) {
    broker.start();
    hub::MqttTransport writer({"127.0.0.1", broker.port, "writer", {"nothing"}, std::nullopt, std::nullopt}, bell);
    ASSERT_TRUE(waitConnected(writer));
    ASSERT_TRUE(writer.retain("screens/one", "score"));
    std::this_thread::sleep_for(500ms);

    hub::MqttTransport reader({"127.0.0.1", broker.port, "reader", {"screens/+"}, std::nullopt, std::nullopt}, bell);
    std::vector<hub::Incoming> messages;
    const auto deadline = Steady::now() + 20s;
    while (messages.empty() && Steady::now() < deadline) {
        bell.wait(100ms);
        messages = reader.take();
    }

    ASSERT_EQ(messages.size(), 1u);
    EXPECT_EQ(messages[0].payload, "score");
    EXPECT_TRUE(messages[0].retained);
}

TEST_F(MqttTest, CountsEveryTimeTheBrokerAcceptsIt) {
    hub::MqttTransport transport(settings(), bell);
    EXPECT_EQ(transport.connections(), 0);
    broker.start();
    ASSERT_TRUE(waitConnected(transport));
    EXPECT_EQ(transport.connections(), 1);

    broker.stop();
    const auto deadline = Steady::now() + 20s;
    while (transport.connected() && Steady::now() < deadline) {
        bell.wait(100ms);
    }
    broker.start();

    ASSERT_TRUE(waitConnected(transport));
    EXPECT_EQ(transport.connections(), 2);
}

struct PresenceTest : MqttTest {
    std::string presenceTopic() const { return "venues/" + REF.venue.value + "/hub/presence"; }
    std::string anyPresence() const { return "venues/+/hub/presence"; }

    hub::MqttSettings alive() {
        hub::MqttSettings alive = settings();
        alive.presence = hub::Presence{presenceTopic(), hub::presenceJson(true), hub::presenceJson(false)};
        return alive;
    }

    static bool says(Device& screen, bool online, std::chrono::seconds limit = 20s) {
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
};

TEST_F(PresenceTest, TheHubSaysItIsAliveAndAScreenThatComesLaterStillKnows) {
    broker.start();
    hub::MqttTransport transport(alive(), bell);
    Device early(broker.port, "early", anyPresence());
    ASSERT_TRUE(says(early, true));

    Device late(broker.port, "late", anyPresence());

    ASSERT_TRUE(says(late, true));
    ASSERT_EQ(late.received().size(), 1u);
    EXPECT_EQ(late.received()[0].topic, presenceTopic());
    EXPECT_TRUE(late.received()[0].retained);
}

TEST_F(PresenceTest, ACleanStopSaysOffline) {
    broker.start();
    Device screen(broker.port, "screen", anyPresence());
    {
        hub::MqttTransport transport(alive(), bell);
        ASSERT_TRUE(says(screen, true));
    }

    EXPECT_TRUE(says(screen, false));
    Device late(broker.port, "late", anyPresence());
    EXPECT_TRUE(says(late, false));
}

TEST_F(PresenceTest, ADeadHubIsAnnouncedOfflineByTheBroker) {
    broker.start();
    const pid_t child = ::fork();
    ASSERT_GE(child, 0);
    if (child == 0) {
        try {
            hub::Bell quiet;
            hub::MqttTransport dying(alive(), quiet);
            for (;;) {
                ::pause();
            }
        } catch (...) {
            ::_exit(2);
        }
    }
    Device screen(broker.port, "screen", anyPresence());
    ASSERT_TRUE(says(screen, true));

    ::kill(child, SIGKILL);
    int status = 0;
    ASSERT_EQ(::waitpid(child, &status, 0), child);
    ASSERT_TRUE(WIFSIGNALED(status));

    EXPECT_TRUE(says(screen, false));
    Device late(broker.port, "late", anyPresence());
    EXPECT_TRUE(says(late, false));
}

TEST_F(PresenceTest, AHubThatComesBackSaysItAgain) {
    broker.start();
    hub::MqttTransport transport(alive(), bell);
    ASSERT_TRUE(waitConnected(transport));
    ASSERT_EQ(transport.connections(), 1);

    broker.recreate();

    Device screen(broker.port, "screen", anyPresence());
    EXPECT_TRUE(says(screen, true, 40s));
    EXPECT_EQ(transport.connections(), 2);
}

TEST_F(PresenceTest, ATransportWithoutPresenceStaysSilent) {
    broker.start();
    Device screen(broker.port, "screen", anyPresence());
    {
        hub::MqttTransport transport(settings(), bell);
        ASSERT_TRUE(waitConnected(transport));
        std::this_thread::sleep_for(500ms);
    }
    std::this_thread::sleep_for(500ms);

    EXPECT_TRUE(screen.received().empty());
}

class Certificates {
public:
    Certificates() {
        std::string pattern = (std::filesystem::temp_directory_path() / "cg-tls-XXXXXX").string();
        if (::mkdtemp(pattern.data()) == nullptr) {
            throw std::runtime_error("no temporary directory");
        }
        path = pattern;
        authority("ca");
        authority("other-ca");
        std::ofstream(path + "/san.ext") << "subjectAltName=IP:127.0.0.1\n";
        signedBy("server", "-extfile san.ext");
        signedBy("hub", "");
        std::ofstream(path + "/mosquitto.conf")
            << "listener 1883\ncafile /certs/ca.crt\ncertfile /certs/server.crt\n"
               "keyfile /certs/server.key\nrequire_certificate true\nallow_anonymous true\n";
        shell("chmod 755 . && chmod 644 *");
    }
    ~Certificates() { std::filesystem::remove_all(path); }

    hub::TlsFiles files(const std::string& authority = "ca") const {
        return {path + "/" + authority + ".crt", path + "/hub.crt", path + "/hub.key"};
    }

    std::string path;

private:
    void shell(const std::string& command) const {
        if (std::system(("cd " + path + " && { " + command + "; } > /dev/null 2>&1").c_str()) != 0) {
            throw std::runtime_error(command + " failed");
        }
    }

    void authority(const std::string& name) const {
        shell("openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=" + name + " -keyout " + name +
              ".key -out " + name + ".crt");
    }

    void signedBy(const std::string& name, const std::string& extensions) const {
        shell("openssl req -newkey rsa:2048 -nodes -subj /CN=" + name + " -keyout " + name + ".key -out " + name +
              ".csr && openssl x509 -req -in " + name + ".csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 1 " +
              extensions + " -out " + name + ".crt");
    }
};

struct TlsTest : ::testing::Test {
    Certificates certificates;
    Broker broker;

    void SetUp() override {
        broker.options = "-v " + certificates.path + ":/certs:ro";
        broker.config = "/certs/mosquitto.conf";
        broker.start();
    }

    bool connects(const std::string& host, const hub::TlsFiles& files, std::chrono::seconds patience) {
        hub::Bell bell;
        hub::MqttTransport transport({host, broker.port, "hub", {"venue/ack"}, files, std::nullopt}, bell);
        const auto deadline = Steady::now() + patience;
        while (!transport.connected() && Steady::now() < deadline) {
            bell.wait(50ms);
        }
        return transport.connected();
    }
};

TEST_F(TlsTest, AHubWithItsCertificateGetsIn) {
    EXPECT_TRUE(connects("127.0.0.1", certificates.files(), 30s));
}

TEST_F(TlsTest, ABrokerOfAnotherAuthorityIsNotTrusted) {
    ASSERT_TRUE(connects("127.0.0.1", certificates.files(), 30s));

    EXPECT_FALSE(connects("127.0.0.1", certificates.files("other-ca"), 5s));
}

TEST_F(TlsTest, TheNameInTheServerCertificateIsChecked) {
    ASSERT_TRUE(connects("127.0.0.1", certificates.files(), 30s));

    EXPECT_FALSE(connects("localhost", certificates.files(), 5s));
}

hub::MqttSettings alone(const std::string& host, int port) {
    return {host, port, "hub", {"venue/ack"}, std::nullopt, std::nullopt};
}

TEST(Bell, SleepsUntilTheTimeIsUp) {
    hub::Bell bell;
    const auto before = Steady::now();

    bell.wait(300ms);

    EXPECT_GE(Steady::now() - before, 300ms);
}

TEST(Bell, ARingBeforeTheWaitIsNotSleptOver) {
    hub::Bell bell;
    bell.ring();
    const auto before = Steady::now();

    bell.wait(10s);

    EXPECT_LT(Steady::now() - before, 1s);
    bell.wait(300ms);
    EXPECT_GE(Steady::now() - before, 300ms);
}

TEST(Bell, ARingWakesTheSleeper) {
    hub::Bell bell;
    std::thread later([&] {
        std::this_thread::sleep_for(100ms);
        bell.ring();
    });
    const auto before = Steady::now();

    bell.wait(10s);
    later.join();

    EXPECT_LT(Steady::now() - before, 5s);
}

TEST(MqttTransportAlone, StartsAndStopsAtOnceWithoutABroker) {
    const int port = freePort();
    const auto before = Steady::now();
    {
        hub::Bell bell;
        hub::MqttTransport transport(alone("127.0.0.1", port), bell);
        EXPECT_FALSE(transport.connected());
        EXPECT_FALSE(transport.publish("a", "b"));
    }
    EXPECT_LT(Steady::now() - before, 3s);
}

TEST(MqttTransportAlone, TheAttemptsGetRarerWhileTheBrokerFails) {
    const int listener = ::socket(AF_INET, SOCK_STREAM, 0);
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    socklen_t size = sizeof address;
    ASSERT_EQ(::bind(listener, reinterpret_cast<sockaddr*>(&address), size), 0);
    ASSERT_EQ(::listen(listener, 8), 0);
    ASSERT_EQ(::getsockname(listener, reinterpret_cast<sockaddr*>(&address), &size), 0);
    std::atomic<int> attempts = 0;
    std::thread slammingTheDoor([&] {
        for (int client = ::accept(listener, nullptr, nullptr); client >= 0;
             client = ::accept(listener, nullptr, nullptr)) {
            ++attempts;
            ::close(client);
        }
    });
    {
        hub::Bell bell;
        hub::MqttTransport transport(alone("127.0.0.1", ntohs(address.sin_port)), bell);
        std::this_thread::sleep_for(8500ms);
    }
    ::shutdown(listener, SHUT_RDWR);
    slammingTheDoor.join();
    ::close(listener);

    EXPECT_GE(attempts, 3);
    EXPECT_LE(attempts, 5);
}

TEST(MqttTransportAlone, ABrokenPipeDoesNotKillTheHub) {
    std::signal(SIGPIPE, SIG_DFL);
    hub::Bell bell;
    hub::MqttTransport transport(alone("127.0.0.1", freePort()), bell);

    EXPECT_EQ(std::raise(SIGPIPE), 0);
}

TEST(MqttTransportAlone, ANameThatDoesNotResolveIsNotAnError) {
    const auto before = Steady::now();
    {
        hub::Bell bell;
        hub::MqttTransport transport(alone("broker.invalid", 8883), bell);
        std::this_thread::sleep_for(1500ms);
        EXPECT_FALSE(transport.connected());
    }
    EXPECT_LT(Steady::now() - before, 10s);
}

TEST(MqttTransportAlone, RefusesMissingTlsFiles) {
    hub::Bell bell;
    hub::MqttSettings settings = alone("127.0.0.1", 1);
    settings.tls = hub::TlsFiles{"/no/ca", "/no/crt", "/no/key"};

    EXPECT_THROW(hub::MqttTransport(settings, bell), std::runtime_error);
}

}
}
