#include <map>
#include <string>
#include <vector>

#include <SQLiteCpp/Database.h>
#include <SQLiteCpp/Statement.h>
#include <gtest/gtest.h>

#include "cg/hub/event_json.hpp"
#include "cg/hub/sqlite_outbox.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using hub::SqliteOutbox;

struct SqliteOutboxTest : ::testing::Test {
    TempDirectory directory;
    SqliteOutbox outbox{directory.database()};

    std::vector<std::string> pendingIds(int limit = 100) {
        std::vector<std::string> ids;
        for (const auto& message : outbox.pending(limit)) {
            ids.push_back(message.id.value);
        }
        return ids;
    }

    std::string query(const std::string& sql) {
        SQLite::Database db(directory.database(), SQLite::OPEN_READONLY, 5000);
        SQLite::Statement statement(db, sql);
        return statement.executeStep() ? statement.getColumn(0).getString() : "";
    }

    std::string statusOf(const Event& event) {
        return query("SELECT status || ':' || IFNULL(reason, '') FROM outbox WHERE event_id = '" + event.id.value + "'");
    }

    int rows() { return std::stoi(query("SELECT COUNT(*) FROM outbox")); }
};

TEST_F(SqliteOutboxTest, TheFileIsInWalMode) {
    EXPECT_EQ(query("PRAGMA journal_mode"), "wal");
}

TEST(SqliteOutboxFile, RefusesADatabaseThatCannotUseWal) {
    EXPECT_THROW(SqliteOutbox(":memory:"), std::runtime_error);
}

TEST(SqliteOutboxFile, FailsWhenTheFileCannotBeCreated) {
    EXPECT_ANY_THROW(SqliteOutbox("/nonexistent-directory/outbox.db"));
}

TEST_F(SqliteOutboxTest, PendingMessagesComeOldestFirstReadyToBeSent) {
    outbox.append({started(2)}, command());
    outbox.append({started(1)}, command());
    outbox.append({goal(2, 2), ended(2, 3)}, command());

    const auto messages = outbox.pending(100);

    ASSERT_EQ(messages.size(), 4u);
    EXPECT_EQ(pendingIds(), (std::vector<std::string>{uuid(2001), uuid(1001), uuid(2002), uuid(2003)}));
    EXPECT_EQ(messages[2].topic, hub::topicOf(goal(2, 2)));
    EXPECT_EQ(messages[2].payload, hub::toJson(goal(2, 2)));
    EXPECT_EQ(pendingIds(2), (std::vector<std::string>{uuid(2001), uuid(1001)}));
}

TEST_F(SqliteOutboxTest, ABatchEntersWholeOrNotAtAll) {
    outbox.append({started(1)}, command());

    EXPECT_ANY_THROW(outbox.append({goal(1, 2), started(1)}, command()));

    EXPECT_EQ(rows(), 1);
    outbox.append({goal(1, 2)}, command());
    EXPECT_EQ(rows(), 2);
}

TEST_F(SqliteOutboxTest, AnEventIdIsStoredOnce) {
    outbox.append({started(1)}, command());
    Event copy = goal(1, 2);
    copy.id = started(1).id;

    EXPECT_ANY_THROW(outbox.append({copy}, command()));
}

TEST_F(SqliteOutboxTest, TwoEventsCannotTakeTheSameSequenceNumber) {
    outbox.append({started(1), goal(1, 2)}, command());
    Event twin = goal(1, 2);
    twin.id = EventId{uuid(999999)};

    EXPECT_ANY_THROW(outbox.append({twin}, command()));
    EXPECT_EQ(rows(), 2);
}

TEST_F(SqliteOutboxTest, EventsSurviveARestart) {
    outbox.append({started(1), goal(1, 2)}, command());

    SqliteOutbox reopened{directory.database()};

    EXPECT_EQ(reopened.pending(10).size(), 2u);
    ASSERT_EQ(reopened.openMatches().size(), 1u);
}

