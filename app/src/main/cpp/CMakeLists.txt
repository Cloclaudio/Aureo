cmake_minimum_required(VERSION 3.22.1)
project(aureo_usb LANGUAGES C CXX)

# Native USB Audio Class 2.0 driver (isochronous transfers over usbdevfs).
# Built only when the app is assembled with -PenableNativeUsb (see app/build.gradle.kts).
add_library(aureo_usb SHARED usb_uac.cpp)

find_library(log-lib log)
target_link_libraries(aureo_usb ${log-lib})

target_compile_options(aureo_usb PRIVATE -Wall -Wextra)
