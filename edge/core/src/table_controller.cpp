#include "cg/core/table_controller.hpp"

namespace cg {

namespace {

bool fromTheApp(const Command& command) {
    return std::holds_alternative<JoinSide>(command.action) || std::holds_alternative<LeaveSide>(command.action);
}

bool changesSeats(const Command& command) {
    return fromTheApp(command) || std::holds_alternative<ClearSeats>(command.action);
}

bool allowed(const Command& command, Origin origin) {
    if (fromTheApp(command)) {
        return origin == Origin::Cloud;
    }
    return origin == Origin::Venue && (changesSeats(command) || command.source != Source::App);
}

}

TableController::TableController(MatchService& matches, Lobbies& lobbies, Outbox& outbox, SeatReplies& replies,
                                 TenantId tenant, VenueId venue, std::chrono::milliseconds bounceWindow)
    : matches_(matches), lobbies_(lobbies), outbox_(outbox), replies_(replies), tenant_(std::move(tenant)),
      venue_(std::move(venue)), bounceWindow_(bounceWindow) {}

Outcome TableController::handle(const Command& command, Origin origin, Time now) {
    //mqtt delivers at least once. same goal can arrive twice;
    if (outbox_.handled(command.id)) {
        return Outcome::Duplicate;
    }
    if (!allowed(command, origin)) {
        outbox_.append({}, command.id);
        return Outcome::Refused;
    }
    if (bounces(command, now)) {
        outbox_.append({}, command.id);
        return Outcome::Bounce;
    }
    if (changesSeats(command)) {
        return seat(command, origin, now);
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

Outcome TableController::seat(const Command& command, Origin origin, Time now) {
    const std::optional<Refusal> refusal = change(command, now);
    if (refusal) {
        outbox_.append({}, command.id);
    }
    if (origin == Origin::Cloud) {
        replies_.answer(SeatAnswer{command.id, command.table, refusal});
    }
    return refusal ? Outcome::Refused : Outcome::Applied;
}

std::optional<Refusal> TableController::change(const Command& command, Time now) {
    if (const auto* join = std::get_if<JoinSide>(&command.action)) {
        return lobbies_.join(command.table, join->side, join->seat, join->joinCode, command.id, now);
    }
    if (const auto* leave = std::get_if<LeaveSide>(&command.action)) {
        return lobbies_.leave(command.table, leave->participantId, command.id, now);
    }
    return lobbies_.clear(command.table, command.id, now);
}

void TableController::apply(const Command& command, Time now) {
    if (const auto* start = std::get_if<StartMatch>(&command.action)) {
        matches_.start(TableRef{tenant_, venue_, command.table}, lobbies_.fill(command.table, start->game),
                       command.source, command.id);
        lobbies_.taken(command.table, now);
        lastGoal_.erase(command.table);
    } else if (const auto* goal = std::get_if<ScoreGoal>(&command.action)) {
        matches_.goal(command.table, goal->side, command.source, command.id);
        lastGoal_.insert_or_assign(command.table, now);
    } else {
        matches_.end(command.table, std::get<EndMatch>(command.action).reason, command.source, command.id);
    }
}

}
