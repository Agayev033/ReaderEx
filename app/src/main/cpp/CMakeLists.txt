cmake_minimum_required(VERSION 3.22)
project(readerex_llama LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED LLAMA_INCLUDE_DIR OR NOT DEFINED GGML_INCLUDE_DIR OR NOT DEFINED LLAMA_LIB_DIR)
  message(FATAL_ERROR "Set -DLLAMA_INCLUDE_DIR, -DGGML_INCLUDE_DIR, and -DLLAMA_LIB_DIR to build libreaderex_llama.so")
endif()

add_library(readerex_llama SHARED readerex_llama_jni.cpp)
target_include_directories(readerex_llama PRIVATE "${LLAMA_INCLUDE_DIR}" "${GGML_INCLUDE_DIR}")
target_link_directories(readerex_llama PRIVATE "${LLAMA_LIB_DIR}")

find_library(LOG_LIB log)
target_link_libraries(readerex_llama PRIVATE llama ${LOG_LIB})
