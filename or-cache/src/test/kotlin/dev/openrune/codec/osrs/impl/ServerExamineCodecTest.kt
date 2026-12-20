package dev.openrune.codec.osrs.impl

import dev.openrune.definition.type.NpcType
import dev.openrune.definition.type.ObjectType
import dev.openrune.gamevals.GameValProvider
import dev.openrune.types.NpcServerType
import dev.openrune.types.ObjectServerType
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class ServerExamineCodecTest {
    @ParameterizedTest
    @CsvSource(
        ", 'A name, in \"quotes\".', 'A name, in \"quotes\".'",
        "'', CSV examine, CSV examine",
        "Overlay examine, CSV examine, Overlay examine",
        ", , ''",
    )
    fun `packed examine uses the overlay before the CSV`(
        overlayText: String?,
        csvText: String?,
        expected: String,
    ) {
        val id = 1234
        val rev = 242
        val examines = if (csvText == null) emptyMap() else mapOf(id to csvText)
        val npcOverlay =
            if (overlayText == null) emptyMap() else mapOf(id to NpcServerType(id, examine = overlayText))
        val locOverlay =
            if (overlayText == null) emptyMap() else mapOf(id to ObjectServerType(id, desc = overlayText))
        val npcPacker = NpcServerCodec(rev, mapOf(id to NpcType(id)), npcOverlay, examines)
        val locPacker = ObjectServerCodec(rev, mapOf(id to ObjectType(id)), locOverlay, examines)

        val npc = NpcServerCodec(rev).loadData(id, npcPacker.encodeToBuffer(NpcServerType(id)))
        val loc = ObjectServerCodec(rev).loadData(id, locPacker.encodeToBuffer(ObjectServerType(id)))

        assertAll(
            { assertEquals(expected, npc.examine, "NPC examine") },
            { assertEquals(expected, loc.desc, "Location examine") },
        )
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun loadGamevals() {
            GameValProvider.load("../")
        }
    }
}
