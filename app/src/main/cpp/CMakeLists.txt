cmake_minimum_required(VERSION 3.22.1)
project(rawbridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ================= LibRaw（完整 RAW 解码管线） =================
# 源码位置
set(LIBRAW_PATH ${CMAKE_CURRENT_SOURCE_DIR}/LibRaw-0.21.3 CACHE STRING "LibRaw source directory" FORCE)

# Android 上关闭一切可选依赖：静态库、无 OpenMP、无 LCMS/Jasper/JPEG(仅影响有损 DNG)、无示例
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_OPENMP OFF CACHE BOOL "" FORCE)
set(ENABLE_LCMS OFF CACHE BOOL "" FORCE)
set(ENABLE_JASPER OFF CACHE BOOL "" FORCE)
set(ENABLE_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ENABLE_RAWSPEED OFF CACHE BOOL "" FORCE)
set(ENABLE_DCRAW_DEBUG OFF CACHE BOOL "" FORCE)
set(ENABLE_X3FTOOLS OFF CACHE BOOL "" FORCE)
set(ENABLE_6BY9RPI OFF CACHE BOOL "" FORCE)
set(ENABLE_REENTRANT OFF CACHE BOOL "" FORCE)
set(LIBRAW_INSTALL OFF CACHE BOOL "" FORCE)
set(LIBRAW_UNINSTALL_TARGET OFF CACHE BOOL "" FORCE)

add_subdirectory(LibRaw-cmake-master libraw_cmake)

# ================= JNI 桥接 =================
add_library(rawbridge SHARED raw_bridge.cpp)
target_link_libraries(rawbridge libraw::libraw)
