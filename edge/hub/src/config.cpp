#include "cg/hub/config.hpp"

#include <algorithm>
#include <cctype>
#include <charconv>
#include <set>
#include <stdexcept>

#include "cg/hub/event_json.hpp"

namespace cg::hub {

namespace {

constexpr std::size_t MAX_TABLES = 64;

std::string required(const Lookup& lookup, const std::string& name) {
    std::string value = lookup(name);
    if (value.empty()) {
        throw std::invalid_argument(name + " is not set");
    }
    return value;
}

std::string orElse(const Lookup& lookup, const std::string& name, const std::string& fallback) {
    std::string value = lookup(name);
    return value.empty() ? fallback : value;
}

int portOf(const Lookup& lookup, const std::string& name, int fallback) {
    const std::string value = lookup(name);
    if (value.empty()) {
        return fallback;
    }
    int port = 0;
    const char* end = value.data() + value.size();
    const auto [stop, error] = std::from_chars(value.data(), end, port);
    if (error != std::errc{} || stop != end || port < 1 || port > 65535) {
        throw std::invalid_argument(name + " is not a port: " + value);
    }
    return port;
}

std::optional<TlsFiles> tlsOf(const Lookup& lookup) {
    const TlsFiles files{lookup("CG_CLOUD_CA"), lookup("CG_CLOUD_CERT"), lookup("CG_CLOUD_KEY")};
    if (!files.ca.empty() && !files.certificate.empty() && !files.key.empty()) {
        return files;
    }
    if (files.ca.empty() && files.certificate.empty() && files.key.empty() &&
        lookup("CG_CLOUD_PLAINTEXT") == "yes") {
        return std::nullopt;
    }
    throw std::invalid_argument("Set CG_CLOUD_CA, CG_CLOUD_CERT and CG_CLOUD_KEY");
}

std::optional<Login> loginOf(const Lookup& lookup) {
    const Login login{lookup("CG_LOCAL_USER"), lookup("CG_LOCAL_PASSWORD")};
    if (login.username.empty() != login.password.empty()) {
        throw std::invalid_argument("Set both CG_LOCAL_USER and CG_LOCAL_PASSWORD, or neither");
    }
    if (login.username.empty()) {
        return std::nullopt;
    }
    return login;
}

std::set<TableId> tablesOf(const Lookup& lookup) {
    const std::string value = lookup("CG_TABLES");
    std::set<TableId> tables;
    if (value.empty()) {
        return tables;
    }
    std::size_t from = 0;
    while (true) {
        const std::size_t comma = value.find(',', from);
        std::string table = value.substr(from, comma == std::string::npos ? std::string::npos : comma - from);
        std::transform(table.begin(), table.end(), table.begin(),
                       [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        if (!isUuid(table)) {
            throw std::invalid_argument("CG_TABLES has a table that is not a UUID: " + table);
        }
        tables.insert(TableId{table});
        if (tables.size() > MAX_TABLES) {
            throw std::invalid_argument("CG_TABLES has more than " + std::to_string(MAX_TABLES) + " tables");
        }
        if (comma == std::string::npos) {
            return tables;
        }
        from = comma + 1;
    }
}

}

MqttSettings localBrokerFrom(const Lookup& lookup){
    MqttSettings broker;
    broker.host=orElse(lookup,"CG_LOCAL_HOST","127.0.0.1");
    broker.port=portOf(lookup,"CG_LOCAL_PORT",1883);
    broker.login=loginOf(lookup);
    return broker;
}

HubSettings settingsFrom(const Lookup& lookup) {
    HubSettings settings;
    settings.tenant = TenantId{required(lookup, "CG_TENANT_ID")};
    settings.venue = VenueId{required(lookup, "CG_VENUE_ID")};
    if (!isUuid(settings.venue.value)) {
        throw std::invalid_argument("CG_VENUE_ID is not a UUID");
    }
    settings.database = orElse(lookup, "CG_DATABASE", "hub.db");
    settings.tables = tablesOf(lookup);

    const Presence presence{presenceTopicOf(settings.venue), presenceJson(true), presenceJson(false)};
    settings.local = localBrokerFrom(lookup);
    settings.local.clientId = "hub-local-" + settings.venue.value;
    settings.local.subscriptions = {commandsTopicOf(settings.venue)};
    settings.local.presence = presence;

    settings.cloud.host = required(lookup, "CG_CLOUD_HOST");
    settings.cloud.port = portOf(lookup, "CG_CLOUD_PORT", 8883);
    settings.cloud.clientId = "hub-" + settings.venue.value;
    settings.cloud.subscriptions = {ackTopicOf(settings.venue), commandsTopicOf(settings.venue)};
    settings.cloud.tls = tlsOf(lookup);
    settings.cloud.presence = presence;
    return settings;
}

}
