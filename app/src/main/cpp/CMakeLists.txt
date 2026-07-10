cmake_minimum_required(VERSION 3.22.1)
project(aureo_usb LANGUAGES C CXX)

# Native USB Audio Class 2.0 driver (isochronous transfers over usbdevfs).
# Built only when the app is assembled with -PenableNativeUsb (see app/build.gradle.kts).
add_library(aureo_usb SHARED usb_uac.cpp)

find_library(log-lib log)
target_link_libraries(aureo_usb ${log-lib})

target_compile_options(aureo_usb PRIVATE -Wall -Wextra)

# Align LOAD segments to 16 KB so the library loads on Android 15+ 16 KB-page devices.
# (NDK r28+ does this by default; the flag makes it work on older NDKs too.)
target_link_options(aureo_usb PRIVATE "-Wl,-z,max-page-size=16384")
