package io.github.wakasturner.gboard.patches.layout

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.readXml
import app.morphe.patcher.xml.ResourceXml
import app.morphe.patcher.xml.XmlElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun xml(text: String): ResourceXml = readXml(text.trimIndent().byteInputStream())

private const val KEY = SOFT_KEY_VIEW
private const val NS = """xmlns:android="http://schemas.android.com/apk/res/android""""

private fun key(id: String, weight: Int = 100, style: String = "@style/letter") =
    """<$KEY android:id="@id/$id" android:layout_weight="$weight.0" style="$style"/>"""

private fun wideKey(id: String) =
    """<$KEY android:id="@id/$id" android:layout_weight="150.0" style="@style/edge">
         <LinearLayout android:weightSum="150.0"><FrameLayout android:id="@id/keycap" android:layout_weight="100.0" style="@style/en_keycap"/></LinearLayout>
       </$KEY>"""

private const val SPACE = """<Space android:layout_weight="300.0"/>"""

/** Like the Japanese rows: 10 + 10 + shift, 7 letters, delete. */
private val japaneseRowsXml = """
    <LinearLayout $NS>
      <LinearLayout>${(0..4).joinToString("") { key("q$it") }}$SPACE${(5..9).joinToString("") { key("q$it") }}</LinearLayout>
      <LinearLayout>${key("a")}${key("s")}${key("d")}${key("f")}${key("g")}$SPACE${key("h")}${key("j")}${key("k")}${key("l")}${key("choonpu")}</LinearLayout>
      <LinearLayout>${key("shift", 150, "@style/shift")}${key("z")}${key("x")}${key("c")}${key("v")}$SPACE${key("b")}${key("n")}${key("m")}${key("delete", 150, "@style/shift")}</LinearLayout>
    </LinearLayout>
"""

/** Like the English rows: the middle row has 9 slots, a and l 1.5 keys wide. */
private val englishRowsXml = """
    <LinearLayout $NS>
      <LinearLayout>${(0..4).joinToString("") { key("q$it") }}$SPACE${(5..9).joinToString("") { key("q$it") }}</LinearLayout>
      <LinearLayout>${wideKey("a")}${key("s")}${key("d")}${key("f")}${key("g")}$SPACE${key("h")}${key("j")}${key("k")}${wideKey("l")}</LinearLayout>
      <LinearLayout>${key("shift", 150, "@style/shift")}${key("z")}$SPACE${key("delete", 150, "@style/shift")}</LinearLayout>
    </LinearLayout>
"""

private val gridXml = """
    <SoftKeyboardView $NS>
      <LinearLayout>
        <include layout="@layout/shared_rows"/>
        <include layout="@layout/bottom_bar"/>
      </LinearLayout>
    </SoftKeyboardView>
"""

private val slots = MiddleRowSlots(first = "@id/a", last = "@id/l", choonpu = "@id/choonpu")

private fun XmlElement.ids(): List<String?> = children.map { it.attribute("android:id") }

class JapaneseQwertyLayoutTest {
    @Test
    fun `inlining puts a copy of the rows in the grid and leaves the shared rows alone`() {
        val grid = xml(gridXml)
        val rows = xml(japaneseRowsXml)

        val copy = inlineRows(grid.root, "@layout/shared_rows", rows.root)

        assertEquals(listOf("LinearLayout", "include"), grid.root.children.single().children.map { it.tag })
        assertEquals(copy, grid.root.children.single().children.first())
        copy.rowWithSlot("@id/choonpu").children.last().remove()
        assertEquals(11, rows.root.rowWithSlot("@id/choonpu").children.size, "the shared rows changed")
    }

    @Test
    fun `inlining fails when the grid does not include the rows`() {
        assertFailsWith<PatchException> {
            inlineRows(xml(gridXml).root, "@layout/other_rows", xml(japaneseRowsXml).root)
        }
    }

    @Test
    fun `middle row is rebuilt like English`() {
        val rows = xml(japaneseRowsXml)
        val english = xml(englishRowsXml)

        centerMiddleRow(rows.root, english.root, slots)

        val middle = rows.root.rowWithSlot("@id/a")
        assertEquals(english.root.rowWithSlot("@id/a").ids(), middle.ids())
        val a = middle.children.first()
        assertEquals("150.0", a.attribute("android:layout_weight"))
        assertEquals("@style/edge", a.attribute("style"))
        val keycap = a.children.single().children.single()
        assertEquals("@id/keycap", keycap.attribute("android:id"))
        assertEquals("@style/letter", keycap.attribute("style"), "a keeps the Japanese key look")
        assertEquals("true", keycap.attribute("android:duplicateParentState"))
        assertEquals("@style/letter", middle.children.last().children.single().children.single().attribute("style"))
        assertEquals("@style/en_keycap", english.root.rowWithSlot("@id/a").children.first().elements("FrameLayout").single().attribute("style"), "English rows changed")
        assertTrue(rows.root.elements(KEY).none { it.attribute("android:id") == "@id/choonpu" })
    }

    @Test
    fun `rows that start with a number row include are rebuilt the same way`() {
        val withNumberRow = { text: String ->
            xml(text.replaceFirst("<LinearLayout $NS>", "<LinearLayout $NS><include layout=\"@layout/number_row\"/>"))
        }
        val rows = withNumberRow(japaneseRowsXml)
        val english = withNumberRow(englishRowsXml)

        centerMiddleRow(rows.root, english.root, slots)

        assertEquals("include", rows.root.children.first().tag)
        assertEquals(english.root.rowWithSlot("@id/a").ids(), rows.root.rowWithSlot("@id/a").ids())
    }

