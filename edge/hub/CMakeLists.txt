find_package(SQLiteCpp CONFIG REQUIRED)
find_package(nlohmann_json CONFIG REQUIRED)
find_package(unofficial-mosquitto CONFIG REQUIRED)

add_library(edge_hub
    src/config.cpp
    src/event_json.cpp
    src/hub.cpp
    src/mqtt_replies.cpp
    src/mqtt_screen.cpp
    src/mqtt_status.cpp
    src/mqtt_transport.cpp
    src/sqlite_outbox.cpp)
target_include_directories(edge_hub PUBLIC include)
target_compile_definitions(edge_hub PUBLIC CG_HUB_VERSION="${PROJECT_VERSION}")
target_link_libraries(edge_hub PUBLIC edge_core SQLiteCpp PRIVATE nlohmann_json::nlohmann_json unofficial::mosquitto::mosquitto)

add_executable(cg_hub src/main.cpp)
target_link_libraries(cg_hub PRIVATE edge_hub)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
