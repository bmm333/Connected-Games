#include "cg/hub/mqtt_transport.hpp"

#include <algorithm>
#include <csignal>
#include <iostream>
#include <stdexcept>

#include <mosquitto.h>

#include "cg/hub/event_json.hpp"

namespace cg::hub {

namespace {

constexpr int AT_LEAST_ONCE = 1;
constexpr int KEEP_ALIVE_SECONDS = 30;
constexpr int LOOP_WAIT_MS = 1000;
constexpr std::chrono::seconds FIRST_RETRY{1};
constexpr std::chrono::seconds LONGEST_RETRY{60};

void require(int result, const std::string& what) {
    if (result != MOSQ_ERR_SUCCESS) {
        throw std::runtime_error(what + ": " + mosquitto_strerror(result));
    }
}
}
MqttTransport::MqttTransport(const MqttSettings& settings) : answerTopic_("venues/" + settings.venueId + "/hub/ack"),client_(nullptr,mosquitto_destroy){
    //OpenSSL wr to socket with write(). if broker closes it halfway sgpipe kill hub.
    std::signal(SIGPIPE,SIG_IGN);
    mosquitto_lib_init();
    //fixe id and a persistent session, broker keeps answers that arrive while hub is offile.
    const std::string id="hub-"+settings.venueId;
    client_.reset(mosquitto_new(id.c_str(),false,this));
    if(!client_){
        throw std::runtime_error("cannot create the mqtt client");
    }
    mosquitto_connect_callback_set(client_.get(),&MqttTransport::onConnect);
    mosquitto_disconnect_callback_set(client_.get(),&MqttTransport::onDisconnect);
    mosquitto_message_callback_set(client_.get(),&MqttTransport::onMessage);
    if(settings.tls){
        require(mosquitto_tls_set(client_.get(),settings.tls->ca.c_str(),nullptr,settings.tls->certificate.c_str(),settings.tls->key.c_str(),nullptr),"TLS files");
    }
    //hub thread pub while net thread rd. 
    require(mosquitto_threaded_set(client_.get(),true),"threads");
    //our own thread, not mosquitto lop start.
    network_=std::thread(&MqttTransport::network,this,settings.host,settings.port);
    }
MqttTransport::~MqttTransport() {
    {
        const std::lock_guard lock(mutex_);
        stopping_ = true;
    }
    stop_.notify_all();
    mosquitto_disconnect(client_.get());
    network_.join();
    client_.reset();
    mosquitto_lib_cleanup();
}
void MqttTransport::network(const std::string& host, int port) {
    // Name lookup and TCP connect may block for long.
    mosquitto_connect(client_.get(), host.c_str(), port, KEEP_ALIVE_SECONDS);
    auto retry = FIRST_RETRY;
    while (!stopping_) {
        // Sleeps on the socket, and wakes as soon as there is something to read or to write.
        if (mosquitto_loop(client_.get(), LOOP_WAIT_MS, 1) == MOSQ_ERR_SUCCESS) {
            if (connected_) {
                retry = FIRST_RETRY;
            }
            continue;
        }
        std::unique_lock lock(mutex_);
        if (stop_.wait_for(lock, retry, [this] { return stopping_.load(); })) {
            break;
        }
        lock.unlock();
        // long outage dose not hammer netowrk.
        retry = std::min(retry * 2, LONGEST_RETRY);
        mosquitto_reconnect(client_.get());
    }
}
bool MqttTransport::connected() const {
    return connected_;
}

bool MqttTransport::publish(const std::string& topic, const std::string& payload) {
    return mosquitto_publish(client_.get(), nullptr, topic.c_str(), static_cast<int>(payload.size()),
                             payload.data(), AT_LEAST_ONCE, false) == MOSQ_ERR_SUCCESS;
}

std::vector<Answer> MqttTransport::receive(std::chrono::milliseconds patience) {
    std::vector<std::string> documents;
    {
        std::unique_lock lock(mutex_);
        news_.wait_for(lock, patience, [this] { return woken_; });
        woken_ = false;
        documents.swap(documents_);
    }
    std::vector<Answer> answers;
    for (const std::string& document : documents) {
        try {
            answers.push_back(answerFromJson(document));
        } catch (const std::exception& error) {
            // The events stay pending and are sent again, so nothing is lost.
            std::clog << "Unreadable answer: " << error.what() << '\n';
        }
    }
    return answers;
}
void MqttTransport::onConnect(mosquitto* client, void* self, int result) {
    if (result != 0) {
        return;
    }
    auto& transport = *static_cast<MqttTransport*>(self);
    // At every connection, is  harmless if the broker kept the session, needed if it did not.
    mosquitto_subscribe(client, nullptr, transport.answerTopic_.c_str(), AT_LEAST_ONCE);
    transport.connected_ = true;
    transport.wake();
}

void MqttTransport::onDisconnect(mosquitto*, void* self, int) {
    auto& transport = *static_cast<MqttTransport*>(self);
    transport.connected_ = false;
    transport.wake();
}

void MqttTransport::onMessage(mosquitto*, void* self, const mosquitto_message* message) {
    auto& transport = *static_cast<MqttTransport*>(self);
    {
        const std::lock_guard lock(transport.mutex_);
        transport.documents_.emplace_back(static_cast<const char*>(message->payload),
                                          static_cast<std::size_t>(message->payloadlen));
    }
    transport.wake();
}

void MqttTransport::wake() {
    {
        const std::lock_guard lock(mutex_);
        woken_ = true;
    }
    news_.notify_one();
}
}
