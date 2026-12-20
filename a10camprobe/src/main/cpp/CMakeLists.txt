cmake_minimum_required(VERSION 3.22.1)
project(a10_cam_probe)

add_executable(a10_cam_probe a10_cam_probe.c)

add_custom_command(TARGET a10_cam_probe POST_BUILD
    COMMAND ${CMAKE_COMMAND} -E make_directory ${CMAKE_SOURCE_DIR}/../assets
    COMMAND ${CMAKE_COMMAND} -E copy $<TARGET_FILE:a10_cam_probe> ${CMAKE_SOURCE_DIR}/../assets/a10_cam_probe
)
