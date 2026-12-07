#include "cg/core/match.hpp"

namespace cg {
namespace  {
std::optional<Side> winnerOf(EndReason reason,const Score& score){
    if(reason==EndReason::Cancelled || score.red==score.blue){
        return std::nullopt;
    }
    return score.red > score.blue ? Side::Red : Side::Blue;
}
}
Match::Match(MatchId id,TableRef table,Game game) : id_(std::move(id)),table_(std::move(table)),game_(std::move(game)) {}
std::pair<Match,Event> Match::start(MatchId id,TableRef table,Game game,Source source,const Stamper& stamp){
    if(game.pointsToWin < 1){
        throw std::invalid_argument("pointsToWin must be at least 1");
    }
    Match match(std::move(id),std::move(table),std::move(game));
    Event started=match.record(MatchStarted{match.game_},source,stamp);
    return {std::move(match),std::move(started)};
}

Match Match::replay(const std::vector<Event>& history){
    if(history.empty()||!std::holds_alternative<MatchStarted> (history.front().payload)){
        throw std::invalid_argument("A match history begins with MatchStarted");
    }
    const Event& first=history.front();
    Match match(first.match,first.table,std::get<MatchStarted>(first.payload).game);
    for(const Event& event:history){
        if(const auto* goal = std::get_if<GoalScored>(&event.payload)){
            int& points = goal->side == Side::Red ? match.score_.red : match.score_.blue;
            ++points;
        }else if(std::holds_alternative<MatchEnded>(event.payload)){
            match.closed_=true;
        }
        match.seq_=event.seq;
    }
    return match;
}


std::vector<Event> Match::goal(Side side, Source source, const Stamper& stamp){
    requireOpen();
    int& points = side ==Side::Red ? score_.red : score_.blue;
    ++points;
    std::vector<Event> events{record(GoalScored{side},source,stamp)};
    if(points>=game_.pointsToWin){
        events.push_back(close(EndReason::ScoreReached,source,stamp));
    }
    return events;
}
Event Match::end(EndReason reason, Source source, const Stamper& stamp) {
    requireOpen();
    if (reason == EndReason::ScoreReached) {
        throw std::invalid_argument("A match reaches its score only with a goal");
    }
    return close(reason, source, stamp);
}
Event Match::close(EndReason reason, Source source, const Stamper& stamp) {
    closed_ = true;
    return record(MatchEnded{reason, score_, winnerOf(reason, score_)}, source, stamp);
}
Event Match::record(Payload payload, Source source, const Stamper& stamp) {
    Stamp next = stamp();
    return Event{std::move(next.id), table_, id_, ++seq_, next.at, source, std::move(payload)};
}

void Match::requireOpen() const {
    if (closed_) {
        throw MatchClosed();
    }
}

}
