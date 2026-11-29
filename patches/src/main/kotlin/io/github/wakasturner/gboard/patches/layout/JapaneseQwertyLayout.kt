package io.github.wakasturner.gboard.patches.layout

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.xml.XmlElement

/*
 * How Gboard builds a keyboard, as far as these edits need it:
 *
 * - A keyboard XML (res/xml) picks a grid layout (res/layout) for each mode with
 *   <if>/<else_if>/<else> branches, such as <else><view type="body" layout="@layout/grid"/></else>.
 * - The grid includes a rows layout: one LinearLayout per row, each holding SoftKeyView slots
 *   with a layout_weight. The slots of a row share its width by weight.
 * - Key definitions (softkeys) are bound to slots by <key_mapping><mapping key_id view_id/>.
 *   A mapping to a slot the grid does not have is ignored.
 *
 * The Japanese QWERTY middle row has 10 slots: a s d f g h j k l ー. The English one has 9,
 * with the a and l slots 1.5 keys wide while their keycap stays 1 key wide, so the letters sit
 * half a key in from each edge. The rows layout of the Japanese grid is shared with dozens of
 * other keyboards, so it is never edited: the Japanese grid gets its own copy instead.
 */

internal const val SOFT_KEY_VIEW = "com.google.android.libraries.inputmethod.widgets.SoftKeyView"

private fun XmlElement.viewId() = attribute("android:id")

private fun XmlElement.softKeyViews() = children.filter { it.tag == SOFT_KEY_VIEW }

private fun XmlElement.weight() =
    attribute("android:layout_weight")?.toFloatOrNull() ?: 0f

private fun fail(message: String): Nothing = throw PatchException(message)

/** The row of a rows layout holding the slot [slotId]. */
internal fun XmlElement.rowWithSlot(slotId: String): XmlElement {
    val rows = children.filter { row -> row.softKeyViews().any { it.viewId() == slotId } }
    return rows.singleOrNull() ?: fail("Expected one row with slot $slotId, found ${rows.size}")
}

private fun XmlElement.replaceWithCopyOf(source: XmlElement): XmlElement {
    val parent = parent ?: fail("<$tag> has no parent")
    val copy = parent.insertCopy(index, source)
    remove()
    return copy
}

/**
 * A wide English edge slot draws its keycap with a FrameLayout inside a wider touch area, styled
 * as the English letter keys plus `duplicateParentState`. This gives the keycap the style of the
 * Japanese letter keys [letterStyle] instead, so a and l look like their Japanese neighbours even
 * where the two keyboards style their keys differently (in 18.5.4, the number row layouts do).
 */
private fun XmlElement.useKeycapStyle(letterStyle: String) {
    val frames = elements("FrameLayout").toList()
    val keycap = frames.singleOrNull() ?: fail("Expected one keycap in the English edge slot, found ${frames.size}")
    keycap.setAttribute("style", letterStyle)
    keycap.setAttribute("android:duplicateParentState", "true")
}

/**
 * Replaces the `<include layout="[rowsRef]">` of [grid] with a copy of [rows], so the grid has
 * rows of its own that can be changed without changing any other layout that includes [rows].
 * Attributes the include sets besides `layout` override those of the copy, as they would have.
 *
 * @return The copy, now part of [grid].
 */
internal fun inlineRows(grid: XmlElement, rowsRef: String, rows: XmlElement): XmlElement {
    val includes = grid.elements("include").filter { it.attribute("layout") == rowsRef }.toList()
    val include = includes.singleOrNull()
        ?: fail("Expected one <include layout=\"$rowsRef\"> in the grid, found ${includes.size}")
    val parent = include.parent ?: fail("The rows include has no parent")

    val copy = parent.insertCopy(include.index, rows)
    include.attributeNames.filter { it != "layout" }.forEach { name ->
        copy.setAttribute(name, include.attribute(name)!!)
    }
    include.remove()
    return copy
}

/** Slots of the middle row, by view id. */
internal data class MiddleRowSlots(
    /** The slot of a, the first key. */
    val first: String,
    /** The slot of l, the last key on the English keyboard. */
    val last: String,
    /** The slot of ー, after l on the Japanese keyboard. */
    val choonpu: String,
)

/**
 * Rebuilds the middle row of [rows] the way [englishRows] builds it: removes the ー slot, and
 * replaces the a and l slots with copies of the English ones. Checks before changing anything
 * that both rows have the expected slots, and afterwards that the row has the same total weight
 * as the top row, so every key lines up with English.
 */
