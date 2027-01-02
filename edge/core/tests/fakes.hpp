#pragma once

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <map>
#include <set>
#include <stdexcept>
#include <string>
#include <utility>
#include <variant>
#include <vector>

#include <gtest/gtest.h>

#include "cg/core/lobbies.hpp"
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

struct FakeOutbox : Outbox, SeatStore {
    std::vector<std::vector<Event>> batches;
    bool broken = false;
    std::vector<std::vector<Event>> stored;
    bool unreadable = false;

    std::set<std::string> causes;
    bool failNext = false;
    std::map<TableId, Seats> seats;

    void append(const std::vector<Event>& events, const CommandId& cause) override {
        remember(cause);
        if (!events.empty()) {
            batches.push_back(events);
        }
        for (const Event& event : events) {
            if (std::holds_alternative<MatchStarted>(event.payload)) {
                seats.erase(event.table.table);
            }
        }
    }

    void keep(const TableId& table, const Seats& kept, const CommandId& cause) override {
        remember(cause);
        seats[table] = kept;
    }

    std::map<TableId, Seats> seated() override { return seats; }

    void remember(const CommandId& cause) {
        if (broken || failNext) {
            failNext = false;
            throw std::runtime_error("disk full");
        }
        if (!causes.insert(cause.value).second) {
            throw std::runtime_error("command stored twice");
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

struct FakeRandom : Random {
    std::uint64_t value = 0;

    std::uint64_t next() override { return ++value; }
};

inline std::string codeOf(std::uint64_t high, std::uint64_t low) {
    char text[33];
    std::snprintf(text, sizeof text, "%016llx%016llx", static_cast<unsigned long long>(high),
                  static_cast<unsigned long long>(low));
    return text;
}

struct FakeLobbyScreen : LobbyScreen {
    std::vector<std::pair<TableId, Lobby>> shown;

    void show(const TableId& table, const Lobby& lobby) override { shown.emplace_back(table, lobby); }
};

struct FakeReplies : SeatReplies {
    std::vector<SeatAnswer> answers;

    void answer(const SeatAnswer& answer) override { answers.push_back(answer); }
};

struct FakeQueue : DeliveryQueue {
    std::vector<cg::Message> waiting;
    std::vector<std::string> accepted;
    std::vector<std::string> rejected;
    bool keepAfterSettle = false;
    bool unreadable = false;
    int reads = 0;
    int purges = 0;
    int settles = 0;

    std::vector<cg::Message> pending(int limit) override {
        ++reads;
        const auto count = std::min(static_cast<std::size_t>(limit), waiting.size());
        return {waiting.begin(), waiting.begin() + static_cast<long>(count)};
    }

    int unanswered() override {
        if (unreadable) {
            throw std::runtime_error("database is locked");
        }
        return static_cast<int>(waiting.size());
    }

    void settle(const std::vector<EventId>& ok, const std::vector<Rejection>& no) override {
        ++settles;
        std::vector<EventId> gone = ok;
        for (const auto& id : ok) {
            accepted.push_back(id.value);
        }
        for (const auto& rejection : no) {
            rejected.push_back(rejection.id.value + ":" + rejection.reason);
            gone.push_back(rejection.id);
        }
        if (!keepAfterSettle) {
            std::erase_if(waiting, [&](const cg::Message& m) { return std::ranges::find(gone, m.id) != gone.end(); });
        }
    }

    int purge() override {
        EXPECT_GT(settles, purges);
        ++purges;
        return 0;
    }
};

struct FakeTransport : Transport {
    bool up = true;
    std::size_t room = 1000;
    std::string refused;
    std::vector<std::string> published;

    bool connected() const override { return up; }

    bool publish(const std::string& topic, const std::string& payload) override {
        if (published.size() >= room || payload == refused) {
            return false;
        }
        published.push_back(topic + "|" + payload);
        return true;
    }
};

}
