#include <chrono>
#include <set>
#include <stdexcept>
#include <string>
#include <vector>

#include <gtest/gtest.h>

#include "cg/core/status_report.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

struct FakeStatusChannel : StatusChannel {
    bool up = true;
    int count = 1;
    bool refuses = false;
    std::vector<HubStatus> sent;

    bool connected() const override { return up; }

    int connections() const override { return count; }

    bool send(const HubStatus& status) override {
        if (refuses) {
            return false;
        }
        sent.push_back(status);
        return true;
    }

    void reconnect() {
        up = true;
        ++count;
    }
};

const std::set<TableId> TABLES{TableId{"table-1"}, TableId{"table-2"}};

struct StatusReportTest : ::testing::Test {
    FakeStatusChannel cloud;
    FakeQueue queue;
    FakeTransport venue;
    StatusReport report{cloud, queue, venue, "1.2.3", TABLES};
    StatusReport::Time start{};

    void put(int count) {
        for (int n = 1; n <= count; ++n) {
            queue.waiting.push_back(cg::Message{EventId{"e" + std::to_string(n)}, "t", "p"});
        }
    }
};

TEST_F(StatusReportTest, SaysNothingWhileTheCloudIsAway) {
    cloud.up = false;

    report.tick(start);
    report.tick(start + 5min);

    EXPECT_TRUE(cloud.sent.empty());
}

TEST_F(StatusReportTest, SaysItsStatusAsSoonAsItIsConnected) {
    put(3);

    report.tick(start);

    ASSERT_EQ(cloud.sent.size(), 1u);
    EXPECT_EQ(cloud.sent[0], (HubStatus{"1.2.3", TABLES, 3, true}));
}

TEST_F(StatusReportTest, SaysItAgainEveryMinute) {
    report.tick(start);
    report.tick(start + 1s);
    report.tick(start + 59999ms);
    ASSERT_EQ(cloud.sent.size(), 1u);

    report.tick(start + 60s);
    ASSERT_EQ(cloud.sent.size(), 2u);

    report.tick(start + 119s);
    ASSERT_EQ(cloud.sent.size(), 2u);
    report.tick(start + 120s);
    EXPECT_EQ(cloud.sent.size(), 3u);
}

TEST_F(StatusReportTest, SaysItAgainAtOnceAfterAReconnection) {
    report.tick(start);

    cloud.up = false;
    report.tick(start + 1s);
    cloud.reconnect();
    report.tick(start + 2s);

    ASSERT_EQ(cloud.sent.size(), 2u);
    report.tick(start + 61s);
    ASSERT_EQ(cloud.sent.size(), 2u);
    report.tick(start + 62s);
    EXPECT_EQ(cloud.sent.size(), 3u);
}

TEST_F(StatusReportTest, AReconnectionBetweenTwoTicksIsNotMissed) {
    report.tick(start);

    cloud.reconnect();
    report.tick(start + 1s);

    EXPECT_EQ(cloud.sent.size(), 2u);
}

TEST_F(StatusReportTest, AMinuteSpentOfflineSendsNothingUntilTheCloudIsBack) {
    report.tick(start);
    cloud.up = false;

    report.tick(start + 61s);
    report.tick(start + 125s);
    ASSERT_EQ(cloud.sent.size(), 1u);

    cloud.reconnect();
    report.tick(start + 126s);
    EXPECT_EQ(cloud.sent.size(), 2u);
}

TEST_F(StatusReportTest, WaitsUntilTheConnectionIsCounted) {
    cloud.count = 0;
    report.tick(start);
    ASSERT_TRUE(cloud.sent.empty());

    cloud.count = 1;
    report.tick(start + 10ms);

    EXPECT_EQ(cloud.sent.size(), 1u);
}

TEST_F(StatusReportTest, EveryStatusSaysHowThingsAreNow) {
    put(3);
    report.tick(start);

    queue.settle({EventId{"e1"}}, {Rejection{EventId{"e2"}, "no"}});
    venue.up = false;
    report.tick(start + 60s);

    ASSERT_EQ(cloud.sent.size(), 2u);
    EXPECT_EQ(cloud.sent[0].pendingEvents, 3);
    EXPECT_TRUE(cloud.sent[0].localBroker);
    EXPECT_EQ(cloud.sent[1], (HubStatus{"1.2.3", TABLES, 1, false}));
}

TEST_F(StatusReportTest, AStatusThatCouldNotLeaveIsTriedAgainAtTheNextTick) {
    cloud.refuses = true;
    report.tick(start);
    ASSERT_TRUE(cloud.sent.empty());

    cloud.refuses = false;
    report.tick(start + 1s);
    ASSERT_EQ(cloud.sent.size(), 1u);

    report.tick(start + 60s);
    ASSERT_EQ(cloud.sent.size(), 1u);
    report.tick(start + 61s);
    EXPECT_EQ(cloud.sent.size(), 2u);
}

TEST_F(StatusReportTest, AnOutboxThatCannotBeReadDelaysTheStatus) {
    queue.unreadable = true;
    EXPECT_THROW(report.tick(start), std::runtime_error);
    ASSERT_TRUE(cloud.sent.empty());

    queue.unreadable = false;
    report.tick(start + 1s);

    EXPECT_EQ(cloud.sent.size(), 1u);
}

TEST_F(StatusReportTest, AHubWithoutTablesSaysSoToo) {
    StatusReport empty{cloud, queue, venue, "1.2.3", {}};

    empty.tick(start);

    ASSERT_EQ(cloud.sent.size(), 1u);
    EXPECT_TRUE(cloud.sent[0].tables.empty());
}

TEST_F(StatusReportTest, ThePeriodCanBeChosen) {
    StatusReport quick{cloud, queue, venue, "1.2.3", TABLES, 5s};

    quick.tick(start);
    quick.tick(start + 4999ms);
    ASSERT_EQ(cloud.sent.size(), 1u);
    quick.tick(start + 5s);

    EXPECT_EQ(cloud.sent.size(), 2u);
}

}
}
