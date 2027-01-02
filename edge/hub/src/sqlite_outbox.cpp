#include "cg/hub/sqlite_outbox.hpp"

#include <stdexcept>
#include <variant>
#include <SQLiteCpp/Statement.h>
#include <SQLiteCpp/Transaction.h>
#include "cg/hub/event_json.hpp"

namespace cg::hub{

namespace {

//pos is the sending order. No autoinc, it adds write to every insert and max+1 is enough
// payload is stored as it will be sent, so a retry is the same message.
// Unique(match_id,seq): db itself refuses two events in the same place of a match.
// Index is partial only the few rows still to send are indexed
constexpr auto SCHEMA = R"sql(
    CREATE TABLE IF NOT EXISTS outbox(
        position INTEGER PRIMARY KEY,
        event_id TEXT NOT NULL UNIQUE,
        match_id TEXT NOT NULL,
        seq INTEGER NOT NULL,
        type TEXT NOT NULL,
        topic TEXT NOT NULL,
        payload TEXT NOT NULL,
        status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
        reason TEXT,
        UNIQUE (match_id, seq)
    );
    CREATE INDEX IF NOT EXISTS outbox_pending ON outbox (position) WHERE status = 'PENDING';
    CREATE TABLE IF NOT EXISTS inbox(
        position INTEGER PRIMARY KEY,
        command_id TEXT NOT NULL UNIQUE
    );
    CREATE TABLE IF NOT EXISTS seats(
        table_id TEXT NOT NULL,
        side TEXT NOT NULL CHECK (side IN ('RED', 'BLUE')),
        participant_id TEXT NOT NULL,
        display_name TEXT NOT NULL,
        PRIMARY KEY (table_id, side)
    );
    )sql";
constexpr int BUSY_TIMEOUT_MS=5000;
//a copy of a command arrives within seconds, the last thousand are far more than enough
constexpr int INBOX_SIZE=1000;

}

SqliteOutbox::SqliteOutbox(const std::string& path) : db_(path,SQLite::OPEN_READWRITE | SQLite::OPEN_CREATE, BUSY_TIMEOUT_MS){
    // WAL one disk sync per commit. 
    // using sd card so we are kinder and faster :D
    if(db_.execAndGet("PRAGMA journal_mode=WAL").getString()!="wal"){
        throw std::runtime_error("The outbox needs a database file that supports WAL");
    }
    //Full, sync that happens every commmit. With `normal` there is non and a power cut will lose last goals, whereas a sync per goal
    //costs almost nothing at the peace of table
    db_.exec("PRAGMA synchronous=FULL");
    db_.exec(SCHEMA);
}

void SqliteOutbox::append(const std::vector<Event>& events,const CommandId& cause){
    //if commit not reached, desctructor rolls evth back
    SQLite::Transaction transaction(db_);
    //same transaction as the events. UNIQUE makes a repeated command roll all of them back
    remember(cause);
    SQLite::Statement insert(
        db_, "INSERT INTO outbox (event_id, match_id, seq, type, topic, payload) VALUES (?, ?, ?, ?, ?, ?)");
    for (const Event& event : events) {
        insert.bind(1, event.id.value);
        insert.bind(2, event.match.value);
        insert.bind(3, event.seq);
        insert.bind(4, typeOf(event));
        insert.bind(5, topicOf(event));
        insert.bind(6, toJson(event));
        insert.exec();
        insert.reset();
        if (std::holds_alternative<MatchStarted>(event.payload)) {
            emptySeats(event.table.table);
        }
    }
    transaction.commit();
}

void SqliteOutbox::keep(const TableId& table, const Seats& seats, const CommandId& cause) {
    SQLite::Transaction transaction(db_);
    remember(cause);
    emptySeats(table);
    SQLite::Statement insert(db_,
                             "INSERT INTO seats (table_id, side, participant_id, display_name) VALUES (?, ?, ?, ?)");
    for (const auto& [side, seat] : seats) {
        insert.bind(1, table.value);
        insert.bind(2, sideName(side));
        insert.bind(3, seat.participantId);
        insert.bind(4, seat.displayName);
        insert.exec();
        insert.reset();
    }
    transaction.commit();
}

