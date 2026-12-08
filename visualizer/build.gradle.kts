plugins {
    java
    application
}

val gdxVersion = providers.gradleProperty("gdxVersion").get()
val lwjgl3Version = providers.gradleProperty("lwjgl3Version").get()

val junitVersion = providers.gradleProperty("junitVersion").get()

dependencies {
    implementation(project(":simulation-core"))
    implementation(project(":benchmark"))

    implementation(platform("org.lwjgl:lwjgl-bom:$lwjgl3Version"))
    implementation("com.badlogicgames.gdx:gdx:$gdxVersion")
    implementation("com.badlogicgames.gdx:gdx-backend-lwjgl3:$gdxVersion")
    implementation("com.badlogicgames.gdx:gdx-platform:$gdxVersion:natives-desktop")

    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("com.fallingsand.visualizer.DesktopLauncher")
}

val isMacOs = providers.systemProperty("os.name")
    .map { it.lowercase().contains("mac") }
    .getOrElse(false)

tasks.named<JavaExec>("run") {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    if (isMacOs) {
        jvmArgs("-XstartOnFirstThread")
    }
}
