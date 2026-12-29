#pragma once
#include <chrono>
#include <map>
#include <optional>
#include <string>
#include <variant>

#include "cg/core/lobbies.hpp"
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
struct ClearSeats {};
struct JoinSide {
    Side side;
    Seat seat;
    std::string joinCode;
};
struct LeaveSide {
    std::string participantId;
};
using Action = std::variant<StartMatch, ScoreGoal, EndMatch, ClearSeats, JoinSide, LeaveSide>;
struct Command{
    CommandId id;
    TableId table;
    Source source;
    Action action;
};
enum class Origin { Venue, Cloud };
enum class Outcome {Applied,Duplicate,Bounce,Refused};
class TableController{
public:
    using Time = std::chrono::steady_clock::time_point;
    TableController(MatchService& matches, Lobbies& lobbies, Outbox& outbox, SeatReplies& replies, TenantId tenant,
                    VenueId venue, std::chrono::milliseconds bounceWindow = std::chrono::seconds(2));
    Outcome handle(const Command& command, Origin origin, Time now);
private:
    bool bounces(const Command& command,Time now) const;
    Outcome seat(const Command& command, Origin origin, Time now);
    std::optional<Refusal> change(const Command& command, Time now);
    void apply(const Command& command,Time now);
    MatchService& matches_;
    Lobbies& lobbies_;
    Outbox& outbox_;
    SeatReplies& replies_;
    //comand only names the table
    TenantId tenant_;
    VenueId venue_;
    std::chrono::milliseconds bounceWindow_;
    std::map<TableId, Time> lastGoal_;
};
}
