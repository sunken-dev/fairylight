plugins {
    `kotlin-dsl`
}

gradlePlugin {
    plugins {
        register("appVersion") {
            id = "fairylight.app-version"
            implementationClass = "fairylight.gradle.AppVersionPlugin"
        }
    }
}

dependencies {
    testImplementation(gradleTestKit())
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
