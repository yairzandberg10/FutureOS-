# FutureOS - Qin F22 Pro device makefile.
# Facts measured on the phone (14.11.2026, aosp/rom-repack/README.md): Android 12 launch,
# A/B (slot a), dynamic partitions, Virtual A/B, super 8GB, kernel 4.14.186, boot header v2.

DEVICE_PATH := device/qin/f22pro

# --- Partitions / updates ---
PRODUCT_USE_DYNAMIC_PARTITIONS := true
PRODUCT_SHIPPING_API_LEVEL := 31
FUTUREOS_OTA_MODE := vab

# --- Display: 640x960, keypad only ---
TARGET_SCREEN_WIDTH := 640
TARGET_SCREEN_HEIGHT := 960
PRODUCT_AAPT_CONFIG := normal
PRODUCT_AAPT_PREF_CONFIG := xhdpi

# --- Stock vendor blobs that live on system (vendor itself is a prebuilt image) ---
# vendor/qin/f22pro is a PRIVATE repo (MediaTek blobs may not be published), produced by
# aosp/tools/03_extract_blobs.sh + extract-files.sh.
$(call inherit-product-if-exists, vendor/qin/f22pro/f22pro-vendor.mk)

# --- FutureOS workstreams (aosp/platform-core, security-privacy, ui-a11y-l10n, updates-dev-docs) ---
$(call inherit-product, $(DEVICE_PATH)/platform_core.mk)
$(call inherit-product, device/futureos/qin/futureos_security.mk)
$(call inherit-product, vendor/futureos/config/futureos.mk)
