#pragma once

#include <cstdlib>
#include <filesystem>
#include <stdexcept>
#include <string>

#include <gtest/gtest.h>

#include "cg/core/event.hpp"
#include "fakes.hpp"

namespace cg::test {

inline const TableRef REF{TenantId{"tenant-a"}, VenueId{"0192f0c4-7a1e-7c3b-9d2a-0000000000a1"},
                          TableId{"0192f0c4-7a1e-7c3b-9d2a-0000000000b1"}};

inline std::string uuid(int n) {
    std::string tail = std::to_string(n);
    return "0192f0c4-7a1e-7c3b-9d2a-" + std::string(12 - tail.size(), '0') + tail;
}

inline Event event(int match, int seq, Payload payload) {
    return Event{EventId{uuid(match * 1000 + seq)}, REF, MatchId{uuid(match)}, seq, at(1000 * seq), Source::Button,
                 std::move(payload)};
}

inline Event started(int match, int seq = 1) {
    return event(match, seq,
                 MatchStarted{Game{GameTypeId{uuid(7)}, GameMode::Team, 5, Player{"squad-r", "Rossi"},
                                   Player{std::nullopt, "Blu"}, std::nullopt}});
}

inline Event goal(int match, int seq, Side side = Side::Red) {
    return event(match, seq, GoalScored{side});
}

inline Event ended(int match, int seq) {
    return event(match, seq, MatchEnded{EndReason::TimeExpired, Score{1, 0}, Side::Red});
}

class TempDirectory {
public:
    TempDirectory() {
        std::string pattern = (std::filesystem::temp_directory_path() / "cg-hub-XXXXXX").string();
        if (::mkdtemp(pattern.data()) == nullptr) {
            throw std::runtime_error("no temporary directory");
        }
        path_ = pattern;
    }
    ~TempDirectory() { std::filesystem::remove_all(path_); }

    std::string database() const { return (path_ / "outbox.db").string(); }

private:
    std::filesystem::path path_;
};

}
