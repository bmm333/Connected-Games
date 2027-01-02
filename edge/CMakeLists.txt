cmake_minimum_required(VERSION 3.22)

project(connected_games_edge VERSION 0.1.0 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_compile_options(-Wall -Wextra -Wpedantic -Werror)

include(CTest)

add_subdirectory(core)
add_subdirectory(hub)
add_subdirectory(simulator)
