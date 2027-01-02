find_package(GTest CONFIG REQUIRED)
include(GoogleTest)

add_executable(edge_core_tests
    lobbies_test.cpp
    lobby_test.cpp
    match_test.cpp
    match_service_test.cpp
    status_report_test.cpp
    system_test.cpp
    uplink_test.cpp
    table_board_test.cpp
    table_controller_test.cpp)
target_link_libraries(edge_core_tests PRIVATE edge_core GTest::gtest_main)
gtest_discover_tests(edge_core_tests)
