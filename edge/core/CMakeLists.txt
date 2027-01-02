add_library(edge_core
    src/lobbies.cpp
    src/lobby.cpp
    src/match.cpp
    src/match_service.cpp
    src/status_report.cpp
    src/system.cpp
    src/table_board.cpp
    src/table_controller.cpp
    src/uplink.cpp    
)
target_include_directories(edge_core PUBLIC include)

if(BUILD_TESTING)
    add_subdirectory(tests)
endif()
