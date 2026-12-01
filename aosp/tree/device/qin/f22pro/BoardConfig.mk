# FutureOS - Qin F22 Pro BoardConfig (MT6768 / Helio G85 family).
# TODO(M0) = value must come from the dump (aosp/tools 00/02/03) before the first build.

DEVICE_PATH := device/qin/f22pro

# --- Architecture: 2x Cortex-A75 + 6x Cortex-A55 ---
TARGET_ARCH := arm64
TARGET_ARCH_VARIANT := armv8-2a
TARGET_CPU_ABI := arm64-v8a
TARGET_CPU_VARIANT := generic
TARGET_CPU_VARIANT_RUNTIME := cortex-a75
TARGET_2ND_ARCH := arm
TARGET_2ND_ARCH_VARIANT := armv8-2a
TARGET_2ND_CPU_ABI := armeabi-v7a
TARGET_2ND_CPU_ABI2 := armeabi
TARGET_2ND_CPU_VARIANT := generic
TARGET_2ND_CPU_VARIANT_RUNTIME := cortex-a55

TARGET_BOARD_PLATFORM := mt6768
TARGET_BOOTLOADER_BOARD_NAME := mt6768
TARGET_NO_BOOTLOADER := true

# --- Kernel: prebuilt from the stock boot.img until Duoqin sends the GPL source (plan 1b) ---
BOARD_BOOT_HEADER_VERSION := 2
BOARD_KERNEL_BASE := 0x40000000            # TODO(M0): unpack_bootimg on boot_a
BOARD_KERNEL_PAGESIZE := 2048              # TODO(M0)
BOARD_KERNEL_OFFSET := 0x00008000          # TODO(M0)
BOARD_RAMDISK_OFFSET := 0x11b00000         # TODO(M0)
BOARD_KERNEL_TAGS_OFFSET := 0x07880000     # TODO(M0)
BOARD_DTB_OFFSET := 0x07880000             # TODO(M0)
BOARD_KERNEL_CMDLINE := bootopt=64S3,32N2,64N2   # TODO(M0): copy from the stock header
BOARD_MKBOOTIMG_ARGS += --header_version $(BOARD_BOOT_HEADER_VERSION)
BOARD_MKBOOTIMG_ARGS += --kernel_offset $(BOARD_KERNEL_OFFSET) --ramdisk_offset $(BOARD_RAMDISK_OFFSET)
BOARD_MKBOOTIMG_ARGS += --tags_offset $(BOARD_KERNEL_TAGS_OFFSET) --dtb_offset $(BOARD_DTB_OFFSET)
TARGET_PREBUILT_KERNEL := $(DEVICE_PATH)-kernel/Image.gz
BOARD_PREBUILT_DTBIMAGE_DIR := $(DEVICE_PATH)-kernel/dtb
BOARD_INCLUDE_DTB_IN_BOOTIMG := true
BOARD_PREBUILT_DTBOIMAGE := $(DEVICE_PATH)-kernel/dtbo.img
TARGET_KERNEL_ARCH := arm64

# --- Partitions: A/B, dynamic, Virtual A/B ---
AB_OTA_UPDATER := true
BOARD_USES_RECOVERY_AS_BOOT := true        # recovery lives in boot_a (header v2, with fastbootd)
TARGET_NO_RECOVERY := true
BOARD_BOOTIMAGE_PARTITION_SIZE := 33554432 # TODO(M0): blockdev --getsize64 boot_a
BOARD_DTBOIMG_PARTITION_SIZE := 8388608    # TODO(M0)
BOARD_SUPER_PARTITION_SIZE := 8589934592   # TODO(M0): exact size of super ("about 8GB")
BOARD_SUPER_PARTITION_GROUPS := futureos_dynamic_partitions
BOARD_FUTUREOS_DYNAMIC_PARTITIONS_SIZE := 8585740288   # super - 4MB
BOARD_FUTUREOS_DYNAMIC_PARTITIONS_PARTITION_LIST := system system_ext product vendor
BOARD_SYSTEMIMAGE_FILE_SYSTEM_TYPE := ext4
BOARD_SYSTEM_EXTIMAGE_FILE_SYSTEM_TYPE := ext4
BOARD_PRODUCTIMAGE_FILE_SYSTEM_TYPE := ext4
TARGET_COPY_OUT_SYSTEM_EXT := system_ext
TARGET_COPY_OUT_PRODUCT := product
TARGET_COPY_OUT_VENDOR := vendor
BOARD_USERDATAIMAGE_FILE_SYSTEM_TYPE := f2fs   # TODO(M0): stock fstab

# vendor stays exactly the stock image: keypad, panel, camera, modem and IMS/VoLTE keep working.
BOARD_PREBUILT_VENDORIMAGE := vendor/qin/f22pro/images/vendor.img
BOARD_VENDORIMAGE_FILE_SYSTEM_TYPE := ext4     # TODO(M0): ext4 or erofs
AB_OTA_PARTITIONS += boot dtbo system system_ext product vendor vbmeta vbmeta_system

# --- Treble: the stock vendor is VNDK 31 ---
BOARD_VNDK_VERSION := current
PRODUCT_TARGET_VNDK_VERSION := 31
# TODO(M0): DEVICE_MANIFEST_FILE for system-side HALs, once 03_extract_blobs.sh lists them.

# Verified boot (AVB, vbmeta_system, rollback index) is set in BoardConfigUpdates.mk below.

# --- SELinux: enforcing always (security item 365) ---
BOARD_SEPOLICY_VERS := $(PLATFORM_SDK_VERSION).0

# --- FutureOS workstreams ---
include $(DEVICE_PATH)/BoardConfigPlatformCore.mk
include vendor/futureos/config/BoardConfigUpdates.mk
-include device/futureos/qin/BoardConfigSecurity.mk
-include vendor/qin/f22pro/BoardConfigVendor.mk
