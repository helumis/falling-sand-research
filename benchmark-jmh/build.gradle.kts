plugins {
    java
}

val jmhVersion = providers.gradleProperty("jmhVersion").get()

dependencies {
    implementation(project(":simulation-core"))
    implementation("org.openjdk.jmh:jmh-core:$jmhVersion")
    annotationProcessor("org.openjdk.jmh:jmh-generator-annprocess:$jmhVersion")
}
