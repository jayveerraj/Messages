// Decides whether a message and its links look like a scam, in plain Kotlin without any Android
// dependency, so it runs (and is tested) on the JVM and could be shared with other apps.
plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Indian sender names (AD-HDFCBK-S) are read the same way SpamWall reads them.
    api(libs.spamwall.rules)
    testImplementation(libs.junit)
}
