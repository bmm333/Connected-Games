#pragma once

#include <chrono>
#include <optional>
#include <string>
#include <variant>

#include "cg/core/ids.hpp"

namespace cg{

    using Instant = std::chrono::sys_time<std::chrono::milliseconds>;

    enum class Side {Red,Blue};
    enum class GameMode {Individual,Team};
    enum class EndReason {ScoreReached,TimeExpired,Cancelled};
    enum class Source {Camera,Ir,Button,Emulated,App};

    struct TableRef{
        TenantId tenant;
        VenueId venue;
        TableId table;
    };
    struct Player {
        std::optional<std::string> participantId;
        std::optional<std::string> displayName;
    };
    struct Game {
        GameTypeId type;
        GameMode mode;
        int pointsToWin;
        Player red;
        Player blue;
        std::optional<TournamentMatchId> tournamentMatch;
    };

    struct Score {
        int red = 0;
        int blue = 0;

        bool operator==(const Score&) const = default;
    };
    
    struct MatchStarted {
        Game game;
    };

    struct GoalScored {
        Side side;
    };

    struct MatchEnded {
        EndReason reason;
        Score finalScore;
        std::optional<Side> winner;
    };

    using Payload = std::variant<MatchStarted, GoalScored, MatchEnded>;

    struct Event {
        EventId id;
        TableRef table;
        MatchId match;
        int seq;
        Instant occurredAt;
        Source source;
        Payload payload;
    };
}