    @Test
    fun `top and bottom rows are not changed`() {
        val rows = xml(japaneseRowsXml)
        val before = rows.root.children.map { it.ids() }

        centerMiddleRow(rows.root, xml(englishRowsXml).root, slots)

        val after = rows.root.children.map { it.ids() }
        assertEquals(before.first(), after.first())
        assertEquals(before.last(), after.last())
    }

    @Test
    fun `an unexpected Japanese middle row is refused before anything changes`() {
        val rows = xml(japaneseRowsXml)
        rows.root.rowWithSlot("@id/choonpu").children.first { it.attribute("android:id") == "@id/s" }.remove()

        assertFailsWith<PatchException> { centerMiddleRow(rows.root, xml(englishRowsXml).root, slots) }
        assertEquals("@id/a", rows.root.rowWithSlot("@id/choonpu").children.first().attribute("android:id"))
    }

    @Test
    fun `an English middle row without wide edge slots is refused`() {
        assertFailsWith<PatchException> {
            centerMiddleRow(xml(japaneseRowsXml).root, xml(japaneseRowsXml.replace(key("choonpu"), "")).root, slots)
        }
    }

    @Test
    fun `the shift slot gets the style of the letter next to it`() {
        val rows = xml(japaneseRowsXml)

        styleSlotLikeNeighbour(rows.root, "@id/shift")

        val shift = rows.root.elements(KEY).first { it.attribute("android:id") == "@id/shift" }
        assertEquals("@style/letter", shift.attribute("style"))
        assertEquals("150.0", shift.attribute("android:layout_weight"))
    }

    private val keyboardXml = """
        <framework>
          <keyboard>
            <view type="header" layout="@layout/header"/>
            <if enable_pk_simulator="true"><view type="body" layout="@layout/pk_grid"/></if>
            <else_if device="tablet" keyboard_mode="normal"><view type="body" layout="@layout/tablet_grid"/></else_if>
            <else_if keyboard_mode="split">
              <if split_with_duplicate_keys="true"><view type="body" layout="@layout/split_a"/></if>
              <else><view type="body" layout="@layout/split_b"/></else>
            </else_if>
            <else><view type="body" layout="@layout/phone_grid"/></else>
            <view type="body">
              <include href="@xml/letter_mapping"/>
              <include href="@xml/shift_mapping"/>
              <include href="@xml/other_mapping"/>
            </view>
          </keyboard>
        </framework>
    """

    @Test
    fun `the key is bound to the slot only in the phone grid mode`() {
        val keyboard = xml(keyboardXml)

        rebindSlotInGridMode(keyboard.root, "@layout/phone_grid", "@xml/shift_mapping", "@id/choonpu_key", "@id/shift")

        val body = keyboard.root.elements("view").last()
        assertEquals(listOf("include", "if", "else_if", "else_if", "else", "include"), body.children.map { it.tag })
        val (pk, tablet, split) = body.children.subList(1, 4)
        assertEquals("true", pk.attribute("enable_pk_simulator"))
        assertEquals("tablet", tablet.attribute("device"))
        assertEquals("split", split.attribute("keyboard_mode"))
        listOf(pk, tablet, split).forEach { branch ->
            assertEquals("@xml/shift_mapping", branch.children.single().attribute("href"))
        }
        val mapping = body.children[4].children.single().children.single()
        assertEquals("mapping", mapping.tag)
        assertEquals("@id/choonpu_key", mapping.attribute("key_id"))
        assertEquals("@id/shift", mapping.attribute("view_id"))
    }

    @Test
    fun `rebinding fails when the shift mapping is not included`() {
        assertFailsWith<PatchException> {
            rebindSlotInGridMode(xml(keyboardXml).root, "@layout/phone_grid", "@xml/missing", "@id/k", "@id/shift")
        }
    }

    @Test
    fun `rebinding fails when the phone grid is not the last branch`() {
        val keyboard = xml(keyboardXml.replace("<else><view type=\"body\" layout=\"@layout/phone_grid\"/></else>", ""))
        assertFailsWith<PatchException> {
            rebindSlotInGridMode(keyboard.root, "@layout/tablet_grid", "@xml/shift_mapping", "@id/k", "@id/shift")
        }
    }

    @Test
    fun `the choonpu key is recognised and anything else refused`() {
        val softkeys = xml(
            """
            <framework><softkeys><softkey_list template_id="@id/template">
              <softkey id="@id/l_key" label="l" press_data="l"/>
              <softkey id="@id/choonpu_key" keycode_normal="MINUS" label="ー" press_data="-"/>
            </softkey_list></softkeys></framework>
            """,
        )

        requireChoonpuKey(softkeys.root, "@id/choonpu_key")
        assertFailsWith<PatchException> { requireChoonpuKey(softkeys.root, "@id/l_key") }
        assertFailsWith<PatchException> { requireChoonpuKey(softkeys.root, "@id/missing") }
        assertNull(softkeys.root.elements("softkey").firstOrNull { it.attribute("label") == "ー" }?.attribute("style"))
    }
}
