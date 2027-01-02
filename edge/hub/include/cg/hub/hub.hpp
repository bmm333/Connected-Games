#pragma once

#include <chrono>
#include <deque>
#include <set>
#include <string>

#include "cg/core/lobbies.hpp"
#include "cg/core/match_service.hpp"
#include "cg/core/status_report.hpp"
#include "cg/core/system.hpp"
#include "cg/core/table_board.hpp"
#include "cg/core/table_controller.hpp"
#include "cg/core/uplink.hpp"
#include "cg/hub/bell.hpp"
#include "cg/hub/mqtt_replies.hpp"
#include "cg/hub/mqtt_screen.hpp"
#include "cg/hub/mqtt_status.hpp"
#include "cg/hub/mqtt_transport.hpp"
#include "cg/hub/sqlite_outbox.hpp"

namespace cg::hub {

struct HubSettings {
    TenantId tenant;
    VenueId venue;
    std::string database;
    std::set<TableId> tables;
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
        Origin origin;
        std::chrono::steady_clock::time_point arrived;
    };

    void readCommands();
    void readCloud();
    void queue(const Incoming& message, Origin origin);
    void applyCommands();
    void talkToCloud();
    void reportStatus();

    std::string acks_;
    SqliteOutbox outbox_;
    SystemClock clock_;
    UuidV7Generator ids_;
    SystemRandom random_;
    Bell bell_;
    MqttTransport local_;
    MqttScreen screen_;
    TableBoard board_;
    MatchService matches_;
    Lobbies lobbies_;
    MqttTransport cloud_;
    MqttReplies replies_;
    TableController controller_;
    Uplink uplink_;
    MqttStatus status_;
    StatusReport report_;
    std::deque<Waiting> waiting_;
    int refreshed_ = 0;
};

}