TEST_F(SqliteOutboxTest, CountsTheEventsThatWaitForAnAnswerOfTheCloud) {
    EXPECT_EQ(outbox.unanswered(), 0);
    outbox.append({started(1), goal(1, 2), goal(1, 3)}, command());
    outbox.append({started(2)}, command());
    ASSERT_EQ(outbox.unanswered(), 4);

    outbox.settle({started(1).id}, {Rejection{goal(1, 2).id, "bad side"}});

    EXPECT_EQ(outbox.unanswered(), 2);
    EXPECT_EQ(rows(), 4);
    EXPECT_EQ(SqliteOutbox{directory.database()}.unanswered(), 2);
}

TEST_F(SqliteOutboxTest, AnAnswerOfTheCloudTakesTheEventsOutOfTheQueue) {
    outbox.append({started(1), goal(1, 2), goal(1, 3)}, command());

    outbox.settle({started(1).id}, {Rejection{goal(1, 2).id, "bad side"}});

    EXPECT_EQ(pendingIds(), (std::vector<std::string>{uuid(1003)}));
    EXPECT_EQ(statusOf(started(1)), "ACCEPTED:");
    EXPECT_EQ(statusOf(goal(1, 2)), "REJECTED:bad side");
    EXPECT_EQ(statusOf(goal(1, 3)), "PENDING:");
}

TEST_F(SqliteOutboxTest, RepeatedLateAndUnknownAnswersChangeNothing) {
    outbox.append({started(1), goal(1, 2)}, command());
    outbox.settle({started(1).id}, {Rejection{goal(1, 2).id, "first"}});

    outbox.settle({started(1).id, goal(1, 2).id, EventId{uuid(5)}},
                  {Rejection{started(1).id, "late"}, Rejection{goal(1, 2).id, "second"}});
    outbox.settle({}, {});

    EXPECT_EQ(statusOf(started(1)), "ACCEPTED:");
    EXPECT_EQ(statusOf(goal(1, 2)), "REJECTED:first");
    EXPECT_EQ(rows(), 2);
}

TEST_F(SqliteOutboxTest, AnAnswerIsAppliedWholeOrNotAtAll) {
    outbox.append({started(1), goal(1, 2), goal(1, 3)}, command());
    {
        SQLite::Database db(directory.database(), SQLite::OPEN_READWRITE, 5000);
        db.exec("CREATE TRIGGER boom BEFORE UPDATE ON outbox WHEN old.event_id = '" + goal(1, 3).id.value +
                "' BEGIN SELECT RAISE(ABORT, 'boom'); END");
    }

    EXPECT_ANY_THROW(outbox.settle({started(1).id}, {Rejection{goal(1, 3).id, "no"}}));

    EXPECT_EQ(pendingIds().size(), 3u);
}

TEST_F(SqliteOutboxTest, OpenMatchesComeBackOneByOneInSequenceOrder) {
    outbox.append({started(2)}, command());
    outbox.append({started(1)}, command());
    outbox.append({goal(2, 3)}, command());
    outbox.append({goal(1, 2)}, command());
    outbox.append({goal(2, 2)}, command());
    outbox.append({started(3), ended(3, 2)}, command());

    const auto matches = outbox.openMatches();

    ASSERT_EQ(matches.size(), 2u);
    ASSERT_EQ(matches[0].size(), 2u);
    ASSERT_EQ(matches[1].size(), 3u);
    EXPECT_EQ(matches[0][0].match.value, uuid(1));
    EXPECT_EQ(matches[1][0].match.value, uuid(2));
    EXPECT_EQ(matches[1][0].seq, 1);
    EXPECT_EQ(matches[1][1].seq, 2);
    EXPECT_EQ(matches[1][2].seq, 3);
}

