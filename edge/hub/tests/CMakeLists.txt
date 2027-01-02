find_package(GTest CONFIG REQUIRED)
find_package(nlohmann_json_schema_validator CONFIG REQUIRED)
include(GoogleTest)

add_executable(edge_hub_tests
    event_json_test.cpp
    table_json_test.cpp
    seat_json_test.cpp
    hub_status_json_test.cpp
    config_test.cpp
    sqlite_outbox_test.cpp
    recovery_test.cpp
    durability_test.cpp)
target_link_libraries(edge_hub_tests PRIVATE
    edge_hub
    nlohmann_json::nlohmann_json
    nlohmann_json_schema_validator::validator
    GTest::gtest_main)
target_include_directories(edge_hub_tests PRIVATE ${PROJECT_SOURCE_DIR}/core/tests)
target_compile_definitions(edge_hub_tests PRIVATE CG_SCHEMAS="${PROJECT_SOURCE_DIR}/../contracts/schemas")
gtest_discover_tests(edge_hub_tests)

find_package(unofficial-mosquitto CONFIG REQUIRED)

# These start a real broker with Docker.
add_executable(edge_hub_mqtt_tests mqtt_test.cpp hub_test.cpp offline_test.cpp cloud_broker_test.cpp)
target_link_libraries(edge_hub_mqtt_tests PRIVATE
    edge_hub
    unofficial::mosquitto::mosquitto
    nlohmann_json::nlohmann_json
    GTest::gtest_main)
target_include_directories(edge_hub_mqtt_tests PRIVATE ${PROJECT_SOURCE_DIR}/core/tests)
target_compile_definitions(edge_hub_mqtt_tests PRIVATE CG_VENUE_BROKER="${PROJECT_SOURCE_DIR}/../infra/venue"
    CG_CLOUD_INFRA="${PROJECT_SOURCE_DIR}/../infra/cloud")
gtest_discover_tests(edge_hub_mqtt_tests PROPERTIES TIMEOUT 120)
