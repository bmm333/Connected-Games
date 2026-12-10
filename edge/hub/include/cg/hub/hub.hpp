#pragma once

#include <chrono>
#include <deque>
#include <string>

#include "cg/core/match_service.hpp"
#include "cg/core/system.hpp"
#include "cg/core/table_board.hpp"
#include "cg/core/table_controller.hpp"
#include "cg/core/uplink.hpp"
#include "cg/hub/bell.hpp"
#include "cg/hub/mqtt_screen.hpp"
#include "cg/hub/mqtt_transport.hpp"
#include "cg/hub/sqlite_outbox.hpp"

namespace cg::hub {

struct HubSettings {
    TenantId tenant;
    VenueId venue;
    std::string database;
    MqttSettings local;
    MqttSettings cloud;
};

class Hub {
public:
    explicit Hub(const HubSettings& settings);

    void step(std::chrono::milliseconds patience);

private:
    struct Waiting {
        Command command;
        std::chrono::steady_clock::time_point arrived;
    };

    void readCommands();
    void applyCommands();
    void talkToCloud();

    SqliteOutbox outbox_;
    SystemClock clock_;
    UuidV7Generator ids_;
    Bell bell_;
    MqttTransport local_;
    MqttScreen screen_;
    TableBoard board_;
    MatchService matches_;
    TableController controller_;
    MqttTransport cloud_;
    Uplink uplink_;
    std::deque<Waiting> waiting_;
    int refreshed_ = 0;
};

}
