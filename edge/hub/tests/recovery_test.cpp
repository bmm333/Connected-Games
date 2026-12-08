#include <sys/wait.h>
#include <unistd.h>

#include <variant>

#include <gtest/gtest.h>

#include "cg/core/match_service.hpp"
#include "cg/core/system.hpp"
#include "cg/hub/event_json.hpp"
#include "cg/hub/sqlite_outbox.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using hub::SqliteOutbox;

struct Hub {
    SystemClock clock;
    UuidV7Generator ids{clock};
    SqliteOutbox outbox;
    FakeListener listener;
    MatchService matches{outbox, clock, ids, listener};

    explicit Hub(const std::string& database) : outbox(database) {}
};

Game table(int pointsToWin = 5) {
    return Game{GameTypeId{uuid(7)}, GameMode::Team, pointsToWin, Player{"squad-r", "Rossi"},
                Player{std::nullopt, "Blu"}, TournamentMatchId{uuid(9)}};
}

TEST(Recovery, AMatchGoesOnAfterARestart) {
    TempDirectory directory;
    MatchId id;
    {
        Hub before(directory.database());
        id = before.matches.start(REF, table(), Source::Button, command());
        before.matches.goal(REF.table, Side::Red, Source::Button, command());
        before.matches.goal(REF.table, Side::Blue, Source::Button, command());
        before.matches.goal(REF.table, Side::Red, Source::Button, command());
    }

    Hub after(directory.database());

    const Match* match = after.matches.current(REF.table);
    ASSERT_NE(match, nullptr);
    EXPECT_EQ(match->id(), id);
    EXPECT_EQ(match->score(), (Score{2, 1}));
    EXPECT_EQ(match->game().pointsToWin, 5);
    EXPECT_EQ(match->game().red.displayName, "Rossi");
    EXPECT_EQ(match->game().tournamentMatch->value, uuid(9));
    after.matches.goal(REF.table, Side::Red, Source::Button, command());
    const Event last = hub::fromJson(after.outbox.pending(100).back().payload);
    EXPECT_EQ(last.seq, 5);
    EXPECT_EQ(last.match, id);
    EXPECT_EQ(last.table.tenant, REF.tenant);
    EXPECT_EQ(after.outbox.pending(100).size(), 5u);
}

TEST(Recovery, AFinishedMatchDoesNotComeBack) {
    TempDirectory directory;
    {
        Hub before(directory.database());
        before.matches.start(REF, table(1), Source::Button, command());
        before.matches.goal(REF.table, Side::Red, Source::Button, command());
    }

    Hub after(directory.database());

    EXPECT_EQ(after.matches.current(REF.table), nullptr);
    EXPECT_EQ(after.outbox.pending(100).size(), 3u);
}

TEST(Recovery, WorksAlsoWhenTheCloudAlreadyAcceptedEverything) {
    TempDirectory directory;
    {
        Hub before(directory.database());
        before.matches.start(REF, table(), Source::Button, command());
        before.matches.goal(REF.table, Side::Blue, Source::Button, command());
        std::vector<EventId> accepted;
        for (const auto& message : before.outbox.pending(100)) {
            accepted.push_back(message.id);
        }
        before.outbox.settle(accepted, {});
        EXPECT_EQ(before.outbox.purge(), 0);
    }

    Hub after(directory.database());

    ASSERT_NE(after.matches.current(REF.table), nullptr);
    EXPECT_EQ(after.matches.current(REF.table)->score(), (Score{0, 1}));
}

TEST(Recovery, EveryTableGetsItsOwnMatchBack) {
    TempDirectory directory;
    TableRef second = REF;
    second.table = TableId{uuid(8)};
    {
        Hub before(directory.database());
        before.matches.start(REF, table(), Source::Button, command());
        before.matches.start(second, table(), Source::Button, command());
        before.matches.goal(second.table, Side::Red, Source::Button, command());
    }

    Hub after(directory.database());

    EXPECT_EQ(after.matches.current(REF.table)->score(), (Score{0, 0}));
    EXPECT_EQ(after.matches.current(second.table)->score(), (Score{1, 0}));
}

TEST(Recovery, NothingIsLostWhenTheProcessDiesWithoutClosing) {
    TempDirectory directory;
    const pid_t child = ::fork();
    ASSERT_GE(child, 0);
    if (child == 0) {
        auto* dying = new Hub(directory.database());
        dying->matches.start(REF, table(), Source::Button, command());
        dying->matches.goal(REF.table, Side::Red, Source::Button, command());
        ::_exit(0);
    }
    int status = 1;
    ASSERT_EQ(::waitpid(child, &status, 0), child);
    ASSERT_TRUE(WIFEXITED(status));
    ASSERT_EQ(WEXITSTATUS(status), 0);

    Hub after(directory.database());

    ASSERT_NE(after.matches.current(REF.table), nullptr);
    EXPECT_EQ(after.matches.current(REF.table)->score(), (Score{1, 0}));
}

}
}
