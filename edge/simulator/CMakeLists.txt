find_package(nlohmann_json CONFIG REQUIRED)

add_library(edge_simulator src/simulator.cpp)
target_include_directories(edge_simulator PUBLIC include)
target_link_libraries(edge_simulator PUBLIC edge_hub PRIVATE nlohmann_json::nlohmann_json)

add_executable(cg_simulator src/main.cpp)
target_link_libraries(cg_simulator PRIVATE edge_simulator)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
