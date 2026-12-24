cmake_minimum_required(VERSION 3.22.1)
project(pocketmind_native LANGUAGES C CXX)
include(FetchContent)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 7b923e60af99239b876f33c192b736623ab573cf
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(llama_cpp)
add_library(pocketmind_llama SHARED llama_jni.cpp)
set_target_properties(pocketmind_llama PROPERTIES OUTPUT_NAME "pocketmind_llama")
target_compile_options(pocketmind_llama PRIVATE -Wno-deprecated-declarations)
target_link_libraries(pocketmind_llama PRIVATE llama android log)
