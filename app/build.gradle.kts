plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "cardpotli.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.abhinav_piyush.cardpotli" // Permanent. Changing it makes a different app.
        minSdk = 31
        targetSdk = 37
        versionCode = 4
        versionName = "0.3.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        // Each version is a test app of its own, so that trying a new one never touches the cards in an older one.
        // -PdebugSuffix=.name makes one more next to it.
        val minor = defaultConfig.versionName!!.substringBeforeLast('.')
        val copy = providers.gradleProperty("debugSuffix").getOrElse(".v${minor.replace('.', '_')}")
        debug {
            applicationIdSuffix = ".debug$copy"
            manifestPlaceholders["label"] = "CardPotli $minor test"
        }
        // The tests delete the app's keys, and Gradle removes the app afterwards. So they get an app of their own.
        create("deviceTest") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".test$copy"
        }
        release {
            optimization { enable = true }
        }
    }

    testBuildType = "deviceTest"

    // The libraries bring texts in more than 80 languages. Add a language here when the app is translated.
    androidResources { localeFilters += "en" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    // Google's encrypted dependency list is only useful for the Play Store.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        resources.excludes +=
            setOf(
                "org/bouncycastle/**",
                "kotlin/**",
                "META-INF/androidx/**",
                "META-INF/versions/**",
                "META-INF/*.version",
                "DebugProbesKt.bin",
            )
    }

    lint {
        warningsAsErrors = true
        // New library versions are handled by Dependabot, not by failing the build.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(kotlin("test"))
}
