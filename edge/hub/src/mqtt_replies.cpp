#include "cg/hub/mqtt_replies.hpp"

#include "cg/hub/event_json.hpp"

namespace cg::hub {

MqttReplies::MqttReplies(MqttTransport& cloud, const VenueId& venue) : cloud_(cloud), topic_(repliesTopicOf(venue)) {}

void MqttReplies::answer(const SeatAnswer& answer) {
    cloud_.publish(topic_, toJson(answer));
}

}
