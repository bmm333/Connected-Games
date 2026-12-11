#pragma once

#include <set>
#include <stdexcept>
#include <string>
#include <vector>

#include "cg/core/match.hpp"
#include "cg/core/ports.hpp"

namespace cg::test {

inline Instant at(long long millis) {
    return Instant{std::chrono::milliseconds{millis}};
}

inline TableRef tableRef(const std::string& table = "table-1") {
    return TableRef{TenantId{"tenant-1"}, VenueId{"venue-1"}, TableId{table}};
}

inline Game game(int pointsToWin = 3) {
    return Game{GameTypeId{"foosball"}, GameMode::Team, pointsToWin,
                Player{"squad-r", "Rossi"}, Player{std::nullopt, "Blu"},
                TournamentMatchId{"tm-7"}};
}

struct Stamps {
    int count = 0;

    Stamper stamper() {
        return [this] {
            ++count;
            return Stamp{EventId{"event-" + std::to_string(count)}, at(1000 * count)};
        };
    }
};

inline std::vector<Event> history(const std::string& match, const std::string& table, int redGoals, int blueGoals,
                                  int pointsToWin = 5) {
    Stamps stamps;
    auto [played, started] = Match::start(MatchId{match}, tableRef(table), game(pointsToWin), Source::Button,
                                          stamps.stamper());
    std::vector<Event> events{started};
    for (int i = 0; i < redGoals + blueGoals; ++i) {
        for (Event& event : played.goal(i < redGoals ? Side::Red : Side::Blue, Source::Button, stamps.stamper())) {
            events.push_back(std::move(event));
        }
    }
    return events;
}

struct FakeClock : Clock {
    Instant time = at(5000);

    Instant now() override { return time; }
};

struct SequenceIds : IdGenerator {
    int count = 0;

    std::string next() override { return "id-" + std::to_string(++count); }
};

inline CommandId command() {
    static int count = 0;
    return CommandId{"command-" + std::to_string(++count)};
}

struct FakeListener : MatchListener {
    std::vector<std::vector<Event>> batches;

    void committed(const std::vector<Event>& events) override { batches.push_back(events); }
};

struct FakeOutbox : Outbox {
    std::vector<std::vector<Event>> batches;
    bool broken = false;
    std::vector<std::vector<Event>> stored;
    bool unreadable = false;

    std::set<std::string> causes;
    bool failNext = false;

    void append(const std::vector<Event>& events, const CommandId& cause) override {
        if (broken || failNext) {
            failNext = false;
            throw std::runtime_error("disk full");
        }
        if (!causes.insert(cause.value).second) {
            throw std::runtime_error("command stored twice");
        }
        if (!events.empty()) {
            batches.push_back(events);
        }
    }

    bool handled(const CommandId& command) override { return causes.contains(command.value); }

    std::vector<std::vector<Event>> openMatches() override {
        if (unreadable) {
            throw std::runtime_error("corrupt");
        }
        return stored;
    }
};

}
