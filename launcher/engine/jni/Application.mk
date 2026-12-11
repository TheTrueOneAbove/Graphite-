# NDK_TOOLCHAIN_VERSION := 4.9
APP_PLATFORM := android-21
APP_STL := system
# APP_ABI := armeabi-v7a arm64-v8a x86 x86_64
# Android 15+ devices may use 16 KB memory pages; libraries must be aligned for them.
APP_LDFLAGS += -Wl,-z,max-page-size=16384
