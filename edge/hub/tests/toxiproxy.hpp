#pragma once

#include <arpa/inet.h>
#include <netinet/in.h>
#include <sys/socket.h>
#include <unistd.h>

#include <chrono>
#include <cstdlib>
#include <stdexcept>
#include <string>
#include <thread>

#include <nlohmann/json.hpp>
#include "broker.hpp"

//toxiproxy (of shopify) in a docker container, an opensource tcp proxy between hub and the cloud broker, that a test can break
// on purpose. Stopping the broker only tests the "easy" failures, a link that is clearly gone.
// Proxy also gives the bad ones, a link that stays open and carries nothing a reset m a msg cut in half.
namespace cg::test {
//toxiproxy names two directions from point of view of the client: upstream from hub to broker, downstream is the ack comign back
enum class Way{ Both, ToBroker, ToHub};

class Toxiproxy{
public:
    //where hub connects instead of broker
    int port = freePort();
    explicit Toxiproxy(int brokerPort){
        //freeport() closes socket before returning , two calls in a row -> same number
        while(api_==port)
        {
            api_=freePort();
        }
        //host net, proxy reaches broker on 127.0.0.1 where broker container publishes its port
        // and test reaches proxy there too
        docker("run -d --name " + name_ + " --network host ghcr.io/shopify/toxiproxy:2.12.0 -host=127.0.0.1 -port=" +
               std::to_string(api_));
        try {
            waitForApi();
            call("POST", "/proxies",
                 {{"name", PROXY},
                  {"listen", "127.0.0.1:" + std::to_string(port)},
                  {"upstream", "127.0.0.1:" + std::to_string(brokerPort)},
                  {"enabled", true}});
        } catch (...) {
            removeContainer();
            throw;
        }
    }
    // destructor of a test must not throw: no docker() here, which does.
    ~Toxiproxy() { removeContainer(); }
    Toxiproxy(const Toxiproxy&) = delete;
    Toxiproxy& operator = (const Toxiproxy&)=delete;
    //link is gone open conn are clsoed and new ones are refused.
    void cut() {call("POST",std::string("/proxies/")+PROXY,{{"enabled",false}});}
    void restore() { call("POST", std::string("/proxies/") + PROXY, {{"enabled", true}}); }
    void add(const std::string& name, const std::string& type, const nlohmann::json& attributes, Way way = Way::Both) {
        if (way != Way::ToHub) {
            call("POST", toxics(), {{"name", name + "-up"}, {"type", type}, {"stream", "upstream"}, {"toxicity", 1.0}, {"attributes", attributes}});
        }
        if (way != Way::ToBroker) {
            call("POST", toxics(), {{"name", name + "-down"}, {"type", type}, {"stream", "downstream"}, {"toxicity", 1.0}, {"attributes", attributes}});
        }
    }
    void remove(const std::string& name) {
        for (const char* suffix : {"-up", "-down"}) {
            request("DELETE", toxics() + "/" + name + suffix, nullptr);
        }
    }
private:
    static constexpr const char* PROXY = "cloud";

    void removeContainer() const {
        // The result is read and dropped: -Werror refuses a system() whose result is ignored (in the Release builds).
        const int removed = std::system(("docker rm -f " + name_ + " > /dev/null 2>&1").c_str());
        static_cast<void>(removed);
    }

    std::string toxics() const { return std::string("/proxies/") + PROXY + "/toxics"; }
    int request(const std::string& method, const std::string& path, const nlohmann::json& body) const {
        const int handle = ::socket(AF_INET, SOCK_STREAM, 0);
        sockaddr_in address{};
        address.sin_family = AF_INET;
        address.sin_port = htons(static_cast<uint16_t>(api_));
        ::inet_pton(AF_INET, "127.0.0.1", &address.sin_addr);
        if (::connect(handle, reinterpret_cast<sockaddr*>(&address), sizeof address) != 0) {
            ::close(handle);
            return -1;
        }
        const std::string payload = body.is_null() ? "" : body.dump();
        const std::string text = method + " " + path +
                                 " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nContent-Type: application/json\r\n"
                                 "Content-Length: " + std::to_string(payload.size()) + "\r\n\r\n" + payload;
        for (std::size_t sent = 0; sent < text.size();) {
            const ssize_t written = ::send(handle, text.data() + sent, text.size() - sent, MSG_NOSIGNAL);
            if (written <= 0) {
                ::close(handle);
                return -1;
            }
            sent += static_cast<std::size_t>(written);
        }
        std::string answer;
        char chunk[1024];
        for (ssize_t read = ::recv(handle, chunk, sizeof chunk, 0); read > 0;
             read = ::recv(handle, chunk, sizeof chunk, 0)) {
            answer.append(chunk, static_cast<std::size_t>(read));
        }
        ::close(handle);
        return answer.size() < 12 ? -1 : std::stoi(answer.substr(9,3));
    }
    void call(const std::string& method, const std::string& path, const nlohmann::json& body) const {
        const int status = request(method, path, body);
        if (status < 200 || status >= 300) {
            throw std::runtime_error("toxiproxy " + method + " " + path + " answered " + std::to_string(status));
        }
    }

    void waitForApi() const {
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(30);
        while (request("GET", "/version", nullptr) != 200) {
            if (std::chrono::steady_clock::now() > deadline) {
                throw std::runtime_error("toxiproxy does not answer");
            }
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
        }
    }

    int api_ = freePort();
    std::string name_ = "cg-edge-toxiproxy-" + std::to_string(::getpid()) + "-" + std::to_string(port);
};
}
