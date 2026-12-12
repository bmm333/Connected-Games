find_package(GTest CONFIG REQUIRED)
include(GoogleTest)

add_executable(edge_simulator_tests simulator_test.cpp)
target_link_libraries(edge_simulator_tests PRIVATE edge_simulator GTest::gtest_main)
target_include_directories(edge_simulator_tests PRIVATE
    ${PROJECT_SOURCE_DIR}/core/tests
    ${PROJECT_SOURCE_DIR}/hub/tests)
gtest_discover_tests(edge_simulator_tests)

# Plays a match with the real program, a real hub and a real broker (Docker).
add_executable(edge_simulator_mqtt_tests simulator_mqtt_test.cpp)
target_link_libraries(edge_simulator_mqtt_tests PRIVATE edge_simulator GTest::gtest_main)
target_include_directories(edge_simulator_mqtt_tests PRIVATE
    ${PROJECT_SOURCE_DIR}/core/tests
    ${PROJECT_SOURCE_DIR}/hub/tests)
target_compile_definitions(edge_simulator_mqtt_tests PRIVATE CG_SIMULATOR="$<TARGET_FILE:cg_simulator>")
add_dependencies(edge_simulator_mqtt_tests cg_simulator)
gtest_discover_tests(edge_simulator_mqtt_tests PROPERTIES TIMEOUT 120)

# The same with the broker of infra/venue: its users, passwords and ACL, a kiosk and a cloud broker.
find_package(unofficial-mosquitto CONFIG REQUIRED)
find_package(nlohmann_json CONFIG REQUIRED)
add_executable(edge_simulator_venue_tests simulator_venue_test.cpp)
target_link_libraries(edge_simulator_venue_tests PRIVATE
    edge_simulator
    unofficial::mosquitto::mosquitto
    nlohmann_json::nlohmann_json
    GTest::gtest_main)
target_include_directories(edge_simulator_venue_tests PRIVATE
    ${PROJECT_SOURCE_DIR}/core/tests
    ${PROJECT_SOURCE_DIR}/hub/tests)
target_compile_definitions(edge_simulator_venue_tests PRIVATE
    CG_SIMULATOR="$<TARGET_FILE:cg_simulator>"
    CG_VENUE_BROKER="${PROJECT_SOURCE_DIR}/../infra/venue")
add_dependencies(edge_simulator_venue_tests cg_simulator)
gtest_discover_tests(edge_simulator_venue_tests PROPERTIES TIMEOUT 120)
