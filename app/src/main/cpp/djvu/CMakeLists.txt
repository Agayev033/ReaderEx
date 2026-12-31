cmake_minimum_required(VERSION 3.22)
project(readerex_djvu LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED DJVU_INCLUDE_DIR OR NOT DEFINED DJVU_LIB_DIR)
  message(FATAL_ERROR "Set -DDJVU_INCLUDE_DIR and -DDJVU_LIB_DIR to build libreaderex_djvu.so")
endif()

add_library(readerex_djvu SHARED readerex_djvu_jni.cpp)
target_include_directories(readerex_djvu PRIVATE "${DJVU_INCLUDE_DIR}")
target_link_directories(readerex_djvu PRIVATE "${DJVU_LIB_DIR}")

find_library(LOG_LIB log)
target_link_libraries(readerex_djvu PRIVATE djvulibre ${LOG_LIB})
