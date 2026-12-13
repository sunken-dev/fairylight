package fairylight.sunken.dev.setup

/** Makers whose own battery manager stops background apps beyond Android's settings (dontkillmyapp.com). */
enum class VendorFamily { SAMSUNG, XIAOMI, HUAWEI, OPPO, VIVO, OTHER }

fun vendorFamily(manufacturer: String): VendorFamily = when (manufacturer.lowercase()) {
    "samsung" -> VendorFamily.SAMSUNG
    "xiaomi", "redmi", "poco" -> VendorFamily.XIAOMI
    "huawei", "honor" -> VendorFamily.HUAWEI
    "oppo", "oneplus", "realme" -> VendorFamily.OPPO
    "vivo" -> VendorFamily.VIVO
    else -> VendorFamily.OTHER
}

fun vendorNeedsExtraStep(manufacturer: String): Boolean = vendorFamily(manufacturer) != VendorFamily.OTHER

const val DONT_KILL_MY_APP_URL = "https://dontkillmyapp.com"
