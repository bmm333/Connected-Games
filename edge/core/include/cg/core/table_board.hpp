#pragma once

#include <map>
#include <optional>
#include <vector>

#include "cg/core/ports.hpp"

namespace cg{

enum class MatchStatus {InProgress,Completed,Cancelled};

//what screen of table shows. Fields of match of rest api, kiosk reads both alike
struct TableState{
    TableRef table;
    MatchId match;
    Game game;
    MatchStatus status;
    Score score;
    std::optional<Side> winner;
    Instant startedAt;
    std::optional<Instant> endedAt;
};

class Screen{
    public:
        virtual ~Screen()=default;
        virtual void show(const TableState& state)=0;
};
//keeps picture of eveyr table up to date from same events which go to cloud.
class TableBoard : public MatchListener{
public:
    explicit TableBoard(Screen& screen);
    void committed(const std::vector<Event>& events) override;
private:
    Screen& screen_;
    std::map<TableId,TableState>tables_;
};
}
