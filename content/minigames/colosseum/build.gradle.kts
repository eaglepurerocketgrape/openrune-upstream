plugins {
    id("base-conventions")
    id("game-cache-test-conventions")
}

dependencies {
    implementation(projects.api.bosses)
    implementation(projects.api.combat.combatCommons)
    implementation(projects.api.config)
    implementation(projects.api.death)
    implementation(projects.api.instances)
    implementation(projects.api.invtx)
    implementation(projects.api.market)
    implementation(projects.api.script)
    implementation(projects.content.interfaces.collectionLog)
    implementation(projects.content.other.pets)
    implementation(projects.api.npc)
    implementation(projects.api.player)
    implementation(projects.api.playerOutput)
    implementation(projects.api.repo)
    implementation(projects.api.pluginCommons)
    testImplementation(projects.api.deathPlugin)
    testImplementation(projects.engine.map)
    testImplementation(projects.engine.routefinder)
    testImplementation(libs.fastutil)
}