TEST_F(SqliteOutboxTest, AnsweredEventsStillBelongToTheirOpenMatch) {
    outbox.append({started(1), goal(1, 2), goal(1, 3)}, command());
    outbox.settle({started(1).id, goal(1, 2).id}, {Rejection{goal(1, 3).id, "no"}});

    ASSERT_EQ(outbox.openMatches().size(), 1u);
    EXPECT_EQ(outbox.openMatches()[0].size(), 3u);
}

TEST_F(SqliteOutboxTest, PurgeRemovesOnlyFinishedAndFullyAcceptedMatches) {
    outbox.append({started(1), ended(1, 2)}, command());
    outbox.append({started(2), ended(2, 2)}, command());
    outbox.append({started(3), ended(3, 2)}, command());
    outbox.append({started(4), goal(4, 2)}, command());
    outbox.settle({started(1).id, ended(1, 2).id, started(2).id, started(3).id, started(4).id, goal(4, 2).id},
                  {Rejection{ended(3, 2).id, "no"}});

    EXPECT_EQ(outbox.purge(), 2);

    EXPECT_EQ(rows(), 6);
    EXPECT_EQ(query("SELECT COUNT(*) FROM outbox WHERE match_id = '" + uuid(1) + "'"), "0");
    EXPECT_EQ(pendingIds(), (std::vector<std::string>{uuid(2002)}));
    EXPECT_EQ(outbox.openMatches().size(), 1u);
    EXPECT_EQ(outbox.purge(), 0);
}

TEST_F(SqliteOutboxTest, TheSendingOrderHoldsAfterAPurge) {
    outbox.append({started(1)}, command());
    outbox.append({started(2), ended(2, 2)}, command());
    outbox.settle({started(2).id, ended(2, 2).id}, {});
    outbox.purge();

    outbox.append({started(3)}, command());

    EXPECT_EQ(pendingIds(), (std::vector<std::string>{uuid(1001), uuid(3001)}));
}

TEST_F(SqliteOutboxTest, RemembersTheCommandsItStored) {
    EXPECT_FALSE(outbox.handled(CommandId{"c1"}));

    outbox.append({started(1)}, CommandId{"c1"});

    EXPECT_TRUE(outbox.handled(CommandId{"c1"}));
    EXPECT_FALSE(outbox.handled(CommandId{"c2"}));
    EXPECT_TRUE(SqliteOutbox{directory.database()}.handled(CommandId{"c1"}));
}

TEST_F(SqliteOutboxTest, ARepeatedCommandStoresNothing) {
    outbox.append({started(1)}, CommandId{"c1"});

    EXPECT_ANY_THROW(outbox.append({goal(1, 2)}, CommandId{"c1"}));

    EXPECT_EQ(rows(), 1);
}

TEST_F(SqliteOutboxTest, AFailedBatchDoesNotRememberItsCommand) {
    outbox.append({started(1)}, command());

    EXPECT_ANY_THROW(outbox.append({started(1)}, CommandId{"c2"}));

    EXPECT_FALSE(outbox.handled(CommandId{"c2"}));
}

TEST_F(SqliteOutboxTest, ACommandThatChangedNothingIsRememberedToo) {
    outbox.append({}, CommandId{"c1"});

    EXPECT_TRUE(outbox.handled(CommandId{"c1"}));
    EXPECT_EQ(rows(), 0);
}

TEST_F(SqliteOutboxTest, PurgeKeepsOnlyTheLastThousandCommands) {
    {
        SQLite::Database db(directory.database(), SQLite::OPEN_READWRITE, 5000);
        db.exec("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 1000) "
                "INSERT INTO inbox (command_id) SELECT 'old-' || i FROM n");
    }
    outbox.purge();
    EXPECT_TRUE(outbox.handled(CommandId{"old-1"}));

    outbox.append({}, CommandId{"new"});
    outbox.purge();

    EXPECT_FALSE(outbox.handled(CommandId{"old-1"}));
    EXPECT_TRUE(outbox.handled(CommandId{"old-2"}));
    EXPECT_TRUE(outbox.handled(CommandId{"new"}));
    EXPECT_EQ(query("SELECT COUNT(*) FROM inbox"), "1000");
}

