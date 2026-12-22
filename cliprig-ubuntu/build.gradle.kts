// BLUE PHONE EDIT: ClipRig for Ubuntu. The cutting, beat, look and ad kit code is the phone app's
// own files, read straight from ../app, so a change to the phone app shows up here too.
plugins {
    kotlin("jvm") version "2.2.21"
    application
}

repositories { mavenCentral() }

val skija = "0.143.19"
dependencies {
    implementation("io.github.humbleui:skija-linux-x64:$skija")
    implementation("io.github.humbleui:skija-linux-arm64:$skija")
    implementation("org.json:json:20250517")
    implementation("com.google.guava:guava:33.4.8-jre")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    runtimeOnly("org.slf4j:slf4j-nop:2.0.17")
}

val phone = "../app/src/main/java/com/sudosilo/cliprig"
val shared = listOf("Themes", "PedalTheme", "Showcase", "TvWall", "Store", "Analyzer", "Beat", "Pipeline", "ClipEditor", "AdKit", "AdBook")
val pullShared by tasks.registering(Sync::class) {
    from(phone) { shared.forEach { include("$it.kt") } }
    into(layout.buildDirectory.dir("phone"))
}

sourceSets.main {
    kotlin.srcDir(pullShared)
    resources.srcDir(layout.buildDirectory.dir("phone-assets"))
}

val pullAssets by tasks.registering(Sync::class) {
    from("../app/src/main/assets") { into("assets") }
    from("../ad-footer") { into("assets") }
    into(layout.buildDirectory.dir("phone-assets"))
}
tasks.processResources { dependsOn(pullAssets) }

kotlin.compilerOptions { suppressWarnings.set(true) }

application {
    applicationName = "cliprig"
    mainClass.set("com.sudosilo.cliprig.desk.MainKt")
    applicationDefaultJvmArgs = listOf("-Djava.awt.headless=true", "-Xmx1500m", "--enable-native-access=ALL-UNNAMED")
}
