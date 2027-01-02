#include <map>
#include <set>
#include <stdexcept>
#include <string>
#include <vector>

#include <gtest/gtest.h>

#include "cg/hub/config.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using Values = std::map<std::string, std::string>;

Values minimal() {
    return {{"CG_TENANT_ID", "tenant-a"},
            {"CG_VENUE_ID", REF.venue.value},
            {"CG_CLOUD_HOST", "mqtt.example.org"},
            {"CG_CLOUD_CA", "/certs/ca.crt"},
            {"CG_CLOUD_CERT", "/certs/hub.crt"},
            {"CG_CLOUD_KEY", "/certs/hub.key"}};
}

hub::HubSettings read(const Values& values) {
    return hub::settingsFrom([&](const std::string& name) {
        const auto found = values.find(name);
        return found == values.end() ? std::string() : found->second;
    });
}

Values with(Values values, const std::string& name, const std::string& value) {
    values[name] = value;
    return values;
}

std::string complaint(const Values& values) {
    try {
        read(values);
    } catch (const std::invalid_argument& error) {
        return error.what();
    }
    return "";
}

TEST(Config, NeedsOnlyWhoItIsAndWhereTheCloudIs) {
    const hub::HubSettings settings = read(minimal());

    EXPECT_EQ(settings.tenant.value, "tenant-a");
    EXPECT_EQ(settings.venue, REF.venue);
    EXPECT_EQ(settings.database, "hub.db");
    EXPECT_EQ(settings.local.host, "127.0.0.1");
    EXPECT_EQ(settings.local.port, 1883);
    EXPECT_FALSE(settings.local.tls.has_value());
    EXPECT_FALSE(settings.local.login.has_value());
    EXPECT_EQ(settings.cloud.host, "mqtt.example.org");
    EXPECT_EQ(settings.cloud.port, 8883);
    ASSERT_TRUE(settings.cloud.tls.has_value());
    EXPECT_EQ(settings.cloud.tls->ca, "/certs/ca.crt");
    EXPECT_EQ(settings.cloud.tls->certificate, "/certs/hub.crt");
    EXPECT_EQ(settings.cloud.tls->key, "/certs/hub.key");
}

TEST(Config, EachBrokerHasItsOwnNameAndTopics) {
    const hub::HubSettings settings = read(minimal());
    const std::string venue = REF.venue.value;

    EXPECT_EQ(settings.cloud.clientId, "hub-" + venue);
    EXPECT_EQ(settings.local.clientId, "hub-local-" + venue);
    EXPECT_EQ(settings.local.subscriptions, (std::vector<std::string>{"venues/" + venue + "/tables/+/commands"}));
    EXPECT_EQ(settings.cloud.subscriptions,
              (std::vector<std::string>{"venues/" + venue + "/hub/ack", "venues/" + venue + "/tables/+/commands"}));
}

TEST(Config, TakesWhatIsSet) {
    Values values = minimal();
    values["CG_DATABASE"] = "/var/lib/hub/outbox.db";
    values["CG_LOCAL_HOST"] = "10.0.0.2";
    values["CG_LOCAL_PORT"] = "1884";
    values["CG_LOCAL_USER"] = "hub";
    values["CG_LOCAL_PASSWORD"] = "secret";
    values["CG_CLOUD_PORT"] = "443";

    const hub::HubSettings settings = read(values);

    EXPECT_EQ(settings.database, "/var/lib/hub/outbox.db");
    EXPECT_EQ(settings.local.host, "10.0.0.2");
    EXPECT_EQ(settings.local.port, 1884);
    ASSERT_TRUE(settings.local.login.has_value());
    EXPECT_EQ(settings.local.login->username, "hub");
    EXPECT_EQ(settings.local.login->password, "secret");
    EXPECT_EQ(settings.cloud.port, 443);
}

TEST(Config, SaysWhichSettingIsMissing) {
    for (const std::string name : {"CG_TENANT_ID", "CG_VENUE_ID", "CG_CLOUD_HOST"}) {
        Values values = minimal();
        values.erase(name);
        EXPECT_NE(complaint(values).find(name), std::string::npos) << name;
    }
}

TEST(Config, TheVenueIsAUuid) {
    EXPECT_NE(complaint(with(minimal(), "CG_VENUE_ID", "bar-centrale")).find("CG_VENUE_ID"), std::string::npos);
}

TEST(Config, RefusesWhatIsNotAPort) {
    for (const char* wrong : {"0", "65536", "-1", "mqtt", "88x3", "1883 ", " 1883", "99999999999"}) {
        EXPECT_THROW(read(with(minimal(), "CG_CLOUD_PORT", wrong)), std::invalid_argument) << wrong;
        EXPECT_THROW(read(with(minimal(), "CG_LOCAL_PORT", wrong)), std::invalid_argument) << wrong;
    }
    EXPECT_EQ(read(with(minimal(), "CG_CLOUD_PORT", "1")).cloud.port, 1);
    EXPECT_EQ(read(with(minimal(), "CG_CLOUD_PORT", "65535")).cloud.port, 65535);
}

