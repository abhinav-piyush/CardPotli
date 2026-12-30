import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain Kotlin with no Android imports, so these rules can be tested without an emulator.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(libs.bouncycastle) // Argon2id only
    compileOnly(libs.android.json) // Part of Android itself, so it adds nothing to the app.
    testImplementation(libs.android.json)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotest.property)
}

tasks.test {
    useJUnitPlatform()
}
