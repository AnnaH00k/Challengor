import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeHotReload)
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64(),
        // Simulators on Intel Macs.
        iosX64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm()

    js {
        browser()
        binaries.executable()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    // Default source sets plus "nonWeb": Android, iOS and desktop, which have a real file system (photos).
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("nonWeb") {
                withAndroidTarget()
                withJvm()
                group("ios")
            }
            // Android and iOS: the app stores, where purchases go through RevenueCat.
            group("mobile") {
                withAndroidTarget()
                group("ios")
            }
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.play.services.ads)
            implementation(libs.user.messaging.platform)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.lifecycle.service)
            implementation(libs.camerax.core)
            implementation(libs.camerax.camera2)
            implementation(libs.camerax.lifecycle)
            implementation(libs.camerax.view)
            implementation(libs.androidx.concurrent.futures.ktx)
            implementation(libs.guava.android)
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(projects.shared)
            implementation(libs.kotlinx.datetime)
            implementation(libs.multiplatform.settings)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.phosphor.icon)
            implementation(libs.kotlincrypto.sha2)
            implementation(libs.navigation.compose)
            implementation(libs.filekit.dialogs.compose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.multiplatform.settings.test)
            implementation(libs.kotlinx.coroutinesTest)
        }
        getByName("mobileMain").dependencies {
            implementation(libs.revenuecat.purchases)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

android {
    namespace = "tech.hookin.challengor"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "tech.hookin.challengor"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        // AdMob app ID, used in AndroidManifest.xml.
        manifestPlaceholders["admobAppId"] = "ca-app-pub-8710642569603774~6431136730"
        // RevenueCat public SDK key (Google Play app). Empty means purchases show as "not available yet".
        // Set it in ~/.gradle/gradle.properties or local gradle.properties: revenuecat.android.key=goog_...
        val revenueCatKey = providers.gradleProperty("revenuecat.android.key").orElse("").get()
        buildConfigField("String", "REVENUECAT_ANDROID_KEY", "\"$revenueCatKey\"")
    }
    buildFeatures {
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // Upload key for Google Play, from the git-ignored keystore.properties in the project root:
    //   storeFile=/Users/you/challengor-upload.jks
    //   storePassword=…
    //   keyAlias=upload
    //   keyPassword=…
    // Without that file, release builds are unsigned (debug builds don't need it).
    val keystoreFile = rootProject.file("keystore.properties")
    val releaseSigning = if (keystoreFile.exists()) {
        val keystore = Properties().apply { keystoreFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    } else {
        null
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = releaseSigning
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
}

compose.resources {
    packageOfResClass = "tech.hookin.challengor.resources"
}

compose.desktop {
    application {
        mainClass = "tech.hookin.challengor.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Challengor"
            packageVersion = "1.0.0"
            description = "Find and create your next challenge"
            vendor = "hookin.tech"

            windows {
                iconFile.set(project.file("icons/challengor.ico"))
                menuGroup = "Challengor"
                shortcut = true
            }
            macOS {
                iconFile.set(project.file("icons/challengor.icns"))
                bundleID = "tech.hookin.challengor"
            }
            linux {
                iconFile.set(project.file("icons/challengor.png"))
            }
        }
    }
}
