#include "cg/core/uplink.hpp"

namespace cg {
Uplink::Uplink(DeliveryQueue& queue,Transport& transport,UplinkPolicy policy) : queue_(queue), transport_(transport), policy_(policy){}
void Uplink::tick(Time now){
    if(!transport_.connected()){
        //what was on the way probably is lost after reconn send it again at once.
        sent_.clear();
        return;
    }
    //alwasy oldest one, new events enter window only when cloud answers
    for (const Message& message : queue_.pending(policy_.window)) {
        const auto last = sent_.find(message.id);
        if (last != sent_.end() && now - last->second < policy_.resendAfter) {
            continue;
        }
        // Stop at the first failure, so that a later event does not overtake an earlier one.
        if (!transport_.publish(message.topic, message.payload)) {
            return;
        }
        // Sending twice is safe, the cloud knows the event by its id and answers again.
        sent_.insert_or_assign(message.id, now);
    }
}
void Uplink::answered(const Answer& answer){
    queue_.settle(answer.accepted,answer.rejected);
    for(const EventId& id: answer.accepted){
        sent_.erase(id);
    }
    for(const Rejection& rejection : answer.rejected){
        sent_.erase(rejection.id);
    }
    queue_.purge();
}
}
