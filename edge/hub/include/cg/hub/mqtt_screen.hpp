#pragma once

#include <map>
#include <string>

#include "cg/core/table_board.hpp"
#include "cg/hub/mqtt_transport.hpp"

namespace cg::hub {

class MqttScreen : public Screen {
public:
    explicit MqttScreen(MqttTransport& broker);

    void show(const TableState& state) override;
    void refresh();

private:
    void send(const std::string& topic, const std::string& payload);

    MqttTransport& broker_;
    std::map<std::string, std::string> latest_;
};

}
