plugins {
    kotlin("jvm") version "2.2.0"
}

repositories {
    mavenCentral()
}

dependencies {
    // Compile against the Android platform APIs; the app already contains Kotlin stdlib 2.2.x.
    compileOnly(files(System.getenv("ANDROID_JAR")))
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}
