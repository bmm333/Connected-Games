#pragma once

#include <chrono>
#include <optional>
#include <string>

#include "cg/core/event.hpp"
#include "cg/core/ports.hpp"
#include "cg/core/seat.hpp"

namespace cg {

class Lobby {
public:
    using Time = std::chrono::steady_clock::time_point;
    static constexpr std::chrono::seconds CODE_LIFE{60};

    Lobby(Random& random, Time now, Seats seats = {});

    const Seats& seats() const { return seats_; }
    const std::string& code() const { return code_; }
    std::optional<Refusal> join(Side side, const Seat& seat, const std::string& code, Time now);
    std::optional<Refusal> leave(const std::string& participantId, Time now);
    void clear(Time now);
    bool tick(Time now);
    Game fill(Game game) const;

private:
    bool accepts(const std::string& code) const;
    Seats::const_iterator seatOf(const std::string& participantId) const;
    void renew(Time now);
    std::string fresh();

    Random* random_;
    Seats seats_;
    std::string code_;
    std::optional<std::string> previous_;
    Time renewed_;
};

}
