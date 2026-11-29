package io.github.wakasturner.gboard.patches.packagename

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.readXml
import app.morphe.patcher.xml.ResourceXml
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FROM = "com.google.android.inputmethod.latin"
private const val TO = "wakasturner.com.google.android.inputmethod.latin"

private fun xml(text: String): ResourceXml = readXml(text.trimIndent().byteInputStream())

private fun manifest(extra: String = "") = xml(
    """
    <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$FROM">
      <permission android:name="$FROM.pixelbundle.RECEIVER"/>
      <uses-permission android:name="android.permission.INTERNET"/>
      <application android:name="com.google.android.apps.inputmethod.latin.LatinApp" android:label="@string/app">
        <meta-data android:name="com.google.android.gms.phenotype.registration.xml:$FROM"/>
        <service android:name="com.android.inputmethod.latin.LatinIME"/>
        <provider android:name="a.B" android:authorities="$FROM"/>
        <provider android:name="a.C" android:authorities="$FROM.fileprovider"/>
        <activity android:name="a.D"><intent-filter><data android:host="deeplink.$FROM"/></intent-filter></activity>
        <receiver android:name="a.E" android:permission="$FROM.pixelbundle.RECEIVER"/>
        <meta-data android:name="other" android:value="${FROM}x"/>
        $extra
      </application>
    </manifest>
    """,
)

class PackageRenameTest {
    @Test
    fun `every value derived from the package is renamed`() {
        val doc = manifest()

        val changed = renameManifestPackage(doc.root, FROM, TO)

        assertEquals(7, changed)
        val values = (sequenceOf(doc.root) + doc.root.elements())
            .flatMap { e -> e.attributeNames.map { e.attribute(it)!! } }.toList()
        assertEquals(TO, doc.root.attribute("package"))
        assertTrue("$TO.fileprovider" in values)
        assertTrue("deeplink.$TO" in values)
        assertTrue("com.google.android.gms.phenotype.registration.xml:$TO" in values)
        assertTrue("$TO.pixelbundle.RECEIVER" in values)
    }

    @Test
    fun `class names and longer identifiers are left alone`() {
        val doc = manifest()

        renameManifestPackage(doc.root, FROM, TO)

        val application = doc.root.children("application").single()
        assertEquals("com.google.android.apps.inputmethod.latin.LatinApp", application.attribute("android:name"))
        assertEquals("${FROM}x", application.children.first { it.attribute("android:name") == "other" }.attribute("android:value"))
    }

    @Test
    fun `a component class inside the app package is refused`() {
        assertFailsWith<PatchException> {
            renameManifestPackage(manifest("""<service android:name="$FROM.SomeService"/>""").root, FROM, TO)
        }
    }

    @Test
    fun `a manifest of another app is refused`() {
        assertFailsWith<PatchException> { renameManifestPackage(manifest().root, "com.example", TO) }
    }

    @Test
    fun `invalid new package names are refused`() {
        listOf("nodots", "1bad.start", "has space.x", FROM).forEach { name ->
            assertFailsWith<PatchException>(name) { renameManifestPackage(manifest().root, FROM, name) }
        }
        assertFalse(isValidPackageName(null))
        assertTrue(isValidPackageName(TO))
    }
}
