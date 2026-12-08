#pragma once
#include <chrono>
#include <map>
#include <variant>

#include "cg/core/match_service.hpp"

namespace cg{
    struct StartMatch{
        Game game;
    };
struct ScoreGoal{
    Side side;
};
struct EndMatch{
    EndReason reason;
};
struct Command{
    CommandId id;
    TableId table;
    Source source;
    std::variant<StartMatch,ScoreGoal,EndMatch> action;
};
enum class Outcome {Applied,Duplicate,Bounce,Refused};
class TableController{
public:
    using Time = std::chrono::steady_clock::time_point;
    TableController(MatchService& matches,Outbox& outbox,TenantId tenant,VenueId venue,std::chrono::milliseconds bounceWindow= std::chrono::seconds(2));
    Outcome handle(const Command& command,Time now);
private:
    bool bounces(const Command& command,Time now) const;
    void apply(const Command& command,Time now);
    MatchService& matches_;
    Outbox& outbox_;
    //comand only names the table
    TenantId tenant_;
    VenueId venue_;
    std::chrono::milliseconds bounceWindow_;
    std::map<TableId, Time> lastGoal_;
};
}
