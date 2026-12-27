package org.rsmod.content.drops.tables.monsters

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory

class SuperiorSlayerDropTableTest {
    @TestFactory
    fun `superior Slayer monsters roll their main tables three times`() =
        listOf(
            abhorrentSpectreDropTable,
            chasmCrawlerDropTable,
            colossalHydraDropTable,
            flamingPyrelordDropTable,
            insatiableMutatedBloodveldDropTable,
            kingKuraskDropTable,
            marbleGargoyleDropTable,
            nechryarchDropTable,
            nightBeastDropTable,
            nuclearSmokeDevilDropTable,
            repugnantSpectreDropTable,
            spikedTurothDropTable,
        ).map { table -> dynamicTest(table.tableIdentifier) { assertEquals(3, table.mainRolls) } }
}
