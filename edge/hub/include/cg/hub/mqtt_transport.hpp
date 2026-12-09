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

struct mosquitto;
struct mosquitto_message;

namespace cg::hub {


struct TlsFiles {
    std::string ca;
    std::string certificate;
    std::string key;
};

struct MqttSettings {
    std::string host;
    int port = 8883;
    std::string venueId;
    // Empty only for the broker of the development machine.
    std::optional<TlsFiles> tls;
};

// libmosquitto behind the Transport port.Network lives on a thread of this class: its callbacks only
class MqttTransport : public Transport {
public:
    explicit MqttTransport(const MqttSettings& settings);
    ~MqttTransport() override;
    MqttTransport(const MqttTransport&) = delete;
    MqttTransport& operator=(const MqttTransport&) = delete;

    bool connected() const override;
    bool publish(const std::string& topic, const std::string& payload) override;
    // Sleeps until the broker has news or the time is up, then returns the answers received. No busy polling.
    std::vector<Answer> receive(std::chrono::milliseconds patience);

private:
    static void onConnect(mosquitto* client, void* self, int result);
    static void onDisconnect(mosquitto* client, void* self, int result);
    static void onMessage(mosquitto* client, void* self, const mosquitto_message* message);
    void network(const std::string& host, int port);
    void wake();

    std::string answerTopic_;
    std::atomic<bool> connected_ = false;
    std::mutex mutex_;
    std::condition_variable news_;
    std::condition_variable stop_;
    std::vector<std::string> documents_;
    bool woken_ = false;
    std::atomic<bool> stopping_ = false;
    std::unique_ptr<mosquitto, void (*)(mosquitto*)> client_;
    std::thread network_;
};

}
