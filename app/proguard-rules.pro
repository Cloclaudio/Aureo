# Media3 / ExoPlayer ship their own consumer rules; nothing custom needed for them.

# Keep the JNI bridge so R8 can't rename/remove methods the native library binds to.
-keepclasseswithmembernames class com.aureo.player.usb.NativeUsbAudio {
    native <methods>;
}
-keep class com.aureo.player.usb.NativeUsbAudio { *; }
