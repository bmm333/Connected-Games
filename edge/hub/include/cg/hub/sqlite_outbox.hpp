#pragma once

#include <map>
#include <string>
#include <vector>

#include <SQLiteCpp/Database.h>

#include "cg/core/ports.hpp"

namespace cg::hub {

// Offline first: an event is on disk before anyone tries to send it, and stays until the cloud answers.
// One connection, used by one thread.
class SqliteOutbox : public Outbox, public DeliveryQueue, public SeatStore {
public:
    explicit SqliteOutbox(const std::string& path);

    void append(const std::vector<Event>& events,const CommandId& cause) override;
    bool handled(const CommandId& command) override;
    std::vector<std::vector<Event>> openMatches() override;

    void keep(const TableId& table, const Seats& seats, const CommandId& cause) override;
    std::map<TableId, Seats> seated() override;

    //to be answered by the cloud, oldest first.
    std::vector<Message> pending(int limit) override;
    int unanswered() override;
    void settle(const std::vector<EventId>& accepted, const std::vector<Rejection>& rejected) override;
    int purge() override;

private:
    void remember(const CommandId& cause);
    void emptySeats(const TableId& table);

    SQLite::Database db_;
};

}
