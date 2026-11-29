package io.github.wakasturner.gboard.patches.layout

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import io.github.wakasturner.gboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import io.github.wakasturner.gboard.patches.signature.signatureCheckBypassPatch

/**
 * The resources of Gboard 18.5.4 these edits read and change. Most of Gboard's resource names
 * are obfuscated, so the patcher names them by resource id (`xml_0x…`, `id_0x…`); key slots
 * keep real names (`C01`, `key_pos_shift`). Ids change with every Gboard version.
 *
 * Only the files marked "changed" are written. All of them belong to the Japanese QWERTY
 * keyboard alone; the shared ones are only read.
 */
private object Gboard {
    /** Japanese QWERTY keyboard: picks the grid for each mode and binds keys. Changed. */
    const val JAPANESE_KEYBOARD = "res/xml/xml_0x7f1706ed.xml"

    /** Japanese QWERTY grid for phones in normal mode. Changed. */
    const val JAPANESE_GRID = "res/layout/layout_0x7f0e02c7.xml"
    const val JAPANESE_GRID_REF = "@layout/layout_0x7f0e02c7"

    /** Letter rows the Japanese grid includes; shared with other keyboards. Read only. */
    const val JAPANESE_ROWS = "res/layout/layout_0x7f0e02c8.xml"
    const val JAPANESE_ROWS_REF = "@layout/layout_0x7f0e02c8"

    /** Letter rows of the English QWERTY grid. Read only. */
    const val ENGLISH_ROWS = "res/layout/layout_0x7f0e02e8.xml"

    /** Japanese romaji key definitions, holding the ー key. Read only. */
    const val JAPANESE_SOFTKEYS = "res/xml/xml_0x7f17104c.xml"

    /** Binds the shift key to the shift slot; shared with English. Not changed. */
    const val SHIFT_MAPPING_REF = "@xml/xml_0x7f170c40"

    const val CHOONPU_KEY = "@id/id_0x7f0b158c"
    const val SLOT_A = "@id/C01"
    const val SLOT_L = "@id/C09"
    const val SLOT_CHOONPU = "@id/C10"
    const val SLOT_SHIFT = "@id/key_pos_shift"
}

@Suppress("unused")
val japaneseQwertyLayoutPatch = patch(
    name = "Japanese QWERTY ー to Shift Position",
    description = "Lines up the Japanese romaji QWERTY keys with English QWERTY: removes ー from " +
        "the middle row, centres the row like English, and puts the same ー key where the left " +
        "shift key was. Phone layout only; English and all other keyboards are unchanged.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    dependsOn(signatureCheckBypassPatch)

    execute {
        resourceXml(Gboard.JAPANESE_SOFTKEYS).use { softkeys ->
            requireChoonpuKey(softkeys.root, Gboard.CHOONPU_KEY)
        }

        resourceXml(Gboard.JAPANESE_ROWS).use { japaneseRows ->
            resourceXml(Gboard.ENGLISH_ROWS).use { englishRows ->
                resourceXml(Gboard.JAPANESE_GRID).use { grid ->
                    val rows = inlineRows(grid.root, Gboard.JAPANESE_ROWS_REF, japaneseRows.root)
                    centerMiddleRow(
                        rows,
                        englishRows.root,
                        MiddleRowSlots(first = Gboard.SLOT_A, last = Gboard.SLOT_L, choonpu = Gboard.SLOT_CHOONPU),
                    )
                    styleSlotLikeNeighbour(rows, Gboard.SLOT_SHIFT)
                }
            }
        }

        resourceXml(Gboard.JAPANESE_KEYBOARD).use { keyboard ->
            rebindSlotInGridMode(
                keyboard.root,
                gridRef = Gboard.JAPANESE_GRID_REF,
                mappingRef = Gboard.SHIFT_MAPPING_REF,
                keyId = Gboard.CHOONPU_KEY,
                slotId = Gboard.SLOT_SHIFT,
            )
        }
    }
}
