#pragma once
#include <chrono>
#include <map>

#include "cg/core/ports.hpp"

namespace cg {

struct UplinkPolicy{
    //how many events may wait for a answer at once.
    int window=20;
    std::chrono::seconds resendAfter{30};
};

//send what outbox holds and apply answer of cloud. knows nothing about mqtt
//retries and time outs tested without network.
class Uplink{
public:
    //we are using rp Zero W , which has no battery clock.
    using Time=std::chrono::steady_clock::time_point;
    Uplink(DeliveryQueue& queue,Transport& transport,UplinkPolicy policy={});
    void tick(Time now);
    void answered(const Answer& answer);

private:
    DeliveryQueue& queue_;
    Transport& transport_;
    UplinkPolicy policy_;
    // When each event still waiting for an answer was last sent.
    std::map<EventId, Time> sent_;
};

}
