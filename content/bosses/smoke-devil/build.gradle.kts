plugins {
    id("base-conventions")
    id("game-cache-test-conventions")
    id("integration-test-suite")
}

dependencies {
    implementation(projects.api.bosses)
    implementation(projects.api.combat.combatCommons)
    implementation(projects.api.random)
    implementation(projects.content.skills.slayer)
    implementation(projects.content.travel.mapTransports)
    testImplementation(projects.engine.map)
    testImplementation(libs.fastutil)

    integrationImplementation(projects.content.travel.mapTransports)
}
