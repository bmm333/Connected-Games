#pragma once

#include <cstdint>
#include <map>
#include <optional>
#include <string>
#include <vector>

#include "cg/core/event.hpp"
#include "cg/core/seat.hpp"

namespace cg {

class Clock {
public:
    virtual ~Clock() = default;
    virtual Instant now() = 0;
};

class IdGenerator {
public:
    virtual ~IdGenerator() = default;
    virtual std::string next() = 0;
};

class Random {
public:
    virtual ~Random() = default;
    virtual std::uint64_t next() = 0;
};

class Outbox {
public:
    virtual ~Outbox() = default;
    //events and their command are stored together or not at all,
    //so a command delivered twice is recognised even after a power cut
    virtual void append(const std::vector<Event>& events,const CommandId& cause) = 0;
    virtual bool handled(const CommandId& command)=0;
    virtual std::vector<std::vector<Event>> openMatches()=0;
};

class SeatStore {
public:
    virtual ~SeatStore() = default;
    virtual void keep(const TableId& table, const Seats& seats, const CommandId& cause) = 0;
    virtual std::map<TableId, Seats> seated() = 0;
};

struct SeatAnswer {
    CommandId command;
    TableId table;
    std::optional<Refusal> refusal;
};

class SeatReplies {
public:
    virtual ~SeatReplies() = default;
    virtual void answer(const SeatAnswer& answer) = 0;
};

//an event ready to leave, exactly as it was stored
struct Message{
    EventId id;
    std::string topic;
    std::string payload;
};
struct Rejection{
    EventId id;
    std::string reason;
};
//cloud answer in one EAck message
struct Answer{
    std::vector<EventId> accepted;
    std::vector<Rejection> rejected;
};
//Sednign side of outbox, apart from outbox.
class DeliveryQueue{
public:
    virtual ~DeliveryQueue()=default;
    virtual std::vector<Message> pending(int limit)=0;
    virtual int unanswered()=0;
    virtual void settle(const std::vector<EventId>& accepted,const std::vector<Rejection>& rejected)=0;
    virtual int purge()=0;
};

class Transport{
public:
    virtual ~Transport()=default;
    virtual bool connected() const=0;
    //true when message handed to net. Only answer can say that cloud has it.
    virtual bool publish(const std::string& topic,const std::string& payload)=0;
};
//told only afrer events are safley stored, not before.
class MatchListener{
public:
    virtual ~MatchListener()=default;
    virtual void committed(const std::vector<Event>& events)=0;
};
}
