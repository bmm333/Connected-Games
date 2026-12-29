#include "cg/core/lobby.hpp"

#include <algorithm>
#include <cstdio>

namespace cg {

Lobby::Lobby(Random& random, Time now, Seats seats)
    : random_(&random), seats_(std::move(seats)), code_(fresh()), renewed_(now) {}

std::optional<Refusal> Lobby::join(Side side, const Seat& seat, const std::string& code, Time now) {
    if (!accepts(code)) {
        return Refusal::BadCode;
    }
    if (seatOf(seat.participantId) != seats_.end()) {
        return Refusal::AlreadySeated;
    }
    if (seats_.contains(side)) {
        return Refusal::SideTaken;
    }
    seats_.emplace(side, seat);
    renew(now);
    return std::nullopt;
}

std::optional<Refusal> Lobby::leave(const std::string& participantId, Time now) {
    const auto seat = seatOf(participantId);
    if (seat == seats_.end()) {
        return Refusal::NotSeated;
    }
    seats_.erase(seat);
    renew(now);
    return std::nullopt;
}

void Lobby::clear(Time now) {
    seats_.clear();
    renew(now);
}

bool Lobby::tick(Time now) {
    if (now - renewed_ < CODE_LIFE) {
        return false;
    }
    renew(now);
    return true;
}

Game Lobby::fill(Game game) const {
    for (const auto& [side, seat] : seats_) {
        Player& player = side == Side::Red ? game.red : game.blue;
        if (!player.participantId) {
            player = Player{seat.participantId, seat.displayName};
        }
    }
    return game;
}

bool Lobby::accepts(const std::string& code) const {
    return !code.empty() && (code == code_ || code == previous_);
}

Seats::const_iterator Lobby::seatOf(const std::string& participantId) const {
    return std::find_if(seats_.begin(), seats_.end(),
                        [&](const auto& seat) { return seat.second.participantId == participantId; });
}

void Lobby::renew(Time now) {
    previous_ = std::move(code_);
    code_ = fresh();
    renewed_ = now;
}

std::string Lobby::fresh() {
    const auto high = static_cast<unsigned long long>(random_->next());
    const auto low = static_cast<unsigned long long>(random_->next());
    char text[33];
    std::snprintf(text, sizeof text, "%016llx%016llx", high, low);
    return text;
}

}
