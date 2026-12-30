plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

// Formatting: "gradlew ktlintCheck" reports problems and "gradlew ktlintFormat" fixes them.
val ktlint = configurations.create("ktlint") { isTransitive = false }

dependencies {
    ktlint(variantOf(libs.ktlint.cli) { classifier("all") })
}

for ((name, options) in mapOf("ktlintCheck" to emptyList(), "ktlintFormat" to listOf("--format"))) {
    tasks.register<JavaExec>(name) {
        group = "verification"
        classpath = ktlint
        mainClass = "io.github.ktlint.core.Main"
        args(options + listOf("*/src/**/*.kt", "**/*.kts", "!**/build/**"))
    }
}
