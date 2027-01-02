#pragma once

#include "cg/core/ports.hpp"
#include "cg/hub/mqtt_transport.hpp"

namespace cg::hub {

class MqttReplies : public SeatReplies {
public:
    MqttReplies(MqttTransport& cloud, const VenueId& venue);

    void answer(const SeatAnswer& answer) override;

private:
    MqttTransport& cloud_;
    std::string topic_;
};

}