const Seat ANNA{"player-1", "Anna"};
const Seat NICCOLO{"player-2", "Niccol\u00f2"};
const TableId OTHER{uuid(77)};

TEST_F(SqliteOutboxTest, KeepsTheSeatsWithTheirCommand) {
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}, {Side::Blue, NICCOLO}}, CommandId{"join"});

    EXPECT_EQ(outbox.seated(),
              (std::map<TableId, Seats>{{REF.table, Seats{{Side::Red, ANNA}, {Side::Blue, NICCOLO}}}}));
    EXPECT_TRUE(outbox.handled(CommandId{"join"}));
    EXPECT_EQ(query("SELECT side FROM seats WHERE participant_id = 'player-2'"), "BLUE");
}

TEST_F(SqliteOutboxTest, NewSeatsReplaceTheOldOnesOfTheirTableOnly) {
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}}, command());
    outbox.keep(OTHER, Seats{{Side::Red, ANNA}}, command());

    outbox.keep(REF.table, Seats{{Side::Blue, NICCOLO}}, command());
    outbox.keep(OTHER, Seats{}, command());

    EXPECT_EQ(outbox.seated(), (std::map<TableId, Seats>{{REF.table, Seats{{Side::Blue, NICCOLO}}}}));
}

TEST_F(SqliteOutboxTest, ARepeatedSeatCommandChangesNothing) {
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}}, CommandId{"join"});

    EXPECT_ANY_THROW(outbox.keep(REF.table, Seats{}, CommandId{"join"}));

    EXPECT_EQ(outbox.seated().at(REF.table), (Seats{{Side::Red, ANNA}}));
}

TEST_F(SqliteOutboxTest, TheSeatsSurviveARestart) {
    outbox.keep(REF.table, Seats{{Side::Blue, NICCOLO}}, command());

    SqliteOutbox reopened{directory.database()};

    EXPECT_EQ(reopened.seated().at(REF.table), (Seats{{Side::Blue, NICCOLO}}));
}

TEST_F(SqliteOutboxTest, AStartTakesTheSeatsOfItsTableWithItsEvent) {
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}}, command());
    outbox.keep(OTHER, Seats{{Side::Blue, NICCOLO}}, command());

    outbox.append({started(1)}, command());

    EXPECT_EQ(outbox.seated(), (std::map<TableId, Seats>{{OTHER, Seats{{Side::Blue, NICCOLO}}}}));
}

TEST_F(SqliteOutboxTest, AStartThatIsNotStoredLeavesTheSeats) {
    outbox.append({started(1)}, command());
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}}, command());

    EXPECT_ANY_THROW(outbox.append({started(2), started(1)}, command()));

    EXPECT_EQ(outbox.seated().at(REF.table), (Seats{{Side::Red, ANNA}}));
}

TEST_F(SqliteOutboxTest, GoalsAndEndsLeaveTheSeats) {
    outbox.append({started(1)}, command());
    outbox.keep(REF.table, Seats{{Side::Red, ANNA}}, command());

    outbox.append({goal(1, 2)}, command());
    outbox.append({ended(1, 3)}, command());

    EXPECT_EQ(outbox.seated().at(REF.table), (Seats{{Side::Red, ANNA}}));
}

TEST_F(SqliteOutboxTest, AnUnknownSideOnDiskIsNotTakenForASeat) {
    {
        SQLite::Database db(directory.database(), SQLite::OPEN_READWRITE, 5000);
        EXPECT_ANY_THROW(db.exec("INSERT INTO seats VALUES ('t', 'GREEN', 'p', 'n')"));
    }
    EXPECT_TRUE(outbox.seated().empty());
}

}
}
