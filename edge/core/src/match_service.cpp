#include "cg/core/match_service.hpp"

namespace cg {

MatchService::MatchService(Outbox& outbox, Clock& clock, IdGenerator& ids, MatchListener& listener)
    : outbox_(outbox), clock_(clock), ids_(ids), listener_(listener) {
    for (const auto& history : outbox_.openMatches()) {
        Match match = Match::replay(history);
        matches_.insert_or_assign(history.front().table.table, std::move(match));
        // The screens must show a restored match too.
        listener_.committed(history);
    }
}

MatchId MatchService::start(const TableRef& table, const Game& game, Source source, const CommandId& cause) {
    if (matches_.contains(table.table)) {
        throw TableBusy();
    }
    MatchId id{ids_.next()};
    auto [match, started] = Match::start(id, table, game, source, stamper());
    outbox_.append({started}, cause);
    matches_.emplace(table.table, std::move(match));
    listener_.committed({started});
    return id;
}

Score MatchService::goal(const TableId& table, Side side, Source source, const CommandId& cause) {
    Match next = active(table);
    const auto events = next.goal(side, source, stamper());
    return commit(table, std::move(next), events, cause);
}

Score MatchService::end(const TableId& table, EndReason reason, Source source, const CommandId& cause) {
    Match next = active(table);
    const std::vector<Event> events{next.end(reason, source, stamper())};
    return commit(table, std::move(next), events, cause);
}

const Match* MatchService::current(const TableId& table) const {
    const auto found = matches_.find(table);
    return found == matches_.end() ? nullptr : &found->second;
}

const Match& MatchService::active(const TableId& table) const {
    const Match* match = current(table);
    if (match == nullptr) {
        throw NoActiveMatch();
    }
    return *match;
}

Score MatchService::commit(const TableId& table, Match next, const std::vector<Event>& events,
                           const CommandId& cause) {
    outbox_.append(events, cause);
    const Score score = next.score();
    if (next.closed()) {
        matches_.erase(table);
    } else {
        matches_.at(table) = std::move(next);
    }
    // Last: whatever happens to the screen, disk and memory already agree.
    listener_.committed(events);
    return score;
}

Stamper MatchService::stamper() {
    return [this] { return Stamp{EventId{ids_.next()}, clock_.now()}; };
}

}
