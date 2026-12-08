// Vendored de.bixilon:kutil 1.31 (https://gitlab.bixilon.de/bixilon/kutil, GPL-3.0-or-later).
// Substitutes the Maven artifact via includeBuild; drop once fixed upstream.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.0"
}

group = "de.bixilon"
version = "1.31"

repositories {
    mavenCentral()
}

dependencies {
    implementation(kotlin("reflect"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_1_8)
}
