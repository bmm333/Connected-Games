find_package(SQLiteCpp CONFIG REQUIRED)
find_package(nlohmann_json CONFIG REQUIRED)
find_package(unofficial-mosquitto CONFIG REQUIRED)

add_library(edge_hub
    src/event_json.cpp
    src/mqtt_transport.cpp
    src/sqlite_outbox.cpp)
target_include_directories(edge_hub PUBLIC include)
target_link_libraries(edge_hub PUBLIC edge_core SQLiteCpp PRIVATE nlohmann_json::nlohmann_json unofficial::mosquitto::mosquitto)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
