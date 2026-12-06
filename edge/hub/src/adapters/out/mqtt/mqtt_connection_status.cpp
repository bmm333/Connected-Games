#include "cg/hub/adapters/out/mqtt/MqttConnectionStatus.hpp"

#include <iostream>
#include <utility>

namespace cg::hub::adapters::out::mqtt {
namespace {
constexpr auto reconnectDelay = std::chrono::seconds(5);
}

MqttConnectionStatus::MqttConnectionStatus(std::string brokerUrl, std::string clientId)
    : client_(std::move(brokerUrl), std::move(clientId)) {
    client_.set_callback(*this);
}

MqttConnectionStatus::~MqttConnectionStatus() {
    if (client_.is_connected()) {
        try {
            client_.disconnect()->wait();
        } catch (const ::mqtt::exception& error) {
            std::cerr << "MQTT disconnect failed: " << error.what() << '\n';
        }
    }
}

void MqttConnectionStatus::connectIfDue() {
    if (client_.is_connected()) {
        online_.store(true);
        return;
    }

    const auto now = std::chrono::steady_clock::now();
    if (now < nextAttempt_) {
        return;
    }
    nextAttempt_ = now + reconnectDelay;

    ::mqtt::connect_options options;
    options.set_clean_session(true);
    options.set_automatic_reconnect(true);
    options.set_connect_timeout(3);

    try {
        client_.connect(options)->wait();
        online_.store(client_.is_connected());
    } catch (const ::mqtt::exception& error) {
        online_.store(false);
        std::cerr << "MQTT connection unavailable: " << error.what() << '\n';
    }
}

bool MqttConnectionStatus::online() const {
    return online_.load();
}

void MqttConnectionStatus::connected(const std::string&) {
    online_.store(true);
}

void MqttConnectionStatus::connection_lost(const std::string&) {
    online_.store(false);
}

void MqttConnectionStatus::message_arrived(::mqtt::const_message_ptr) {
}

void MqttConnectionStatus::delivery_complete(::mqtt::delivery_token_ptr) {
}

}  // namespace cg::hub::adapters::out::mqtt
