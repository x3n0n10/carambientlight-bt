plugins {
    kotlin("jvm")
}

kotlin {
    // Matches :app's Java 17 requirement so CI only needs one JDK.
    jvmToolchain(17)
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
