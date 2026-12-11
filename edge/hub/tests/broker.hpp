#pragma once

#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

#include <cstdlib>
#include <stdexcept>
#include <string>

namespace cg::test {

inline int freePort() {
    const int handle = ::socket(AF_INET, SOCK_STREAM, 0);
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    socklen_t size = sizeof address;
    if (handle < 0 || ::bind(handle, reinterpret_cast<sockaddr*>(&address), size) != 0 ||
        ::getsockname(handle, reinterpret_cast<sockaddr*>(&address), &size) != 0) {
        throw std::runtime_error("no free port");
    }
    ::close(handle);
    return ntohs(address.sin_port);
}

inline void docker(const std::string& arguments) {
    if (std::system(("docker " + arguments + " > /dev/null 2>&1").c_str()) != 0) {
        throw std::runtime_error("docker " + arguments + " failed");
    }
}

class Broker {
public:
    int port = freePort();
    std::string options;
    std::string config = "/mosquitto-no-auth.conf";

    ~Broker() {
        if (created_) {
            docker("rm -f " + name_);
        }
    }

    void start() {
        if (created_) {
            docker("start " + name_);
            return;
        }
        docker("run -d --name " + name_ + " -p 127.0.0.1:" + std::to_string(port) + ":1883 " + options +
               " eclipse-mosquitto:2.0.22 mosquitto -c " + config);
        created_ = true;
    }

    void stop() { docker("stop -t 0 " + name_); }

    void recreate() {
        docker("rm -f " + name_);
        created_ = false;
        start();
    }

private:
    std::string name_ = "cg-edge-test-" + std::to_string(::getpid()) + "-" + std::to_string(port);
    bool created_ = false;
};

struct Received {
    std::string topic;
    std::string payload;
    int qos;
};

}
