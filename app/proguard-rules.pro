# Project-specific R8 rules. Libraries in use ship their own consumer rules.

# ML Kit (barcode scanning) wires its parts together through a component registry keyed by class.
# Full-mode R8 (AGP 9) optimizes those classes so lookups fail: BarcodeScanning.getClient() crashed
# with a NullPointerException, and keeping only the barcode classes failed at start-up with
# "Unsatisfied dependency ... ExecutorSelector" (both seen on device, 2026-12-15). ML Kit's own
# consumer rules do not prevent this, so its packages are kept whole; nothing else is.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_barcode.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }
