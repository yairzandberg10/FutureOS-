# FutureOS product for the Qin F22 Pro on LineageOS 19.1 (Android 12L).
$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)
$(call inherit-product, vendor/lineage/config/common_full_phone.mk)

$(call inherit-product, device/qin/f22pro/device.mk)

PRODUCT_NAME := lineage_f22pro
PRODUCT_DEVICE := f22pro
PRODUCT_BRAND := FutureOS
PRODUCT_MANUFACTURER := Qin

# TODO(M0): copy ro.product.vendor.model / ro.product.vendor.device from the stock vendor
# build.prop (00_device_info.sh). The vendor partition stays stock, and Israeli carriers may
# whitelist IMS by model, so the vendor-side model must not change (aosp-port-plan risk 1).
PRODUCT_MODEL := F22 Pro
