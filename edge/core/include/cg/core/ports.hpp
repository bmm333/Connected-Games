#pragma once

#include <string>
#include <vector>

#include "cg/core/event.hpp"

namespace cg {

class Clock {
public:
    virtual ~Clock() = default;
    virtual Instant now() = 0;
};

class IdGenerator {
public:
    virtual ~IdGenerator() = default;
    virtual std::string next() = 0;
};

class Outbox {
public:
    virtual ~Outbox() = default;
    virtual void append(const std::vector<Event>& events) = 0;
    virtual std::vector<std::vector<Event>> openMatches()=0;
};

}
