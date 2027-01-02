#include <set>
#include <string>

#include <gtest/gtest.h>
#include <nlohmann/json.hpp>

#include "cg/hub/event_json.hpp"
#include "contract.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

using nlohmann::json;

HubStatus status() {
    return HubStatus{CG_HUB_VERSION, {TableId{uuid(2)}, TableId{uuid(1)}}, 4, true};
}

TEST(HubStatusJson, MatchesTheContract) {
    EXPECT_NO_THROW(validate("hub-status.schema.json", hub::toJson(status())));
    EXPECT_NO_THROW(validate("hub-status.schema.json", hub::toJson(HubStatus{"0.0.1", {}, 0, false})));
}

TEST(HubStatusJson, SaysEveryFieldWithTheTablesInOrder) {
    EXPECT_EQ(json::parse(hub::toJson(status())), (json{{"version", CG_HUB_VERSION},
                                                        {"tables", json::array({uuid(1), uuid(2)})},
                                                        {"pendingEvents", 4},
                                                        {"localBroker", true}}));
}

TEST(HubStatusJson, AHubWithoutTablesSaysAnEmptyList) {
    const json document = json::parse(hub::toJson(HubStatus{"0.0.1", {}, 0, false}));

    EXPECT_EQ(document.at("tables"), json::array());
    EXPECT_EQ(document.at("localBroker"), false);
}

TEST(HubStatusJson, GoesToTheStatusTopicOfTheVenue) {
    EXPECT_EQ(hub::hubStatusTopicOf(REF.venue), "venues/" + REF.venue.value + "/hub/status");
}

}
}
