#include "cg/core/system.hpp"

#include <cstdint>
#include <cstdio>

namespace cg {

Instant SystemClock::now() {
    return std::chrono::floor<std::chrono::milliseconds>(std::chrono::system_clock::now());
}

UuidV7Generator::UuidV7Generator(Clock& clock) : clock_(clock), random_(std::random_device{}()) {}

std::string UuidV7Generator::next() {
    const auto millis = static_cast<std::uint64_t>(clock_.now().time_since_epoch().count());
    const std::uint64_t high = (millis << 16) | 0x7000 | (random_() & 0x0FFF);
    const std::uint64_t low = 0x8000000000000000ULL | (random_() >> 2);
    char text[37];
    std::snprintf(text, sizeof text, "%08llx-%04llx-%04llx-%04llx-%012llx",
                  static_cast<unsigned long long>(high >> 32),
                  static_cast<unsigned long long>((high >> 16) & 0xFFFF),
                  static_cast<unsigned long long>(high & 0xFFFF),
                  static_cast<unsigned long long>(low >> 48),
                  static_cast<unsigned long long>(low & 0xFFFFFFFFFFFFULL));
    return text;
}

std::uint64_t SystemRandom::next() {
    const std::uint64_t high = device_();
    const std::uint64_t low = device_();
    return (high << 32) | (low & 0xFFFFFFFFULL);
}

}
