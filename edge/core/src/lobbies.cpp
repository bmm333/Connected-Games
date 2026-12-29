#include "cg/core/lobbies.hpp"

namespace cg {

Lobbies::Lobbies(SeatStore& store, Random& random, LobbyScreen& screen, const std::set<TableId>& tables, Time now)
    : store_(store), screen_(screen) {
    std::map<TableId, Seats> seated = store_.seated();
    for (const TableId& table : tables) {
        const Lobby& lobby = lobbies_.emplace(table, Lobby(random, now, std::move(seated[table]))).first->second;
        screen_.show(table, lobby);
    }
}

std::optional<Refusal> Lobbies::join(const TableId& table, Side side, const Seat& seat, const std::string& code,
                                     const CommandId& cause, Time now) {
    return change(table, cause, [&](Lobby& lobby) { return lobby.join(side, seat, code, now); });
}

std::optional<Refusal> Lobbies::leave(const TableId& table, const std::string& participantId, const CommandId& cause,
                                      Time now) {
    return change(table, cause, [&](Lobby& lobby) { return lobby.leave(participantId, now); });
}

std::optional<Refusal> Lobbies::clear(const TableId& table, const CommandId& cause, Time now) {
    return change(table, cause, [&](Lobby& lobby) {
        lobby.clear(now);
        return std::optional<Refusal>();
    });
}

Game Lobbies::fill(const TableId& table, Game game) const {
    const Lobby* lobby = find(table);
    return lobby == nullptr ? game : lobby->fill(std::move(game));
}

void Lobbies::taken(const TableId& table, Time now) {
    const auto found = lobbies_.find(table);
    if (found == lobbies_.end()) {
        return;
    }
    found->second.clear(now);
    screen_.show(table, found->second);
}

void Lobbies::tick(Time now) {
    for (auto& [table, lobby] : lobbies_) {
        if (lobby.tick(now)) {
            screen_.show(table, lobby);
        }
    }
}

const Lobby* Lobbies::find(const TableId& table) const {
    const auto found = lobbies_.find(table);
    return found == lobbies_.end() ? nullptr : &found->second;
}

std::optional<Refusal> Lobbies::change(const TableId& table, const CommandId& cause, const Change& change) {
    const auto found = lobbies_.find(table);
    if (found == lobbies_.end()) {
        return Refusal::UnknownTable;
    }
    Lobby next = found->second;
    if (const auto refusal = change(next)) {
        return refusal;
    }
    store_.keep(table, next.seats(), cause);
    found->second = std::move(next);
    screen_.show(table, found->second);
    return std::nullopt;
}

}
