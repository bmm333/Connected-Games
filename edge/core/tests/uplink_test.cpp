#include <algorithm>
#include <chrono>
#include <string>
#include <vector>

#include <gtest/gtest.h>

#include "cg/core/uplink.hpp"

namespace cg::test {
namespace {

using namespace std::chrono_literals;

struct FakeQueue : DeliveryQueue {
    std::vector<Message> waiting;
    std::vector<std::string> accepted;
    std::vector<std::string> rejected;
    bool keepAfterSettle = false;
    int reads = 0;
    int purges = 0;
    int settles = 0;

    std::vector<Message> pending(int limit) override {
        ++reads;
        const auto count = std::min(static_cast<std::size_t>(limit), waiting.size());
        return {waiting.begin(), waiting.begin() + static_cast<long>(count)};
    }

    void settle(const std::vector<EventId>& ok, const std::vector<Rejection>& no) override {
        ++settles;
        std::vector<EventId> gone = ok;
        for (const auto& id : ok) {
            accepted.push_back(id.value);
        }
        for (const auto& rejection : no) {
            rejected.push_back(rejection.id.value + ":" + rejection.reason);
            gone.push_back(rejection.id);
        }
        if (!keepAfterSettle) {
            std::erase_if(waiting, [&](const Message& m) { return std::ranges::find(gone, m.id) != gone.end(); });
        }
    }

    int purge() override {
        EXPECT_GT(settles, purges);
        ++purges;
        return 0;
    }
};

struct FakeTransport : Transport {
    bool up = true;
    std::size_t room = 1000;
    std::string refused;
    std::vector<std::string> published;

    bool connected() const override { return up; }

    bool publish(const std::string& topic, const std::string& payload) override {
        if (published.size() >= room || payload == refused) {
            return false;
        }
        published.push_back(topic + "|" + payload);
        return true;
    }
};

Message message(int n) {
    const std::string number = std::to_string(n);
    return Message{EventId{"e" + number}, "t" + number, "p" + number};
}

struct UplinkTest : ::testing::Test {
    FakeQueue queue;
    FakeTransport transport;
    Uplink uplink{queue, transport};
    Uplink::Time start{};

    void put(int count) {
        for (int n = 1; n <= count; ++n) {
            queue.waiting.push_back(message(n));
        }
    }
};

TEST_F(UplinkTest, SendsNothingWhileOffline) {
    put(2);
    transport.up = false;

    uplink.tick(start);

    EXPECT_TRUE(transport.published.empty());
    EXPECT_EQ(queue.reads, 0);
}

TEST_F(UplinkTest, SendsWhatIsPendingOldestFirst) {
    put(3);

    uplink.tick(start);

    EXPECT_EQ(transport.published, (std::vector<std::string>{"t1|p1", "t2|p2", "t3|p3"}));
}

TEST_F(UplinkTest, OnlyAWindowOfEventsIsOnTheWay) {
    put(25);
    uplink.tick(start);
    uplink.tick(start + 1s);
    ASSERT_EQ(transport.published.size(), 20u);

    uplink.answered(Answer{{EventId{"e1"}, EventId{"e2"}}, {}});
    uplink.tick(start + 2s);

    ASSERT_EQ(transport.published.size(), 22u);
    EXPECT_EQ(transport.published[20], "t21|p21");
    EXPECT_EQ(transport.published[21], "t22|p22");
}

TEST_F(UplinkTest, TheWindowAndTheTimeoutCanBeChosen) {
    put(5);
    Uplink small{queue, transport, UplinkPolicy{2, 5s}};

    small.tick(start);
    small.tick(start + 4999ms);
    ASSERT_EQ(transport.published.size(), 2u);
    small.tick(start + 5s);

    EXPECT_EQ(transport.published.size(), 4u);
}

TEST_F(UplinkTest, SendsAgainOnlyAfterTheTimeout) {
    put(1);
    uplink.tick(start);
    uplink.tick(start + 29999ms);
    ASSERT_EQ(transport.published.size(), 1u);

    uplink.tick(start + 30s);
    ASSERT_EQ(transport.published.size(), 2u);

    uplink.tick(start + 59s);
    ASSERT_EQ(transport.published.size(), 2u);
    uplink.tick(start + 60s);
    EXPECT_EQ(transport.published.size(), 3u);
}

TEST_F(UplinkTest, SendsAgainAtOnceAfterAReconnection) {
    put(2);
    uplink.tick(start);

    transport.up = false;
    uplink.tick(start + 1s);
    transport.up = true;
    uplink.tick(start + 2s);

    EXPECT_EQ(transport.published, (std::vector<std::string>{"t1|p1", "t2|p2", "t1|p1", "t2|p2"}));
}

TEST_F(UplinkTest, StopsAtTheFirstEventThatCannotLeave) {
    put(3);
    transport.room = 1;
    uplink.tick(start);
    ASSERT_EQ(transport.published.size(), 1u);

    transport.room = 1000;
    uplink.tick(start + 1s);

    EXPECT_EQ(transport.published, (std::vector<std::string>{"t1|p1", "t2|p2", "t3|p3"}));
}

TEST_F(UplinkTest, ALaterEventNeverOvertakesOneThatFailed) {
    put(3);
    transport.refused = "p2";
    uplink.tick(start);
    ASSERT_EQ(transport.published, (std::vector<std::string>{"t1|p1"}));

    transport.refused.clear();
    uplink.tick(start + 1s);

    EXPECT_EQ(transport.published, (std::vector<std::string>{"t1|p1", "t2|p2", "t3|p3"}));
}

TEST_F(UplinkTest, AnAnswerIsSavedAndFinishedMatchesAreRemoved) {
    put(3);
    uplink.tick(start);

    uplink.answered(Answer{{EventId{"e1"}}, {Rejection{EventId{"e2"}, "no"}}});

    EXPECT_EQ(queue.accepted, (std::vector<std::string>{"e1"}));
    EXPECT_EQ(queue.rejected, (std::vector<std::string>{"e2:no"}));
    EXPECT_EQ(queue.purges, 1);
}

TEST_F(UplinkTest, ForgetsWhenItSentTheAnsweredEvents) {
    put(3);
    queue.keepAfterSettle = true;
    uplink.tick(start);

    uplink.answered(Answer{{EventId{"e1"}}, {Rejection{EventId{"e2"}, "no"}}});
    uplink.tick(start + 1s);

    EXPECT_EQ(transport.published, (std::vector<std::string>{"t1|p1", "t2|p2", "t3|p3", "t1|p1", "t2|p2"}));
}

}
}