internal fun centerMiddleRow(rows: XmlElement, englishRows: XmlElement, slots: MiddleRowSlots) {
    val row = rows.rowWithSlot(slots.choonpu)
    val keys = row.softKeyViews()
    val keyIds = keys.map { it.viewId() }
    if (keys.size != 10 || keyIds.first() != slots.first || keyIds[8] != slots.last || keyIds[9] != slots.choonpu) {
        fail("Unexpected Japanese middle row: $keyIds")
    }

    val englishRow = englishRows.rowWithSlot(slots.first)
    val englishKeys = englishRow.softKeyViews()
    val englishIds = englishKeys.map { it.viewId() }
    if (englishKeys.size != 9 || englishIds.first() != slots.first || englishIds.last() != slots.last) {
        fail("Unexpected English middle row: $englishIds")
    }
    if (englishKeys.first().weight() <= keys.first().weight()) {
        fail("The English a slot is not wider than the Japanese one; the layouts changed")
    }

    val letterStyle = keys.first().attribute("style") ?: fail("The Japanese a slot has no style")
    keys.first().replaceWithCopyOf(englishKeys.first()).useKeycapStyle(letterStyle)
    keys[8].replaceWithCopyOf(englishKeys.last()).useKeycapStyle(letterStyle)
    keys[9].remove()

    val topRow = rows.children.firstOrNull { it.softKeyViews().isNotEmpty() }
        ?: fail("The rows layout has no rows")
    val topWeight = topRow.children.sumOf { it.weight().toDouble() }
    val middleWeight = row.children.sumOf { it.weight().toDouble() }
    if (topRow === row || topWeight != middleWeight) {
        fail("The middle row weighs $middleWeight but the top row $topWeight; keys would not line up")
    }
}

/**
 * Gives the slot [slotId] the style of the key next to it, so a character key placed there looks
 * like the other letter keys instead of like a shift key.
 */
internal fun styleSlotLikeNeighbour(rows: XmlElement, slotId: String) {
    val row = rows.rowWithSlot(slotId)
    val keys = row.softKeyViews()
    val slot = keys.first { it.viewId() == slotId }
    val neighbour = keys.getOrNull(slot.let(keys::indexOf) + 1) ?: fail("Slot $slotId has no neighbour")
    val style = neighbour.attribute("style") ?: fail("The key next to $slotId has no style")
    slot.setAttribute("style", style)
}

/**
 * In [keyboard], binds the key [keyId] to the slot [slotId] in the mode that uses the grid
 * [gridRef], instead of what `<include href="[mappingRef]">` binds there.
 *
 * The include is replaced by a copy of the branches that pick the grid for each mode: every
 * other mode includes [mappingRef] as before, and the mode of [gridRef] gets the new mapping.
 * [mappingRef] itself is shared with other keyboards and is not changed.
 */
internal fun rebindSlotInGridMode(
    keyboard: XmlElement,
    gridRef: String,
    mappingRef: String,
    keyId: String,
    slotId: String,
) {
    val gridViews = keyboard.elements("view").filter { it.attribute("layout") == gridRef }.toList()
    val gridView = gridViews.singleOrNull()
        ?: fail("Expected one <view layout=\"$gridRef\">, found ${gridViews.size}")
    val gridBranch = gridView.parent ?: fail("The grid view has no parent")
    if (gridBranch.tag != "else") fail("The grid is picked by <${gridBranch.tag}>, expected <else>")
    val branchParent = gridBranch.parent ?: fail("The grid branch has no parent")

    val siblings = branchParent.children
    val otherBranches = ArrayDeque<XmlElement>()
    var i = gridBranch.index - 1
    while (i >= 0 && siblings[i].tag == "else_if") otherBranches.addFirst(siblings[i--])
    if (i < 0 || siblings[i].tag != "if") fail("The grid branches do not start with <if>")
    otherBranches.addFirst(siblings[i])

    val includes = keyboard.elements("include").filter { it.attribute("href") == mappingRef }.toList()
    val include = includes.singleOrNull()
        ?: fail("Expected one <include href=\"$mappingRef\">, found ${includes.size}")
    val parent = include.parent ?: fail("The mapping include has no parent")

    var index = include.index
    otherBranches.forEach { branch ->
        parent.insertChild(index++, branch.tag) {
            copyAttributesFrom(branch)
            appendCopy(include)
        }
    }
    parent.insertChild(index, "else") {
        appendChild("key_mapping") {
            appendChild("mapping") {
                setAttribute("key_id", keyId)
                setAttribute("view_id", slotId)
            }
        }
    }
    include.remove()
}

/** Checks that [keyId] in [softkeys] is Gboard's own ー key, which these edits move. */
internal fun requireChoonpuKey(softkeys: XmlElement, keyId: String) {
    val keys = softkeys.elements("softkey").filter { it.attribute("id") == keyId }.toList()
    val key = keys.singleOrNull() ?: fail("Expected one softkey $keyId, found ${keys.size}")
    if (key.attribute("label") != "ー" || key.attribute("press_data") != "-") {
        fail("Softkey $keyId is not the ー key: label=${key.attribute("label")} press_data=${key.attribute("press_data")}")
    }
}
