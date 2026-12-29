#pragma once

#include <map>
#include <string>

#include "cg/core/event.hpp"

namespace cg {

struct Seat {
    std::string participantId;
    std::string displayName;

    bool operator==(const Seat&) const = default;
};

using Seats = std::map<Side, Seat>;

enum class Refusal { BadCode, SideTaken, AlreadySeated, NotSeated, UnknownTable };

}
