#pragma once

#include <string>

#include "cg/core/status_report.hpp"
#include "cg/hub/mqtt_transport.hpp"

namespace cg::hub {

class MqttStatus : public StatusChannel {
public:
    MqttStatus(MqttTransport& cloud, const VenueId& venue);

    bool connected() const override;
    int connections() const override;
    bool send(const HubStatus& status) override;

private:
    MqttTransport& cloud_;
    std::string topic_;
};

}
