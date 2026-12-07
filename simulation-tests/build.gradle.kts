plugins {
    java
}

val junitVersion = providers.gradleProperty("junitVersion").get()

dependencies {
    testImplementation(project(":simulation-core"))
    testImplementation(project(":benchmark"))
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
