#pragma once

#include <compare>
#include <string>

namespace cg{

    template <class Tag>
    struct Id{
        std::string value;
        auto operator<=>(const Id&) const=default;
    };
    using EventId=Id<struct EventTag>;
    using MatchId = Id<struct MatchTag>;
using VenueId = Id<struct VenueTag>;
using TableId = Id<struct TableTag>;
using TenantId = Id<struct TenantTag>;
using GameTypeId = Id<struct GameTypeTag>;
using TournamentMatchId = Id<struct TournamentMatchTag>;
using CommandId = Id<struct CommandTag>;
}
