#pragma once

#include <chrono>
#include <optional>
#include <set>
#include <string>

#include "cg/core/ports.hpp"

namespace cg {

struct HubStatus {
    std::string version;
    std::set<TableId> tables;
    int pendingEvents = 0;
    bool localBroker = false;

    bool operator==(const HubStatus&) const = default;
};

class StatusChannel {
public:
    virtual ~StatusChannel() = default;
    virtual bool connected() const = 0;
    virtual int connections() const = 0;
    virtual bool send(const HubStatus& status) = 0;
};

class StatusReport {
public:
    using Time = std::chrono::steady_clock::time_point;

    StatusReport(StatusChannel& cloud, DeliveryQueue& queue, const Transport& venue, std::string version,
                 std::set<TableId> tables, std::chrono::seconds every = std::chrono::seconds{60});
    void tick(Time now);

private:
    StatusChannel& cloud_;
    DeliveryQueue& queue_;
    const Transport& venue_;
    std::string version_;
    std::set<TableId> tables_;
    std::chrono::seconds every_;
    int reported_ = 0;
    std::optional<Time> sentAt_;
};

}
