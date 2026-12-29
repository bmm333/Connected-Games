#pragma once

#include <map>
#include <string>

#include "cg/core/lobbies.hpp"
#include "cg/core/table_board.hpp"
#include "cg/hub/mqtt_transport.hpp"

namespace cg::hub {

class MqttScreen : public Screen, public LobbyScreen {
public:
    MqttScreen(MqttTransport& broker, VenueId venue);

    void show(const TableState& state) override;
    void show(const TableId& table, const Lobby& lobby) override;
    void refresh();

private:
    void keep(const std::string& topic, const std::string& payload);
    void send(const std::string& topic, const std::string& payload);

    MqttTransport& broker_;
    VenueId venue_;
    std::map<std::string, std::string> latest_;
};

}
