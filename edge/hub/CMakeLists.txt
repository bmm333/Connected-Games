find_package(CURL CONFIG REQUIRED)
find_package(nlohmann_json CONFIG REQUIRED)
find_package(PahoMqttCpp CONFIG REQUIRED)

add_library(hub_statistics
    src/statistics_screen.cpp
    src/stats_api_client.cpp)
target_include_directories(hub_statistics PUBLIC include)
target_link_libraries(hub_statistics
    PUBLIC nlohmann_json::nlohmann_json CURL::libcurl)

add_executable(edge_hub_statistics
    src/main.cpp
    src/mqtt_connection_status.cpp)
target_link_libraries(edge_hub_statistics
    PRIVATE hub_statistics PahoMqttCpp::paho-mqttpp3)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
