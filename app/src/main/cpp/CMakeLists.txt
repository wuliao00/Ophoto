cmake_minimum_required(VERSION 3.22.1)
project(ophoto_ncnn LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Vendored ncnn 20261020 (BSD-3-Clause) Android-Vulkan static libraries.
# Headers are shared; the static archives are per ABI.
set(NCNN_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/ncnn)
set(NCNN_ABI_DIR ${NCNN_ROOT}/${ANDROID_ABI})

add_library(ophoto_ncnn SHARED ophoto_ncnn.cpp)

target_include_directories(ophoto_ncnn PRIVATE
    ${NCNN_ROOT}/include
    ${NCNN_ROOT}/include/ncnn
)

target_compile_options(ophoto_ncnn PRIVATE -fopenmp -fno-rtti -fno-exceptions -O2)

target_link_libraries(ophoto_ncnn PRIVATE
    ${NCNN_ABI_DIR}/lib/libncnn.a
    ${NCNN_ABI_DIR}/lib/libglslang.a
    ${NCNN_ABI_DIR}/lib/libSPIRV.a
    android
    jnigraphics
    log
    dl
)

target_link_options(ophoto_ncnn PRIVATE -fopenmp -static-openmp)
