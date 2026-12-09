#pragma once

#include <string>
#include <vector>

#include "cg/core/event.hpp"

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

class Outbox {
public:
    virtual ~Outbox() = default;
    virtual void append(const std::vector<Event>& events) = 0;
    virtual std::vector<std::vector<Event>> openMatches()=0;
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

}
