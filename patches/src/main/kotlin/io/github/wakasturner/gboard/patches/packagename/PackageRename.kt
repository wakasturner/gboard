package io.github.wakasturner.gboard.patches.packagename

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.xml.XmlElement

private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

internal fun isValidPackageName(value: String?): Boolean =
    value != null && value.length <= 255 && PACKAGE_NAME_REGEX.matches(value)

/**
 * Manifest elements whose `android:name` is a Java class. Renaming a class name would make
 * Android fail to load the component, so a class inside the app's own package is an error
 * instead of being renamed.
 */
private val COMPONENT_TAGS = setOf(
    "application", "activity", "activity-alias", "service", "receiver", "provider", "instrumentation",
)

/** Matches [packageName] only as a whole name, not as part of a longer identifier. */
private fun packageToken(packageName: String) =
    Regex("(?<![A-Za-z0-9_])" + Regex.escape(packageName) + "(?![A-Za-z0-9_])")

/**
 * Renames the app package [from] to [to] in a manifest: the `package` attribute and every value
 * derived from it, such as provider authorities (`<pkg>.fileprovider`), permissions
 * (`<pkg>.pixelbundle.RECEIVER`) and deep link hosts (`deeplink.<pkg>`). Afterwards no attribute
 * may still name [from].
 *
 * @return The number of attributes changed, the `package` attribute included.
 */
internal fun renameManifestPackage(manifest: XmlElement, from: String, to: String): Int {
    if (!isValidPackageName(to)) throw PatchException("Invalid package name: $to")
    if (to == from) throw PatchException("The new package name is the original one: $to")
    if (manifest.tag != "manifest") throw PatchException("Not a manifest: <${manifest.tag}>")
    val current = manifest.attribute("package")
    if (current != from) {
        throw PatchException("Expected manifest package $from, found $current")
    }

    val token = packageToken(from)
    var changed = 0
    // elements() is the element itself and everything below it.
    manifest.elements().forEach { element ->
        element.attributeNames.forEach { name ->
            val value = element.attribute(name) ?: return@forEach
            if (!token.containsMatchIn(value)) return@forEach
            if (name == "android:name" && element.tag in COMPONENT_TAGS) {
                throw PatchException("Class $value of <${element.tag}> is in the app package; cannot rename it")
            }
            element.setAttribute(name, token.replace(value, Regex.escapeReplacement(to)))
            changed++
        }
    }

    // The new name may contain the old one, as in "prefix.<old>", so look past it.
    val left = manifest.elements().flatMap { element ->
        element.attributeNames.mapNotNull { name ->
            element.attribute(name)
                ?.takeIf { token.containsMatchIn(it.replace(to, "")) }
                ?.let { "<${element.tag}> $name=$it" }
        }
    }.toList()
    if (left.isNotEmpty()) throw PatchException("Still names $from after renaming: $left")
    return changed
}
