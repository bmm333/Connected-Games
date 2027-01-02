#pragma once

#include <functional>
#include <map>
#include <optional>
#include <set>
#include <string>

#include "cg/core/lobby.hpp"
#include "cg/core/ports.hpp"

namespace cg {

class LobbyScreen {
public:
    virtual ~LobbyScreen() = default;
    virtual void show(const TableId& table, const Lobby& lobby) = 0;
};

class Lobbies {
public:
    using Time = Lobby::Time;

    Lobbies(SeatStore& store, Random& random, LobbyScreen& screen, const std::set<TableId>& tables, Time now);

    std::optional<Refusal> join(const TableId& table, Side side, const Seat& seat, const std::string& code,
                                const CommandId& cause, Time now);
    std::optional<Refusal> leave(const TableId& table, const std::string& participantId, const CommandId& cause,
                                 Time now);
    std::optional<Refusal> clear(const TableId& table, const CommandId& cause, Time now);
    Game fill(const TableId& table, Game game) const;
    void taken(const TableId& table, Time now);
    void tick(Time now);
    const Lobby* find(const TableId& table) const;

private:
    using Change = std::function<std::optional<Refusal>(Lobby&)>;

    std::optional<Refusal> change(const TableId& table, const CommandId& cause, const Change& change);

    SeatStore& store_;
    LobbyScreen& screen_;
    std::map<TableId, Lobby> lobbies_;
};

}