std::map<TableId, Seats> SqliteOutbox::seated() {
    SQLite::Statement select(db_, "SELECT table_id, side, participant_id, display_name FROM seats");
    std::map<TableId, Seats> seated;
    while (select.executeStep()) {
        seated[TableId{select.getColumn(0).getString()}].insert_or_assign(
            sideNamed(select.getColumn(1).getString()),
            Seat{select.getColumn(2).getString(), select.getColumn(3).getString()});
    }
    return seated;
}

void SqliteOutbox::remember(const CommandId& cause) {
    SQLite::Statement insert(db_, "INSERT INTO inbox (command_id) VALUES (?)");
    insert.bind(1, cause.value);
    insert.exec();
}

void SqliteOutbox::emptySeats(const TableId& table) {
    SQLite::Statement erase(db_, "DELETE FROM seats WHERE table_id = ?");
    erase.bind(1, table.value);
    erase.exec();
}

bool SqliteOutbox::handled(const CommandId& command) {
    SQLite::Statement select(db_, "SELECT 1 FROM inbox WHERE command_id = ?");
    select.bind(1, command.value);
    return select.executeStep();
}

std::vector<Message> SqliteOutbox::pending(int limit) {
    SQLite::Statement select(
        db_, "SELECT event_id, topic, payload FROM outbox WHERE status = 'PENDING' ORDER BY position LIMIT ?");
    select.bind(1, limit);
    std::vector<Message> messages;
    while (select.executeStep()) {
        messages.push_back(Message{EventId{select.getColumn(0).getString()}, select.getColumn(1).getString(),
                                   select.getColumn(2).getString()});
    }
    return messages;
}

int SqliteOutbox::unanswered() {
    return db_.execAndGet("SELECT COUNT(*) FROM outbox WHERE status = 'PENDING'").getInt();
}

std::vector<std::vector<Event>> SqliteOutbox::openMatches(){
    //whatever their status is, an event already accepted is still part of the score
    SQLite::Statement select(db_,
                             "SELECT payload FROM outbox "
                             "WHERE match_id NOT IN (SELECT match_id FROM outbox WHERE type = 'MatchEnded') "
                             "ORDER BY match_id, seq");
    std::vector<std::vector<Event>> matches;
    while(select.executeStep()){
        Event event=fromJson(select.getColumn(0).getString());
        if(matches.empty()||matches.back().front().match!=event.match){
            matches.emplace_back();
        }
        matches.back().push_back(std::move(event));
    }
    return matches;
}

void SqliteOutbox::settle(const std::vector<EventId>& accepted, const std::vector<Rejection>& rejected) {
    SQLite::Transaction transaction(db_);
    // Only a pending event changes, so a repeated or late answer does nothing.
    SQLite::Statement accept(db_, "UPDATE outbox SET status = 'ACCEPTED' WHERE event_id = ? AND status = 'PENDING'");
    for (const EventId& id : accepted) {
        accept.bind(1, id.value);
        accept.exec();
        accept.reset();
    }
    // A rejected event is never sent again, but it stays on disk with the reason, to find the bug.
    SQLite::Statement refuse(
        db_, "UPDATE outbox SET status = 'REJECTED', reason = ? WHERE event_id = ? AND status = 'PENDING'");
    for (const Rejection& rejection : rejected) {
        refuse.bind(1, rejection.reason);
        refuse.bind(2, rejection.id.value);
        refuse.exec();
        refuse.reset();
    }
    transaction.commit();
}

int SqliteOutbox::purge() {
    //the inbox must not grow forever on an sd card: keep only the newest commands
    SQLite::Statement trim(db_, "DELETE FROM inbox WHERE position <= (SELECT MAX(position) FROM inbox) - ?");
    trim.bind(1, INBOX_SIZE);
    trim.exec();
    return db_.exec(
        "DELETE FROM outbox WHERE match_id IN ("
        "SELECT match_id FROM outbox GROUP BY match_id "
        "HAVING SUM(type = 'MatchEnded') > 0 AND SUM(status <> 'ACCEPTED') = 0)");
}



}
