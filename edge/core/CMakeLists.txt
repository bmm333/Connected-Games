add_library(edge_core
    src/match.cpp
    src/match_service.cpp
    src/system.cpp)
target_include_directories(edge_core PUBLIC include)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
