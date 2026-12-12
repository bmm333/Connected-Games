#pragma once

#include <stdlib.h>

#include <atomic>
#include <chrono>
#include <filesystem>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

#include <mosquitto.h>
#include <nlohmann/json.hpp>

#include "broker.hpp"

// A device of the venue broker (console, kiosk, sensor) and the broker configuration of infra/venue.
// Shared by the tests of the hub and of the simulator.
namespace cg::test {

using namespace std::chrono_literals;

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
        const auto deadline = std::chrono::steady_clock::now() + 20s;
        while (!connected_ && !refused_ && std::chrono::steady_clock::now() < deadline) {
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

    nlohmann::json last() {
        const auto messages = received();
        return messages.empty() || messages.back().payload.empty() ? nlohmann::json() : nlohmann::json::parse(messages.back().payload);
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

}
