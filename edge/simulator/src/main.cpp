#include <poll.h>
#include <termios.h>
#include <unistd.h>

#include <atomic>
#include <chrono>
#include <csignal>
#include <cstdlib>
#include <iostream>
#include <thread>

#include "cg/core/system.hpp"
#include "cg/hub/event_json.hpp"
#include "cg/sim/simulator.hpp"

namespace {

std::atomic<bool> stopRequested = false;

void requestStop(int) {
    stopRequested = true;
}

class RawTerminal {
public:
    RawTerminal() {
        if (tcgetattr(STDIN_FILENO, &saved_) != 0) {
            return;
        }
        termios raw = saved_;
        raw.c_lflag &= ~(ICANON | ECHO);
        changed_ = tcsetattr(STDIN_FILENO, TCSANOW, &raw) == 0;
    }
    ~RawTerminal() {
        if (changed_) {
            tcsetattr(STDIN_FILENO, TCSANOW, &saved_);
        }
    }
    RawTerminal(const RawTerminal&) = delete;
    RawTerminal& operator=(const RawTerminal&) = delete;

private:
    termios saved_{};
    bool changed_ = false;
};

void show(cg::hub::MqttTransport& broker, std::string& shown) {
    for (const cg::hub::Incoming& message : broker.take()) {
        const std::string line = cg::sim::scoreLine(message.payload);
        if (line != shown) {
            std::cout << line << std::endl;
            shown = line;
        }
    }
}

}

int main() {
    try {
        const cg::sim::Settings settings = cg::sim::settingsFrom([](const std::string& name) {
            const char* value = std::getenv(name.c_str());
            return std::string(value == nullptr ? "" : value);
        });
        std::signal(SIGINT, requestStop);
        std::signal(SIGTERM, requestStop);

        cg::SystemClock clock;
        cg::UuidV7Generator ids(clock);
        cg::sim::Keyboard keyboard(settings.table, settings.game, ids);
        cg::hub::Bell bell;
        cg::hub::MqttTransport broker(settings.broker, bell);
        const std::string topic = cg::hub::commandTopicOf(settings.venue, settings.table);

        std::cout << "Connecting to " << settings.broker.host << ':' << settings.broker.port << std::endl;
        while (!broker.connected() && !stopRequested) {
            bell.wait(std::chrono::milliseconds(200));
        }
        std::cout << "s start   r red goal   b blue goal   t time up   c cancel   d send again   q quit"
                  << std::endl;

        const RawTerminal terminal;
        std::string shown;
        while (!stopRequested) {
            pollfd input{STDIN_FILENO, POLLIN, 0};
            if (poll(&input, 1, 100) > 0) {
                char key = 0;
                if (read(STDIN_FILENO, &key, 1) != 1 || key == 'q') {
                    break;
                }
                if (const auto command = keyboard.press(key)) {
                    std::cout << "> " << key << std::endl;
                    if (!broker.publish(topic, cg::hub::toJson(*command))) {
                        std::cout << "Broker unreachable, the command goes when it is back" << std::endl;
                    }
                }
            }
            show(broker, shown);
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(500));
        show(broker, shown);
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return EXIT_FAILURE;
    }
    return EXIT_SUCCESS;
}
