#include <sqlite3.h>

#include <gtest/gtest.h>

#include "cg/hub/sqlite_outbox.hpp"
#include "hub_fixtures.hpp"

namespace cg::test {
namespace {

int walSyncs = 0;
const sqlite3_io_methods* realMethods = nullptr;
sqlite3_io_methods countingMethods;
sqlite3_vfs* realVfs = nullptr;

int countingSync(sqlite3_file* file, int flags) {
    ++walSyncs;
    return realMethods->xSync(file, flags);
}

int countingOpen(sqlite3_vfs*, const char* name, sqlite3_file* file, int flags, int* outFlags) {
    const int result = realVfs->xOpen(realVfs, name, file, flags, outFlags);
    if (result == SQLITE_OK && (flags & SQLITE_OPEN_WAL) != 0) {
        realMethods = file->pMethods;
        countingMethods = *realMethods;
        countingMethods.xSync = countingSync;
        file->pMethods = &countingMethods;
    }
    return result;
}

class CountingDisk {
public:
    CountingDisk() {
        realVfs = sqlite3_vfs_find(nullptr);
        vfs_ = *realVfs;
        vfs_.zName = "counting";
        vfs_.xOpen = countingOpen;
        sqlite3_vfs_register(&vfs_, 1);
    }
    ~CountingDisk() {
        sqlite3_vfs_unregister(&vfs_);
        sqlite3_vfs_register(realVfs, 1);
    }

private:
    sqlite3_vfs vfs_{};
};

TEST(Durability, EveryCommitReachesTheDisk) {
    CountingDisk disk;
    TempDirectory directory;
    hub::SqliteOutbox outbox{directory.database()};
    outbox.append({started(1)}, command());
    walSyncs = 0;

    for (int seq = 2; seq <= 11; ++seq) {
        outbox.append({goal(1, seq)}, command());
    }

    EXPECT_EQ(walSyncs, 10);
}

TEST(Durability, AWinningGoalAndItsEndCostOneSync) {
    CountingDisk disk;
    TempDirectory directory;
    hub::SqliteOutbox outbox{directory.database()};
    outbox.append({started(1)}, command());
    walSyncs = 0;

    outbox.append({goal(1, 2), ended(1, 3)}, command());

    EXPECT_EQ(walSyncs, 1);
}

}
}
