#pragma once

#include <map>
#include <stdexcept>
#include <vector>

#include "cg/core/match.hpp"
#include "cg/core/ports.hpp"

namespace cg {

class TableBusy : public std::logic_error {
public:
    TableBusy() : std::logic_error("The table already has a match in progress") {}
};

class NoActiveMatch : public std::logic_error {
public:
    NoActiveMatch() : std::logic_error("The table has no match in progress") {}
};

class MatchService {
public:
    MatchService(Outbox& outbox, Clock& clock, IdGenerator& ids,MatchListener& listener);

    MatchId start(const TableRef& table, const Game& game, Source source,const CommandId& cause);
    Score goal(const TableId& table, Side side, Source source,const CommandId& cause);
    Score end(const TableId& table, EndReason reason, Source source,const CommandId& cause);
    const Match* current(const TableId& table) const;

private:
    const Match& active(const TableId& table) const;
    Score commit(const TableId& table, Match next, const std::vector<Event>& events,const CommandId& cause);
    Stamper stamper();

    Outbox& outbox_;
    Clock& clock_;
    IdGenerator& ids_;
    MatchListener& listener_;
    std::map<TableId, Match> matches_;
};

}
