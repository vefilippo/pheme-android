# Application.mk for Moonlight

# Our minimum version is Android 5.0
APP_PLATFORM := android-21

# We support 16KB pages
APP_SUPPORT_FLEXIBLE_PAGE_SIZES := true

# The NDK builds 32-bit ARM for size (-Oz), but packet recovery and audio need speed there too
APP_CFLAGS += $(if $(filter 1,$(NDK_DEBUG)),,-O2)
