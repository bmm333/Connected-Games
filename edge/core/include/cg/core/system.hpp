#pragma once

#include <random>
#include <string>

#include "cg/core/ports.hpp"

namespace cg {

class SystemClock : public Clock {
public:
    Instant now() override;
};

class UuidV7Generator : public IdGenerator {
public:
    explicit UuidV7Generator(Clock& clock);

    std::string next() override;

private:
    Clock& clock_;
    std::mt19937_64 random_;
};

class SystemRandom : public Random {
public:
    std::uint64_t next() override;

private:
    std::random_device device_;
};

}
