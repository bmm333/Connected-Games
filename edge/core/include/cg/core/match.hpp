#pragma once

#include <functional>
#include <stdexcept>
#include <utility>
#include <vector>

#include "cg/core/event.hpp"

namespace cg{

struct Stamp{
    EventId id;
    Instant at;
};

using Stamper = std::function<Stamp()>;

class MatchClosed : public std::logic_error{
public:
    MatchClosed() : std::logic_error("The match is closed") {}
};

class Match{
public:
    static std::pair<Match,Event> start(MatchId id,TableRef table,Game game,Source source,const Stamper& stamp);
    static Match replay(const std::vector<Event>& history);
    std::vector<Event> goal(Side side,Source source,const Stamper& stamp);
    Event end(EndReason reason,Source source,const Stamper& stamp);
    const MatchId& id() const { return id_; }
    const Game& game() const { return game_; }
    const Score& score() const { return score_; }
    bool closed() const { return closed_; }
private:
    Match(MatchId id, TableRef table, Game game);

    Event close(EndReason reason, Source source, const Stamper& stamp);
    Event record(Payload payload, Source source, const Stamper& stamp);
    void requireOpen() const;

    MatchId id_;
    TableRef table_;
    Game game_;
    Score score_;
    int seq_ = 0;
    bool closed_ = false;
};
}
