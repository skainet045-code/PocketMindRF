cmake_minimum_required(VERSION 3.31.6)

project(pocketmind_llama LANGUAGES C CXX)

include(FetchContent)

# Pin upstream to the immutable commit referenced by llama.cpp v1.2.0.
# The first native build needs network access to fetch this source; inference is offline.
FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 7b923e60af99239b876f33c192b736623ab573cf
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(pocketmind_llama SHARED llama_jni.cpp)

target_compile_features(pocketmind_llama PRIVATE cxx_std_17)
target_compile_options(pocketmind_llama PRIVATE -Wno-deprecated-declarations)

target_link_libraries(
    pocketmind_llama
    PRIVATE
    llama
    android
    log
)
