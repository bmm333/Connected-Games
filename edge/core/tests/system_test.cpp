#include <cstdint>
#include <regex>
#include <set>
#include <string>

#include <gtest/gtest.h>

#include "cg/core/system.hpp"
#include "fakes.hpp"

namespace cg::test {
namespace {

const std::regex UUID_V7("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");

TEST(UuidV7, HasTheVersionSevenLayout) {
    FakeClock clock;
    UuidV7Generator ids(clock);
    for (int i = 0; i < 200; ++i) {
        const std::string id = ids.next();
        EXPECT_TRUE(std::regex_match(id, UUID_V7)) << id;
    }
}

TEST(UuidV7, StartsWithTheTimeInMilliseconds) {
    FakeClock clock;
    clock.time = at(0x0123456789abLL);
    UuidV7Generator ids(clock);
    EXPECT_EQ(ids.next().substr(0, 15), "01234567-89ab-7");
}

TEST(UuidV7, LaterIdsSortAfterEarlierOnes) {
    FakeClock clock;
    clock.time = at(1'700'000'000'000);
    UuidV7Generator ids(clock);
    const std::string earlier = ids.next();
    clock.time = at(1'700'000'000'001);
    EXPECT_LT(earlier, ids.next());
}

TEST(UuidV7, IdsOfTheSameMillisecondAreDifferentInBothRandomParts) {
    FakeClock clock;
    UuidV7Generator ids(clock);
    std::set<std::string> all;
    std::set<std::string> middle;
    std::set<std::string> tail;
    for (int i = 0; i < 500; ++i) {
        const std::string id = ids.next();
        all.insert(id);
        middle.insert(id.substr(15, 3));
        tail.insert(id.substr(24));
    }
    EXPECT_EQ(all.size(), 500u);
    EXPECT_GT(middle.size(), 100u);
    EXPECT_EQ(tail.size(), 500u);
}

TEST(UuidV7, TwoGeneratorsDoNotRepeatEachOther) {
    FakeClock clock;
    UuidV7Generator one(clock);
    UuidV7Generator two(clock);
    EXPECT_NE(one.next(), two.next());
}

TEST(SystemClockTest, TellsTheCurrentTime) {
    SystemClock clock;
    const auto before = std::chrono::floor<std::chrono::milliseconds>(std::chrono::system_clock::now());
    const Instant now = clock.now();
    const auto after = std::chrono::system_clock::now();
    EXPECT_GE(now, before);
    EXPECT_LE(now, after);
}

TEST(SystemRandomTest, DrawsAllSixtyFourBits) {
    SystemRandom random;
    std::uint64_t seen = 0;
    std::set<std::uint64_t> draws;
    for (int i = 0; i < 64; ++i) {
        const std::uint64_t draw = random.next();
        seen |= draw;
        draws.insert(draw);
    }
    EXPECT_EQ(seen, ~std::uint64_t{0});
    EXPECT_EQ(draws.size(), 64u);
}

}
}
