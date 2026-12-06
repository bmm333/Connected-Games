#pragma once

#include <string>
#include <vector>

#include <SQLiteCpp/Database.h>

#include "cg/core/ports.hpp"

namespace cg::hub {

struct Message {
    EventId id;
    std::string topic;
    std::string payload;
};

struct Rejection {
    EventId id;
    std::string reason;
};

// Offline first: an event is on disk before anyone tries to send it, and stays until the cloud answers.
// One connection, used by one thread.
class SqliteOutbox : public Outbox {
public:
    explicit SqliteOutbox(const std::string& path);

    void append(const std::vector<Event>& events) override;
    std::vector<std::vector<Event>> openMatches() override;

    //to be answered by the cloud, oldest first.
    std::vector<Message> pending(int limit);
    void settle(const std::vector<EventId>& accepted, const std::vector<Rejection>& rejected);
    int purge();

private:
    SQLite::Database db_;
};

}
