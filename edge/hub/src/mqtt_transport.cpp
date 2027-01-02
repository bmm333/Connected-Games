#include "cg/hub/mqtt_transport.hpp"

#include <algorithm>
#include <csignal>
#include <stdexcept>

#include <mosquitto.h>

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
MqttTransport::MqttTransport(const MqttSettings& settings,Bell& bell) : subscriptions_(settings.subscriptions),presence_(settings.presence),bell_(bell),client_(nullptr,mosquitto_destroy){
    //OpenSSL wr to socket with write(). if broker closes it halfway sgpipe kill hub.
    std::signal(SIGPIPE,SIG_IGN);
    mosquitto_lib_init();
    //fixe id and a persistent session, broker keeps what arrives while hub is offile.
    client_.reset(mosquitto_new(settings.clientId.c_str(),false,this));
    if(!client_){
        throw std::runtime_error("cannot create the mqtt client");
    }
    mosquitto_connect_callback_set(client_.get(),&MqttTransport::onConnect);
    mosquitto_disconnect_callback_set(client_.get(),&MqttTransport::onDisconnect);
    mosquitto_message_callback_set(client_.get(),&MqttTransport::onMessage);
    if(settings.tls){
        require(mosquitto_tls_set(client_.get(),settings.tls->ca.c_str(),nullptr,settings.tls->certificate.c_str(),settings.tls->key.c_str(),nullptr),"TLS files");
    }
    if(settings.login){
        require(mosquitto_username_pw_set(client_.get(),settings.login->username.c_str(),settings.login->password.c_str()),"login");
    }
    if(presence_){
        require(mosquitto_will_set(client_.get(),presence_->topic.c_str(),static_cast<int>(presence_->offline.size()),presence_->offline.data(),AT_LEAST_ONCE,true),"last will");
    }
    //hub thread pub while net thread rd. 
    require(mosquitto_threaded_set(client_.get(),true),"threads");
    //our own thread, not mosquitto lop start.
    network_=std::thread(&MqttTransport::network,this,settings.host,settings.port);
    }
MqttTransport::~MqttTransport() {
    if(presence_){
        //A clean DISCONNECT makes the broker throw the will away, so on a normal stop (update, restart) we say "offline" ourselves.
        //Sent before the stop flag, while the network thread is still there to write it. If the thread stops before it writes the
        //PUBLISH, the DISCONNECT is not written either: the broker sees a dead connection and sends the will. "offline" in both
        //cases, so do not "fix" this order.
        send(presence_->topic,presence_->offline,true);
    }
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

int MqttTransport::connections() const {
    return connections_;
}

bool MqttTransport::publish(const std::string& topic, const std::string& payload) {
    return send(topic, payload, false);
}

bool MqttTransport::retain(const std::string& topic, const std::string& payload) {
    return send(topic, payload, true);
}

bool MqttTransport::send(const std::string& topic, const std::string& payload, bool retained) {
    return mosquitto_publish(client_.get(), nullptr, topic.c_str(), static_cast<int>(payload.size()),
                             payload.data(), AT_LEAST_ONCE, retained) == MOSQ_ERR_SUCCESS;
}

std::vector<Incoming> MqttTransport::take() {
    std::vector<Incoming> taken;
    const std::lock_guard lock(mutex_);
    taken.swap(inbox_);
    return taken;
}
void MqttTransport::onConnect(mosquitto* client, void* self, int result) {
    if (result != 0) {
        return;
    }
    auto& transport = *static_cast<MqttTransport*>(self);
    // At every connection, is  harmless if the broker kept the session, needed if it did not.
    for (const std::string& subscription : transport.subscriptions_) {
        mosquitto_subscribe(client, nullptr, subscription.c_str(), AT_LEAST_ONCE);
    }
    if(transport.presence_){
        transport.retain(transport.presence_->topic,transport.presence_->online);
    }
    transport.connected_ = true;
    ++transport.connections_;
    transport.bell_.ring();
}

void MqttTransport::onDisconnect(mosquitto*, void* self, int) {
    auto& transport = *static_cast<MqttTransport*>(self);
    transport.connected_ = false;
    transport.bell_.ring();
}

void MqttTransport::onMessage(mosquitto*, void* self, const mosquitto_message* message) {
    auto& transport = *static_cast<MqttTransport*>(self);
    {
        const std::lock_guard lock(transport.mutex_);
        transport.inbox_.push_back(
            Incoming{message->topic,
                     std::string(static_cast<const char*>(message->payload),
                                 static_cast<std::size_t>(message->payloadlen)),
                     message->retain, std::chrono::steady_clock::now()});
    }
    transport.bell_.ring();
}
}
