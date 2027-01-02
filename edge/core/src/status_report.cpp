#include "cg/core/status_report.hpp"

#include <utility>

namespace cg {

StatusReport::StatusReport(StatusChannel& cloud, DeliveryQueue& queue, const Transport& venue, std::string version,
                           std::set<TableId> tables, std::chrono::seconds every)
    : cloud_(cloud), queue_(queue), venue_(venue), version_(std::move(version)), tables_(std::move(tables)),
      every_(every) {}

void StatusReport::tick(Time now) {
    if (!cloud_.connected()) {
        return;
    }
    const int connection = cloud_.connections();
    const bool fresh = connection != reported_;
    const bool due = sentAt_ && now - *sentAt_ >= every_;
    if (!fresh && !due) {
        return;
    }
    const int pending = queue_.unanswered();
    if (cloud_.send(HubStatus{version_, tables_, pending, venue_.connected()})) {
        reported_ = connection;
        sentAt_ = now;
    }
}

}
