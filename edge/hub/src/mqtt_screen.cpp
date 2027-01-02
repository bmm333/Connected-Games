#include "cg/hub/mqtt_screen.hpp"

#include "cg/hub/event_json.hpp"

namespace cg::hub {

MqttScreen::MqttScreen(MqttTransport& broker, VenueId venue) : broker_(broker), venue_(std::move(venue)) {}

void MqttScreen::show(const TableState& state) {
    keep(statusTopicOf(state), toJson(state));
}

void MqttScreen::show(const TableId& table, const Lobby& lobby) {
    keep(lobbyTopicOf(venue_, table), toJson(lobby));
}

void MqttScreen::refresh() {
    for (const auto& [topic, payload] : latest_) {
        send(topic, payload);
    }
}

void MqttScreen::keep(const std::string& topic, const std::string& payload) {
    const auto entry = latest_.insert_or_assign(topic, payload).first;
    send(entry->first, entry->second);
}

void MqttScreen::send(const std::string& topic, const std::string& payload) {
    if (broker_.connected()) {
        broker_.retain(topic, payload);
    }
}

}
