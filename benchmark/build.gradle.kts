plugins {
    `java-library`
    application
}

dependencies {
    implementation(project(":simulation-core"))
}

application {
    mainClass.set("com.fallingsand.benchmark.runner.CliBenchmarkMain")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
