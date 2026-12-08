#include "cg/core/table_controller.hpp"

namespace cg {

TableController::TableController(MatchService& matches, Outbox& outbox, TenantId tenant, VenueId venue,
                                 std::chrono::milliseconds bounceWindow)
    : matches_(matches), outbox_(outbox), tenant_(std::move(tenant)), venue_(std::move(venue)),
      bounceWindow_(bounceWindow) {}

Outcome TableController::handle(const Command& command, Time now) {
    //mqtt delivers at least once. same goal can arrive twice;
    if (outbox_.handled(command.id)) {
        return Outcome::Duplicate;
    }
    if (bounces(command, now)) {
        outbox_.append({}, command.id);
        return Outcome::Bounce;
    }
    try {
        apply(command, now);
    } catch (const std::logic_error&) {
        // Busy table, no match, invalid rule. try again would not help.
        outbox_.append({}, command.id);
        return Outcome::Refused;
    }
    return Outcome::Applied;
}

bool TableController::bounces(const Command& command, Time now) const {
    //only physical sensor bounce, simulated depend on clicking.
    if (!std::holds_alternative<ScoreGoal>(command.action) || command.source == Source::Emulated) {
        return false;
    }
    const auto last = lastGoal_.find(command.table);
    return last != lastGoal_.end() && now - last->second < bounceWindow_;
}

void TableController::apply(const Command& command, Time now) {
    if (const auto* start = std::get_if<StartMatch>(&command.action)) {
        matches_.start(TableRef{tenant_, venue_, command.table}, start->game, command.source, command.id);
        lastGoal_.erase(command.table);
    } else if (const auto* goal = std::get_if<ScoreGoal>(&command.action)) {
        matches_.goal(command.table, goal->side, command.source, command.id);
        lastGoal_.insert_or_assign(command.table, now);
    } else {
        matches_.end(command.table, std::get<EndMatch>(command.action).reason, command.source, command.id);
    }
}

}