TEST(Config, TheCloudNeedsAllThreeCertificateFiles) {
    for (const std::string name : {"CG_CLOUD_CA", "CG_CLOUD_CERT", "CG_CLOUD_KEY"}) {
        Values values = minimal();
        values.erase(name);
        EXPECT_THROW(read(values), std::invalid_argument) << name;
        values["CG_CLOUD_PLAINTEXT"] = "yes";
        EXPECT_THROW(read(values), std::invalid_argument) << name;
    }
}

TEST(Config, PlainTextOnlyWhenAskedForInWords) {
    Values values = minimal();
    values.erase("CG_CLOUD_CA");
    values.erase("CG_CLOUD_CERT");
    values.erase("CG_CLOUD_KEY");

    EXPECT_THROW(read(values), std::invalid_argument);
    EXPECT_THROW(read(with(values, "CG_CLOUD_PLAINTEXT", "no")), std::invalid_argument);
    EXPECT_FALSE(read(with(values, "CG_CLOUD_PLAINTEXT", "yes")).cloud.tls.has_value());
}

TEST(Config, TheHubAnnouncesItselfOnBothBrokers) {
    const hub::HubSettings settings = read(minimal());

    for (const hub::MqttSettings& broker : {settings.local, settings.cloud}) {
        ASSERT_TRUE(broker.presence.has_value());
        EXPECT_EQ(broker.presence->topic, "venues/" + REF.venue.value + "/hub/presence");
        EXPECT_EQ(broker.presence->online, R"({"online":true})");
        EXPECT_EQ(broker.presence->offline, R"({"online":false})");
    }
}

TEST(Config, AHubWithoutTablesSeatsNobody) {
    EXPECT_TRUE(read(minimal()).tables.empty());
}

TEST(Config, TheTablesAreAListOfUuids) {
    const hub::HubSettings one = read(with(minimal(), "CG_TABLES", uuid(1)));
    const hub::HubSettings three =
        read(with(minimal(), "CG_TABLES", uuid(3) + "," + uuid(1) + "," + uuid(3) + "," + uuid(2)));

    EXPECT_EQ(one.tables, (std::set<TableId>{TableId{uuid(1)}}));
    EXPECT_EQ(three.tables, (std::set<TableId>{TableId{uuid(1)}, TableId{uuid(2)}, TableId{uuid(3)}}));
}

TEST(Config, TablesAreKeptInLowerCaseLikeTheTopicsOfTheConsole) {
    const hub::HubSettings upper = read(with(minimal(), "CG_TABLES", "D0000000-0000-4000-8000-00000000000A"));

    EXPECT_EQ(upper.tables, (std::set<TableId>{TableId{"d0000000-0000-4000-8000-00000000000a"}}));
}

TEST(Config, RefusesATableThatIsNotAUuid) {
    const std::vector<std::string> wrongs{"table-1", uuid(1) + ",", "," + uuid(1), uuid(1) + ",," + uuid(2),
                                          uuid(1) + ", " + uuid(2), uuid(1) + ";" + uuid(2)};
    for (const std::string& wrong : wrongs) {
        EXPECT_NE(complaint(with(minimal(), "CG_TABLES", wrong)).find("CG_TABLES"), std::string::npos) << wrong;
    }
}

TEST(Config, AHubHasAtMost64Tables) {
    std::string tables = uuid(1);
    for (int n = 2; n <= 64; ++n) {
        tables += "," + uuid(n);
    }

    EXPECT_EQ(read(with(minimal(), "CG_TABLES", tables)).tables.size(), 64U);
    EXPECT_EQ(read(with(minimal(), "CG_TABLES", tables + "," + uuid(64))).tables.size(), 64U);
    EXPECT_NE(complaint(with(minimal(), "CG_TABLES", tables + "," + uuid(65))).find("CG_TABLES"), std::string::npos);
}

TEST(Config, AProgramThatOnlyTalksToTheVenueBrokerIsNotTheHub) {
    const Values values = minimal();

    const hub::MqttSettings broker = hub::localBrokerFrom([&](const std::string& name) {
        const auto found = values.find(name);
        return found == values.end() ? std::string() : found->second;
    });

    EXPECT_FALSE(broker.presence.has_value());
}

TEST(Config, ALoginIsAUserAndAPassword) {
    EXPECT_THROW(read(with(minimal(), "CG_LOCAL_USER", "hub")), std::invalid_argument);
    EXPECT_THROW(read(with(minimal(), "CG_LOCAL_PASSWORD", "secret")), std::invalid_argument);
}

}
}
