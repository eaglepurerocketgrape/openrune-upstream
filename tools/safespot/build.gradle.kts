plugins {
    id("base-conventions")
    application
}

application {
    mainClass.set("org.rsmod.tools.safespot.MainKt")
}

dependencies {
    implementation(projects.api.route)
    implementation(projects.engine.game)
    implementation(projects.engine.map)
    implementation(projects.engine.routefinder)
}

// Run from the repo root: ./gradlew :tools:safespot:run --args="--plane 0 ..."
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
    // Lets one invocation build the cache first: `freshCache :tools:safespot:run ...`.
    mustRunAfter(":or-cache:freshCache", ":or-cache:buildCache")
}
