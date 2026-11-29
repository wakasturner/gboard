package io.github.wakasturner.gboard.patches.packagename

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.stringOption
import io.github.wakasturner.gboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import io.github.wakasturner.gboard.patches.shared.Constants.GBOARD_PACKAGE_NAME
import io.github.wakasturner.gboard.patches.signature.signatureCheckBypassPatch

internal const val DEFAULT_PACKAGE_NAME = "wakasturner.com.google.android.inputmethod.latin"
internal const val DEFAULT_APP_NAME = "Gboard JP"

@Suppress("unused")
val packageRenamePatch = patch(
    name = "Package Rename",
    description = "Renames the app so it installs next to the official Gboard, " +
        "and gives it its own name in the keyboard list.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    dependsOn(signatureCheckBypassPatch)

    val packageName by stringOption(
        key = "packageName",
        default = DEFAULT_PACKAGE_NAME,
        title = "Package name",
        description = "Must differ from the official $GBOARD_PACKAGE_NAME.",
        required = true,
    ) { isValidPackageName(it) && it != GBOARD_PACKAGE_NAME }

    val appName by stringOption(
        key = "appName",
        default = DEFAULT_APP_NAME,
        title = "App name",
        description = "The name shown in the launcher and the list of keyboards.",
        required = true,
    ) { !it.isNullOrBlank() && it.length <= 40 && it.first() !in "@?" }

    execute {
        val newPackage = packageName!!

        resourceXml("AndroidManifest.xml").use { manifest ->
            renameManifestPackage(manifest.root, GBOARD_PACKAGE_NAME, newPackage)

            val application = manifest.root.children("application").singleOrNull()
                ?: throw PatchException("Expected one <application> in the manifest")
            application.setAttribute("android:label", appName!!)
        }

        // No resource XML names the package: the settings screens open their pages as fragments,
        // and their few intents target other apps or leave the package empty.
    }
}
