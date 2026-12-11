#include "cg/core/table_board.hpp"

namespace cg {

TableBoard::TableBoard(Screen& screen) : screen_(screen) {}

void TableBoard::committed(const std::vector<Event>& events) {
    if (events.empty()) {
        return;
    }
    for (const Event& event : events) {
        if (const auto* started = std::get_if<MatchStarted>(&event.payload)) {
            tables_.insert_or_assign(event.table.table,
                                     TableState{event.table, event.match, started->game, MatchStatus::InProgress,
                                                Score{}, std::nullopt, event.occurredAt, std::nullopt});
            continue;
        }
        TableState& state = tables_.at(event.table.table);
        if (const auto* goal = std::get_if<GoalScored>(&event.payload)) {
            int& points = goal->side == Side::Red ? state.score.red : state.score.blue;
            ++points;
        } else {
            const auto& ended = std::get<MatchEnded>(event.payload);
            state.status = ended.reason == EndReason::Cancelled ? MatchStatus::Cancelled : MatchStatus::Completed;
            state.score = ended.finalScore;
            state.winner = ended.winner;
            state.endedAt = event.occurredAt;
        }
    }
    // Once for the whole batch: the winning goal and the end of the match reach the screen together.
    screen_.show(tables_.at(events.front().table.table));
}

}
