#include "cg/hub/mqtt_screen.hpp"

#include "cg/hub/event_json.hpp"

namespace cg::hub {

MqttScreen::MqttScreen(MqttTransport& broker) : broker_(broker) {}

void MqttScreen::show(const TableState& state) {
    const std::string topic = statusTopicOf(state);
    const auto entry = latest_.insert_or_assign(topic, toJson(state)).first;
    send(entry->first, entry->second);
}

void MqttScreen::refresh() {
    for (const auto& [topic, payload] : latest_) {
        send(topic, payload);
    }
}

void MqttScreen::send(const std::string& topic, const std::string& payload) {
    if (broker_.connected()) {
        broker_.retain(topic, payload);
    }
}

}
