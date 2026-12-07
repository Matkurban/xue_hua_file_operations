# The Flutter tooling requires that developers have a version of CMake 3.10 or later
# installed. You should not increase this version, as doing so will cause
# the plugin to fail to compile for some customers of the plugin.
cmake_minimum_required(VERSION 3.10)

# Project-level configuration.
set(PROJECT_NAME "xue_hua_file_operations")
project(${PROJECT_NAME} LANGUAGES CXX)

# This value is used when generating builds using this plugin, so it must
# not be changed.
set(PLUGIN_NAME "xue_hua_file_operations_plugin")

# Any new source files that you add to the plugin should be added here.
list(APPEND PLUGIN_SOURCES
  "xue_hua_file_operations_plugin.cc"
  "utils/fl_value_args.cc"
  "utils/file_utils.cc"
  "utils/gtk_window_utils.cc"
  "dialogs/file_dialog_handler.cc"
  "gallery/gallery_saver.cc"
  "system/system_actions.cc"
  "camera/capture_session.cc"
  "camera/camera_capture.cc"
)

find_package(PkgConfig REQUIRED)
pkg_check_modules(GST IMPORTED_TARGET
  gstreamer-1.0 gstreamer-app-1.0 gstreamer-video-1.0)

add_library(${PLUGIN_NAME} SHARED
  ${PLUGIN_SOURCES}
)

apply_standard_settings(${PLUGIN_NAME})
target_compile_features(${PLUGIN_NAME} PRIVATE cxx_std_17)

set_target_properties(${PLUGIN_NAME} PROPERTIES
  CXX_VISIBILITY_PRESET hidden)
target_compile_definitions(${PLUGIN_NAME} PRIVATE FLUTTER_PLUGIN_IMPL)

target_include_directories(${PLUGIN_NAME}
  INTERFACE "${CMAKE_CURRENT_SOURCE_DIR}/include"
  PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}"
)
target_link_libraries(${PLUGIN_NAME} PRIVATE flutter)
target_link_libraries(${PLUGIN_NAME} PRIVATE PkgConfig::GTK)
if(GST_FOUND)
  target_compile_definitions(${PLUGIN_NAME} PRIVATE XUE_HUA_HAVE_GSTREAMER)
  target_link_libraries(${PLUGIN_NAME} PRIVATE PkgConfig::GST)
else()
  message(WARNING "GStreamer development files not found: camera capture "
                  "will report 'unsupported' on Linux")
endif()

set(xue_hua_file_operations_bundled_libraries
  ""
  PARENT_SCOPE
)

# === Tests ===
if (${include_${PROJECT_NAME}_tests})
if(${CMAKE_VERSION} VERSION_LESS "3.11.0")
message("Unit tests require CMake 3.11.0 or later")
else()
set(TEST_RUNNER "${PROJECT_NAME}_test")
enable_testing()

include(FetchContent)
FetchContent_Declare(
  googletest
  URL https://github.com/google/googletest/archive/v1.15.2.zip
)
set(gtest_force_shared_crt ON CACHE BOOL "" FORCE)
set(INSTALL_GTEST OFF CACHE BOOL "Disable installation of googletest" FORCE)

FetchContent_MakeAvailable(googletest)

add_executable(${TEST_RUNNER}
  test/xue_hua_file_operations_plugin_test.cc
  ${PLUGIN_SOURCES}
)
apply_standard_settings(${TEST_RUNNER})
target_compile_features(${TEST_RUNNER} PRIVATE cxx_std_17)
target_include_directories(${TEST_RUNNER} PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")
target_link_libraries(${TEST_RUNNER} PRIVATE flutter)
target_link_libraries(${TEST_RUNNER} PRIVATE PkgConfig::GTK)
if(GST_FOUND)
  target_compile_definitions(${TEST_RUNNER} PRIVATE XUE_HUA_HAVE_GSTREAMER)
  target_link_libraries(${TEST_RUNNER} PRIVATE PkgConfig::GST)
endif()
target_link_libraries(${TEST_RUNNER} PRIVATE gtest_main gmock)

include(GoogleTest)
gtest_discover_tests(${TEST_RUNNER})

endif()  # CMake version check
endif()  # include_${PROJECT_NAME}_tests
