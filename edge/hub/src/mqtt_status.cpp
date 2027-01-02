#include "cg/hub/mqtt_status.hpp"

#include "cg/hub/event_json.hpp"

namespace cg::hub {

MqttStatus::MqttStatus(MqttTransport& cloud, const VenueId& venue) : cloud_(cloud), topic_(hubStatusTopicOf(venue)) {}

bool MqttStatus::connected() const {
    return cloud_.connected();
}

int MqttStatus::connections() const {
    return cloud_.connections();
}

bool MqttStatus::send(const HubStatus& status) {
    return cloud_.publish(topic_, toJson(status));
}

}
