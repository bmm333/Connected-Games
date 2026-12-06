#pragma once

#include <atomic>
#include <chrono>
#include <string>

#include <mqtt/async_client.h>

namespace cg::hub::adapters::out::mqtt {

class MqttConnectionStatus final : public virtual ::mqtt::callback {
public:
    MqttConnectionStatus(std::string brokerUrl, std::string clientId);
    ~MqttConnectionStatus() override;

    void connectIfDue();
    bool online() const;

    void connected(const std::string& cause) override;
    void connection_lost(const std::string& cause) override;
    void message_arrived(::mqtt::const_message_ptr message) override;
    void delivery_complete(::mqtt::delivery_token_ptr token) override;

private:
    ::mqtt::async_client client_;
    std::atomic<bool> online_{false};
    std::chrono::steady_clock::time_point nextAttempt_{};
};

}  // namespace cg::hub::adapters::out::mqtt
