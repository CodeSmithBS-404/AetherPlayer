cmake_minimum_required(VERSION 3.22.1)

project("aether_native" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(
    aether_native
    SHARED
    aether_native_bridge.cpp
)

target_compile_options(
    aether_native
    PRIVATE
    -std=c++20
    -O3
    -Wall
    -Wextra
)

find_library(log-lib log)
find_library(android-lib android)

target_link_libraries(
    aether_native
    ${android-lib}
    ${log-lib}
)
