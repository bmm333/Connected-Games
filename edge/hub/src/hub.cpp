#include "cg/hub/hub.hpp"

#include <array>
#include <iostream>

#include "cg/hub/event_json.hpp"

namespace cg::hub {

namespace {

constexpr std::array OUTCOMES{"applied", "duplicate", "bounce", "refused"};

}

Hub::Hub(const HubSettings& settings)
    : outbox_(settings.database),
      ids_(clock_),
      local_(settings.local, bell_),
      screen_(local_),
      board_(screen_),
      matches_(outbox_, clock_, ids_, board_),
      controller_(matches_, outbox_, settings.tenant, settings.venue),
      cloud_(settings.cloud, bell_),
      uplink_(outbox_, cloud_) {}

void Hub::step(std::chrono::milliseconds patience) {
    bell_.wait(patience);
    readCommands();
    applyCommands();
    if (const int connections = local_.connections(); connections != refreshed_) {
        screen_.refresh();
        refreshed_ = connections;
    }
    talkToCloud();
}

void Hub::readCommands() {
    for (const Incoming& message : local_.take()) {
        if (message.retained) {
            continue;
        }
        try {
            waiting_.push_back({commandFromJson(message.topic, message.payload), message.at});
        } catch (const std::exception& error) {
            std::clog << "Unreadable command on " << message.topic << ": " << error.what() << '\n';
        }
    }
}

void Hub::applyCommands() {
    while (!waiting_.empty()) {
        const Waiting& next = waiting_.front();
        try {
            const Outcome outcome = controller_.handle(next.command, next.arrived);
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
    for (const Incoming& message : cloud_.take()) {
        try {
            uplink_.answered(answerFromJson(message.payload));
        } catch (const std::exception& error) {
            std::clog << "Answer not applied: " << error.what() << '\n';
        }
    }
    try {
        uplink_.tick(std::chrono::steady_clock::now());
    } catch (const std::exception& error) {
        std::clog << "Nothing sent: " << error.what() << '\n';
    }
}

}
