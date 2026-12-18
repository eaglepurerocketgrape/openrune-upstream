plugins {
    id("base-conventions")
    id("game-cache-test-conventions")
    id("integration-test-suite")
}

kotlin {
    explicitApi()
    target.compilations.named("integration") {
        associateWith(target.compilations.getByName("main"))
    }
}

dependencies {
    implementation(libs.guice)
    implementation(projects.api.areaChecker)
    implementation(projects.api.attr)
    implementation(projects.api.combat.combatCommons)
    implementation(projects.api.combat.combatFormulas)
    implementation(projects.api.combat.combatManager)
    implementation(projects.api.combat.combatWeapon)
    implementation(projects.api.config)
    implementation(projects.api.death)
    implementation(projects.api.mechanics.toxins)
    implementation(projects.api.npc)
    implementation(projects.api.player)
    implementation(projects.api.playerOutput)
    implementation(projects.api.random)
    implementation(projects.api.repo)
    implementation(projects.api.script)
    implementation(projects.api.scriptAdvanced)
    implementation(projects.api.specials)
    implementation(projects.api.spells)
    implementation(projects.api.spellsAutocast)

    implementation(projects.api.utils.utilsVars)
    implementation(projects.api.weapons)
    implementation(projects.engine.events)
    implementation(projects.engine.game)
    implementation(projects.engine.map)
    implementation(projects.engine.plugin)

    testImplementation(libs.mockk)
    testImplementation(projects.api.invStorage)
    testImplementation(projects.api.invtx)
    testImplementation(projects.api.spellsRunes)
    testImplementation(projects.api.testing.testCapture)
    testImplementation(projects.content.areas.wilderness)
    testImplementation(projects.content.skills.magic.spellAttacks)
    testImplementation(projects.engine.annotations)
    testImplementation(projects.engine.coroutine)
    testImplementation(projects.engine.routefinder)
    integrationImplementation(projects.api.deathPlugin)
    integrationImplementation(projects.api.hitPlugin)
}
