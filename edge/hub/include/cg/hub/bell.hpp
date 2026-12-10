#pragma once

#include <chrono>
#include <condition_variable>
#include <mutex>

namespace cg::hub {

class Bell {
public:
    void ring() {
        {
            const std::lock_guard lock(mutex_);
            rung_ = true;
        }
        news_.notify_one();
    }

    void wait(std::chrono::milliseconds patience) {
        std::unique_lock lock(mutex_);
        news_.wait_for(lock, patience, [this] { return rung_; });
        rung_ = false;
    }

private:
    std::mutex mutex_;
    std::condition_variable news_;
    bool rung_ = false;
};

}
