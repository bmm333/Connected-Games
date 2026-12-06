find_package(CURL CONFIG REQUIRED)
find_package(nlohmann_json CONFIG REQUIRED)
find_package(PahoMqttCpp CONFIG REQUIRED)

add_library(hub_application
    src/application/service/LoadVenueStatsService.cpp)
target_include_directories(hub_application PUBLIC include)

add_library(hub_adapters
    src/adapters/in/console/statistics_screen.cpp
    src/adapters/out/http/stats_api_repository.cpp
    src/adapters/out/mqtt/mqtt_connection_status.cpp)
target_include_directories(hub_adapters PUBLIC include)
target_link_libraries(hub_adapters
    PUBLIC CURL::libcurl nlohmann_json::nlohmann_json
           PahoMqttCpp::paho-mqttpp3)

add_executable(edge_hub_statistics src/main.cpp)
target_link_libraries(edge_hub_statistics PRIVATE hub_application hub_adapters)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
