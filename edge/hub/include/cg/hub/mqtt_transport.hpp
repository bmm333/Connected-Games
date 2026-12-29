#pragma once

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <optional>
#include <string>
#include <thread>
#include <vector>

#include "cg/core/ports.hpp"
#include "cg/hub/bell.hpp"

struct mosquitto;
struct mosquitto_message;

namespace cg::hub {


struct TlsFiles {
    std::string ca;
    std::string certificate;
    std::string key;
};

struct Login {
    std::string username;
    std::string password;
};

struct Presence {
    std::string topic;
    std::string online;
    std::string offline;
};

struct MqttSettings {
    std::string host;
    int port = 8883;
    std::string clientId;
    std::vector<std::string> subscriptions;
    // Empty only for the broker of the development machine.
    std::optional<TlsFiles> tls;
    std::optional<Login> login;
    std::optional<Presence> presence = std::nullopt;
};

struct Incoming {
    std::string topic;
    std::string payload;
    bool retained;
    std::chrono::steady_clock::time_point at;
};

// libmosquitto behind the Transport port.Network lives on a thread of this class: its callbacks only
class MqttTransport : public Transport {
public:
    MqttTransport(const MqttSettings& settings, Bell& bell);
    ~MqttTransport() override;
    MqttTransport(const MqttTransport&) = delete;
    MqttTransport& operator=(const MqttTransport&) = delete;

    bool connected() const override;
    int connections() const;
    bool publish(const std::string& topic, const std::string& payload) override;
    bool retain(const std::string& topic, const std::string& payload);
    std::vector<Incoming> take();

private:
    static void onConnect(mosquitto* client, void* self, int result);
    static void onDisconnect(mosquitto* client, void* self, int result);
    static void onMessage(mosquitto* client, void* self, const mosquitto_message* message);
    void network(const std::string& host, int port);
    bool send(const std::string& topic, const std::string& payload, bool retained);

    std::vector<std::string> subscriptions_;
    std::optional<Presence> presence_;
    Bell& bell_;
    std::atomic<bool> connected_ = false;
    std::atomic<int> connections_ = 0;
    std::mutex mutex_;
    std::condition_variable stop_;
    std::vector<Incoming> inbox_;
    std::atomic<bool> stopping_ = false;
    std::unique_ptr<mosquitto, void (*)(mosquitto*)> client_;
    std::thread network_;
};

}
