cmake_minimum_required(VERSION 3.22)
project(readerex_sherpa LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED SHERPA_INCLUDE_DIR OR NOT DEFINED SHERPA_LIB_DIR)
  message(FATAL_ERROR "Set -DSHERPA_INCLUDE_DIR and -DSHERPA_LIB_DIR to build libreaderex_sherpa.so")
endif()

add_library(readerex_sherpa SHARED readerex_sherpa_jni.cpp)
target_include_directories(readerex_sherpa PRIVATE "${SHERPA_INCLUDE_DIR}")
target_link_directories(readerex_sherpa PRIVATE "${SHERPA_LIB_DIR}")

find_library(LOG_LIB log)
target_link_libraries(readerex_sherpa PRIVATE sherpa-onnx-c-api ${LOG_LIB})
