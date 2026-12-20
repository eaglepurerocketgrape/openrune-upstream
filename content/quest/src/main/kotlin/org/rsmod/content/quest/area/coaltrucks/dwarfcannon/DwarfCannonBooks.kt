package org.rsmod.content.quest.area.coaltrucks.dwarfcannon

import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.enums.EnumTypeMap
import org.rsmod.api.enums.DwarfCannonEnums.dwarf_cannon_manual_pages
import org.rsmod.api.enums.DwarfCannonEnums.dwarf_cannon_notes_pages
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpHeld1
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.MANUAL
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.NOTES
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class DwarfCannonBooks : PluginScript() {
    override fun ScriptContext.startup() {
        val notes = loadPages(dwarf_cannon_notes_pages, 2)
        val manual = loadPages(dwarf_cannon_manual_pages, 6)
        onOpHeld1(NOTES) { read("Nulodion's Notes", notes) }
        onOpHeld1(MANUAL) { read("Dwarf Multicannon Manual", manual) }
    }

    private fun loadPages(pages: EnumTypeMap<Int, String>, count: Int): List<List<String>> =
        (1..count).map { checkNotNull(pages.getOrNull(it)).split("<br>") }

    // UNVERIFIED: Page layout and transitions (wiki transcript).
    private suspend fun ProtectedAccess.read(title: String, pages: List<List<String>>) {
        var spread = 0
        while (true) {
            openSpread(title, pages, spread)
            val turned = when (pauseButton().component) {
                PAGE_LEFT -> spread - 2
                PAGE_RIGHT -> spread + 2
                else -> return
            }
            if (turned in pages.indices) spread = turned
        }
    }

    private fun ProtectedAccess.openSpread(title: String, pages: List<List<String>>, spread: Int) {
        ifOpenMainModal("interface.book")
        player.runClientScript(
            BOOK_INIT,
            RSCM.getRSCM("component.book:close_button"),
            RSCM.getRSCM("component.book:close_graphic"),
            RSCM.getRSCM(PAGE_LEFT),
            RSCM.getRSCM("component.book:page_left_graphic"),
            RSCM.getRSCM(PAGE_RIGHT),
            RSCM.getRSCM("component.book:page_right_graphic"),
        )
        ifSetText("component.book:title", title)
        ifSetEvents(PAGE_LEFT, -1..-1, IfEvent.PauseButton)
        ifSetEvents(PAGE_RIGHT, -1..-1, IfEvent.PauseButton)
        val left = pages[spread]
        val right = pages[spread + 1]
        for (index in LEFT_LINES.indices) {
            ifSetText(LEFT_LINES[index], left.getOrElse(index) { "" })
            ifSetText(RIGHT_LINES[index], right.getOrElse(index) { "" })
        }
        ifSetText("component.book:page_left_number", (spread + 1).toString())
        ifSetText("component.book:page_right_number", (spread + 2).toString())
        ifSetHide(PAGE_LEFT, spread == 0)
        ifSetHide(PAGE_RIGHT, spread + 2 == pages.size)
    }

    private companion object {
        val BOOK_INIT = "clientscript.[clientscript,book_init]".asRSCM(RSCMType.CLIENTSCRIPT)
        const val PAGE_LEFT = "component.book:page_left_button"
        const val PAGE_RIGHT = "component.book:page_right_button"
        val LEFT_LINES = listOf(
            "component.book:page_left_text_1",
            "component.book:page_left_text_2",
            "component.book:page_left_text_3",
            "component.book:page_left_text_4",
            "component.book:page_left_text_5",
            "component.book:page_left_text_6",
            "component.book:page_left_text_7",
            "component.book:page_left_text_8",
            "component.book:page_left_text_9",
            "component.book:page_left_text_10",
            "component.book:page_left_text_11",
            "component.book:page_left_text_12",
            "component.book:page_left_text_13",
            "component.book:page_left_text_14",
            "component.book:page_left_text_15",
        )
        val RIGHT_LINES = listOf(
            "component.book:page_right_text_1",
            "component.book:page_right_text_2",
            "component.book:page_right_text_3",
            "component.book:page_right_text_4",
            "component.book:page_right_text_5",
            "component.book:page_right_text_6",
            "component.book:page_right_text_7",
            "component.book:page_right_text_8",
            "component.book:page_right_text_9",
            "component.book:page_right_text_10",
            "component.book:page_right_text_11",
            "component.book:page_right_text_12",
            "component.book:page_right_text_13",
            "component.book:page_right_text_14",
            "component.book:page_right_text_15",
        )
    }
}
