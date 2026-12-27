plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.about.libraries)
    id("fairylight.app-version")
}

android {
    namespace = "fairylight.sunken.dev"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "fairylight.sunken.dev"
        minSdk = 26
        targetSdk = 37
        versionCode = fairylightVersion.versionCode
        versionName = fairylightVersion.versionName
        // The commit tells test builds apart in About, as the version code rarely changes.
        val gitSha = providers.exec {
            commandLine("git", "rev-parse", "--short=7", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim().ifEmpty { "dev" } }.orElse("dev")
        // Also builds without git installed (exec then fails instead of exiting non-zero).
        buildConfigField("String", "GIT_SHA", "\"${runCatching { gitSha.get() }.getOrDefault("dev")}\"")
    }

    // Release signing comes from the environment (the release workflow decodes the key from
    // secrets); without it, release builds stay unsigned and nothing secret lives in the repo.
    val releaseKeystore = providers.environmentVariable("RELEASE_KEYSTORE_FILE").orNull
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Phones are ARM; the APK is shared phone to phone, so x86 libraries (emulators) stay in debug
            // builds only. ChromeOS on x86 runs the ARM libraries through its binary translator.
            //noinspection ChromeOsAbiSupport
            ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a") }
        }
        // Release code (minified, not debuggable) signed with the debug key: to judge speed on a
        // test phone. Debug builds run Compose several times slower. Installs over the debug build.
        create("staging") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // CopyTest reads the website's pages, so a change there runs the tests again.
            all { test ->
                test.inputs.files(fileTree(rootProject.file("site")) { include("**/*.html") })
                    .withPropertyName("websitePages")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        // Version-update checks need network access and are not defects in the code.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

// The third-party software on the Attribution page: what is built into each variant, from the libraries' own metadata.
aboutLibraries {
    offlineMode = true
    collect {
        includePlatform = false
    }
    export {
        excludeFields.addAll("description", "developers", "funding", "organization", "scm", "website")
    }
}

kotlin {
    jvmToolchain(21)
}

tasks.named("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.tink.android)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.camera.mlkit.vision)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.androidx.core.uwb)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
