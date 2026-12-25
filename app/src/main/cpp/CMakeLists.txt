cmake_minimum_required(VERSION 3.22.1)

project("aether_native" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)
find_library(android-lib android)
find_library(jnigraphics-lib jnigraphics)

add_library(
    aether_native
    SHARED
    aether_native_core.cpp
)

target_compile_options(
    aether_native
    PRIVATE
    -std=c++20
    -O3
    -ffast-math
    -Wall
    -Wextra
)

target_link_options(
    aether_native
    PRIVATE
    "-Wl,-z,max-page-size=16384"
)

target_link_libraries(
    aether_native
    oboe::oboe
    ${jnigraphics-lib}
    ${android-lib}
    ${log-lib}
)
