find_package(GTest CONFIG REQUIRED)
include(GoogleTest)

add_executable(hub_statistics_tests
    adapters/in/console/statistics_screen_test.cpp
    adapters/out/http/StatsApiRepositoryTest.cpp
    application/LoadVenueStatsServiceTest.cpp)
target_link_libraries(hub_statistics_tests
    PRIVATE hub_application hub_adapters GTest::gtest_main)
gtest_discover_tests(hub_statistics_tests)
