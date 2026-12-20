package org.rsmod.content.quest.area.ardougne.tribaltotem

import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.enums.NamedEnums.tribal_totem_guide_pages
import org.rsmod.api.player.output.runClientScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpHeld1
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class ArdougneGuideBook : PluginScript() {
    private val pages =
        List(6) { index ->
            val page = index + 1
            checkNotNull(tribal_totem_guide_pages[page]) { "Missing Ardougne guide page $page" }
                .lines()
        }

    override fun ScriptContext.startup() {
        onOpHeld1("obj.ardougne_book") { readBook() }
    }

    // UNVERIFIED: Page-turn presentation (existing book scripts).
    private suspend fun ProtectedAccess.readBook() {
        var left = 0
        anim("seq.human_readbook")
        showSpread(left)
        while (true) {
            val input = pauseButton()
            val next = when {
                input.isComponentType(PAGE_LEFT) -> left - 2
                input.isComponentType(PAGE_RIGHT) -> left + 2
                else -> return
            }
            if (next in pages.indices) {
                if (next > left) {
                    anim("seq.human_readbook_turnright")
                    spotanim("spotanim.readbook_spotanim_turnright", height = 92)
                } else {
                    anim("seq.human_readbook_turnleft")
                    spotanim("spotanim.readbook_spotanim_turnleft", height = 92)
                }
                left = next
            }
            showSpread(left)
        }
    }

    private fun ProtectedAccess.showSpread(left: Int) {
        ifOpenMainModal("interface.book")
        player.runClientScript(BOOK_INIT, *BOOK_CONTROLS)
        ifSetEvents(PAGE_LEFT, -1..-1, IfEvent.PauseButton)
        ifSetEvents(PAGE_RIGHT, -1..-1, IfEvent.PauseButton)
        ifSetText("component.book:title", "Tourist Guide to Ardougne")
        ifSetText("component.book:page_left_number", (left + 1).toString())
        ifSetText("component.book:page_right_number", (left + 2).toString())
        writePage(LEFT_LINES, pages[left])
        writePage(RIGHT_LINES, pages[left + 1])
        ifSetHide(PAGE_LEFT, left == 0)
        ifSetHide(PAGE_RIGHT, left + 2 == pages.size)
    }

    private fun ProtectedAccess.writePage(components: List<String>, lines: List<String>) {
        for (index in components.indices) {
            ifSetText(components[index], if (index < lines.size) lines[index] else "")
        }
    }

    private companion object {
        const val PAGE_LEFT = "component.book:page_left_button"
        const val PAGE_RIGHT = "component.book:page_right_button"
        val BOOK_INIT = "clientscript.[clientscript,book_init]".asRSCM(RSCMType.CLIENTSCRIPT)
        val BOOK_CONTROLS = arrayOf(
            "component.book:close_button".asRSCM(RSCMType.COMPONENT),
            "component.book:close_graphic".asRSCM(RSCMType.COMPONENT),
            PAGE_LEFT.asRSCM(RSCMType.COMPONENT),
            "component.book:page_left_graphic".asRSCM(RSCMType.COMPONENT),
            PAGE_RIGHT.asRSCM(RSCMType.COMPONENT),
            "component.book:page_right_graphic".asRSCM(RSCMType.COMPONENT),
        )
        val LEFT_LINES = listOf(
            "component.book:page_left_text_1", "component.book:page_left_text_2",
            "component.book:page_left_text_3", "component.book:page_left_text_4",
            "component.book:page_left_text_5", "component.book:page_left_text_6",
            "component.book:page_left_text_7", "component.book:page_left_text_8",
            "component.book:page_left_text_9", "component.book:page_left_text_10",
            "component.book:page_left_text_11", "component.book:page_left_text_12",
            "component.book:page_left_text_13", "component.book:page_left_text_14",
            "component.book:page_left_text_15",
        )
        val RIGHT_LINES = listOf(
            "component.book:page_right_text_1", "component.book:page_right_text_2",
            "component.book:page_right_text_3", "component.book:page_right_text_4",
            "component.book:page_right_text_5", "component.book:page_right_text_6",
            "component.book:page_right_text_7", "component.book:page_right_text_8",
            "component.book:page_right_text_9", "component.book:page_right_text_10",
            "component.book:page_right_text_11", "component.book:page_right_text_12",
            "component.book:page_right_text_13", "component.book:page_right_text_14",
            "component.book:page_right_text_15",
        )
    }
}
