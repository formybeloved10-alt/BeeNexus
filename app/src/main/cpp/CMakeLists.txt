cmake_minimum_required(VERSION 3.22.1)
project(eclipse CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Luau 0.700 (https://github.com/luau-lang/luau, MIT) — только компилятор и VM, без анализатора.
set(LUAU ${CMAKE_CURRENT_SOURCE_DIR}/luau)
file(GLOB LUAU_SOURCES
    ${LUAU}/Common/src/*.cpp
    ${LUAU}/Ast/src/*.cpp
    ${LUAU}/Compiler/src/*.cpp
    ${LUAU}/VM/src/*.cpp)

add_library(luau STATIC ${LUAU_SOURCES})
target_include_directories(luau PUBLIC
    ${LUAU}/Common/include ${LUAU}/Ast/include ${LUAU}/Compiler/include ${LUAU}/VM/include
    PRIVATE ${LUAU}/VM/src)
target_compile_options(luau PRIVATE -O2 -w -fno-math-errno)

add_library(eclipse SHARED eclipse_runtime.cpp eclipse_jni.cpp)
target_link_libraries(eclipse PRIVATE luau)
target_compile_options(eclipse PRIVATE -O2 -Wall)
