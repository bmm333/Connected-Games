#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

#include <chrono>
#include <csignal>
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
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;
using nlohmann::json;
using Steady = std::chrono::steady_clock;

int freePort() {
    const int handle = ::socket(AF_INET, SOCK_STREAM, 0);
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    socklen_t size = sizeof address;
    if (handle < 0 || ::bind(handle, reinterpret_cast<sockaddr*>(&address), size) != 0 ||
        ::getsockname(handle, reinterpret_cast<sockaddr*>(&address), &size) != 0) {
        throw std::runtime_error("no free port");
    }
    ::close(handle);
    return ntohs(address.sin_port);
}

void docker(const std::string& arguments) {
    if (std::system(("docker " + arguments + " > /dev/null 2>&1").c_str()) != 0) {
        throw std::runtime_error("docker " + arguments + " failed");
    }
}

class Broker {
public:
    int port = freePort();
    std::string options;
    std::string config = "/mosquitto-no-auth.conf";

    ~Broker() {
        if (created_) {
            docker("rm -f " + name_);
        }
    }

    void start() {
        if (created_) {
            docker("start " + name_);
            return;
        }
        docker("run -d --name " + name_ + " -p 127.0.0.1:" + std::to_string(port) + ":1883 " + options +
               " eclipse-mosquitto:2.0.22 mosquitto -c " + config);
        created_ = true;
    }

    void stop() { docker("stop -t 0 " + name_); }

private:
    std::string name_ = "cg-edge-test-" + std::to_string(::getpid()) + "-" + std::to_string(port);
    bool created_ = false;
};

struct Received {
    std::string topic;
    std::string payload;
    int qos;
};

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

    hub::MqttSettings settings() { return {"127.0.0.1", broker.port, REF.venue.value, std::nullopt}; }

    static bool run(hub::MqttTransport& transport, Uplink& uplink, const std::function<bool()>& done,
                    std::chrono::seconds limit = 40s) {
        const auto deadline = Steady::now() + limit;
        while (Steady::now() < deadline) {
            for (const Answer& answer : transport.receive(50ms)) {
                uplink.answered(answer);
            }
            uplink.tick(Steady::now());
            if (done()) {
                return true;
            }
        }
        return false;
    }

    static bool waitConnected(hub::MqttTransport& transport) {
        const auto deadline = Steady::now() + 30s;
        while (!transport.connected() && Steady::now() < deadline) {
            transport.receive(50ms);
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
    hub::MqttTransport transport(settings());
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
    hub::MqttTransport transport(settings());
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
    hub::MqttTransport transport(settings());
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
    hub::MqttTransport transport(settings());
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
        hub::MqttTransport first(settings());
        ASSERT_TRUE(waitConnected(first));
        first.receive(500ms);
    }
    cloud.publish(answerTopic(), accepting(started(1)));
    std::this_thread::sleep_for(500ms);

    hub::MqttTransport second(settings());
    std::vector<Answer> answers;
    const auto deadline = Steady::now() + 20s;
    while (answers.empty() && Steady::now() < deadline) {
        answers = second.receive(100ms);
    }

    ASSERT_EQ(answers.size(), 1u);
    EXPECT_EQ(answers[0].accepted.at(0), started(1).id);
}

TEST_F(MqttTest, AnUnreadableAnswerIsDroppedAndTheNextOneWorks) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    hub::MqttTransport transport(settings());
    ASSERT_TRUE(waitConnected(transport));
    transport.receive(500ms);

    cloud.publish(answerTopic(), "garbage");
    cloud.publish(answerTopic(), accepting(started(1)));
    std::vector<Answer> answers;
    const auto deadline = Steady::now() + 20s;
    while (answers.empty() && Steady::now() < deadline) {
        answers = transport.receive(100ms);
    }

    ASSERT_EQ(answers.size(), 1u);
}

TEST_F(MqttTest, ReceiveSleepsUntilThereIsNews) {
    broker.start();
    FakeCloud cloud(broker.port);
    cloud.waitUntilListening();
    hub::MqttTransport transport(settings());
    ASSERT_TRUE(waitConnected(transport));
    transport.receive(500ms);

    auto before = Steady::now();
    EXPECT_TRUE(transport.receive(300ms).empty());
    EXPECT_GE(Steady::now() - before, 300ms);

    std::thread later([&] {
        std::this_thread::sleep_for(200ms);
        cloud.publish(answerTopic(), accepting(started(1)));
    });
    before = Steady::now();
    const auto answers = transport.receive(10s);
    later.join();
    EXPECT_EQ(answers.size(), 1u);
    EXPECT_LT(Steady::now() - before, 5s);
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
        hub::MqttTransport transport({host, broker.port, "venue", files});
        const auto deadline = Steady::now() + patience;
        while (!transport.connected() && Steady::now() < deadline) {
            transport.receive(50ms);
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

TEST(MqttTransportAlone, StartsAndStopsAtOnceWithoutABroker) {
    const int port = freePort();
    const auto before = Steady::now();
    {
        hub::MqttTransport transport({"127.0.0.1", port, "venue", std::nullopt});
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
        hub::MqttTransport transport({"127.0.0.1", ntohs(address.sin_port), "venue", std::nullopt});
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
    hub::MqttTransport transport({"127.0.0.1", freePort(), "venue", std::nullopt});

    EXPECT_EQ(std::raise(SIGPIPE), 0);
}

TEST(MqttTransportAlone, ANameThatDoesNotResolveIsNotAnError) {
    const auto before = Steady::now();
    {
        hub::MqttTransport transport({"broker.invalid", 8883, "venue", std::nullopt});
        transport.receive(1500ms);
        EXPECT_FALSE(transport.connected());
    }
    EXPECT_LT(Steady::now() - before, 10s);
}

TEST(MqttTransportAlone, RefusesMissingTlsFiles) {
    EXPECT_THROW(hub::MqttTransport({"127.0.0.1", 1, "venue", hub::TlsFiles{"/no/ca", "/no/crt", "/no/key"}}),
                 std::runtime_error);
}

}
}
