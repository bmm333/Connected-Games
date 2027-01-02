#include "cg/hub/hub.hpp"

#include <array>
#include <iostream>

#include "cg/hub/event_json.hpp"

namespace cg::hub {

namespace {

constexpr std::array OUTCOMES{"applied", "duplicate", "bounce", "refused"};

}

Hub::Hub(const HubSettings& settings)
    : acks_(ackTopicOf(settings.venue)),
      outbox_(settings.database),
      ids_(clock_),
      local_(settings.local, bell_),
      screen_(local_, settings.venue),
      board_(screen_),
      matches_(outbox_, clock_, ids_, board_),
      lobbies_(outbox_, random_, screen_, settings.tables, std::chrono::steady_clock::now()),
      cloud_(settings.cloud, bell_),
      replies_(cloud_, settings.venue),
      controller_(matches_, lobbies_, outbox_, replies_, settings.tenant, settings.venue),
      uplink_(outbox_, cloud_),
      status_(cloud_, settings.venue),
      report_(status_, outbox_, local_, CG_HUB_VERSION, settings.tables) {}

void Hub::step(std::chrono::milliseconds patience) {
    bell_.wait(patience);
    readCommands();
    readCloud();
    lobbies_.tick(std::chrono::steady_clock::now());
    applyCommands();
    if (const int connections = local_.connections(); connections != refreshed_) {
        screen_.refresh();
        refreshed_ = connections;
    }
    talkToCloud();
    reportStatus();
}

void Hub::readCommands() {
    for (const Incoming& message : local_.take()) {
        queue(message, Origin::Venue);
    }
}

void Hub::readCloud() {
    for (const Incoming& message : cloud_.take()) {
        if (message.topic != acks_) {
            queue(message, Origin::Cloud);
            continue;
        }
        try {
            uplink_.answered(answerFromJson(message.payload));
        } catch (const std::exception& error) {
            std::clog << "Answer not applied: " << error.what() << '\n';
        }
    }
}

void Hub::queue(const Incoming& message, Origin origin) {
    if (message.retained) {
        return;
    }
    try {
        waiting_.push_back({commandFromJson(message.topic, message.payload), origin, message.at});
    } catch (const std::exception& error) {
        std::clog << "Unreadable command on " << message.topic << ": " << error.what() << '\n';
    }
}

void Hub::applyCommands() {
    while (!waiting_.empty()) {
        const Waiting& next = waiting_.front();
        try {
            const Outcome outcome = controller_.handle(next.command, next.origin, next.arrived);
            if (outcome != Outcome::Applied) {
                std::clog << "Command " << next.command.id.value << ": "
                          << OUTCOMES.at(static_cast<std::size_t>(outcome)) << '\n';
            }
        } catch (const std::exception& error) {
            std::clog << "Command " << next.command.id.value << " waits: " << error.what() << '\n';
            return;
        }
        waiting_.pop_front();
    }
}

void Hub::talkToCloud() {
    try {
        uplink_.tick(std::chrono::steady_clock::now());
    } catch (const std::exception& error) {
        std::clog << "Nothing sent: " << error.what() << '\n';
    }
}

void Hub::reportStatus() {
    try {
        report_.tick(std::chrono::steady_clock::now());
    } catch (const std::exception& error) {
        std::clog << "No status sent: " << error.what() << '\n';
    }
}

}
