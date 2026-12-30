plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "gg.hiai.check"
    compileSdk = 36

    defaultConfig {
        applicationId = "gg.hiai.check"
        minSdk = 29
        targetSdk = 36
        versionCode = 7
        versionName = "1.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val signingDir = file(
        System.getenv("CHECK_SIGNING_DIR") ?: ".unsigned"
    )
    val keystoreFile = file("${signingDir.absolutePath}/release.p12")
    val passwordFile = file("${signingDir.absolutePath}/password")
    val hasReleaseKey = !System.getenv("CHECK_SIGNING_DIR").isNullOrBlank() && keystoreFile.isFile && passwordFile.isFile

    signingConfigs {
        create("release") {
            if (hasReleaseKey) {
                val pass = passwordFile.readText().trim()
                storeFile = keystoreFile
                storeType = "PKCS12"
                storePassword = pass
                keyAlias = "check"
                keyPassword = pass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            merges += setOf("META-INF/LICENSE*", "META-INF/NOTICE*")
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Require an attribution review whenever the release dependency graph changes.
val verifyReleaseLicenses by tasks.registering {
    val runtime = configurations.named("releaseRuntimeClasspath")
    val licenses = file("src/main/assets/licenses")
    doLast {
        val modules = runtime.get().incoming.artifacts.artifacts.map { artifact ->
            val id = artifact.id.componentIdentifier
            check(id is org.gradle.api.artifacts.component.ModuleComponentIdentifier) {
                "Review license of local dependency $id"
            }
            "${id.group}:${id.module}:${id.version}"
        }.toSortedSet()
        check(modules.toList() == licenses.resolve("components.txt").readLines()) {
            "Review runtime licenses and update components.txt and NOTICE.txt. Resolved dependencies:\n" +
                modules.joinToString("\n")
        }
        check(licenses.resolve("MIT.txt").readText() == rootProject.file("LICENSE").readText())
        listOf("NOTICE.txt", "Apache-2.0.txt", "BSL-1.0.txt").forEach {
            check(licenses.resolve(it).length() > 0) { "Missing license asset: $it" }
        }
    }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseLicenses) }
