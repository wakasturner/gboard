package io.github.wakasturner.gboard.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    const val GBOARD_PACKAGE_NAME = "com.google.android.inputmethod.latin"

    /** The only Gboard build these patches were developed and tested against. */
    const val GBOARD_TARGET_VERSION = "18.5.4.993608717-release-arm64-v8a"

    val COMPATIBILITY_GBOARD = Compatibility(
        name = "Gboard",
        packageName = GBOARD_PACKAGE_NAME,
        // APKMirror ships this build as a single APK.
        apkFileType = ApkFileType.APK,
        appIconColor = 0x1A73E8,
        // SHA-256 of Google's Gboard signing certificates, read from the APK's v2/v3 and v3.1
        // signing blocks. Morphe Manager refuses an original APK not signed by one of these.
        signatures = setOf(
            "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83",
            "7ce83c1b71f3d572fed04c8d40c5cb10ff75e6d87d9df6fbd53f0468c2905053",
        ),
        targets = listOf(
            AppTarget(version = GBOARD_TARGET_VERSION),
        ),
    )
}
