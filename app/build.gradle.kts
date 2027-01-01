import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.cupolaos.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cupolaos.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }

    buildFeatures {
        buildConfig = true
    }

    // Required by F-Droid: strip Google SigningBlock dependency metadata from APK
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    val localProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val personalUpdateUrl = (
        localProps.getProperty("cupola.personalUpdateUrl")
            ?: System.getenv("CUPOLA_PERSONAL_UPDATE_URL")
            ?: ""
        ).trim().replace("\"", "")

    flavorDimensions += "edition"
    productFlavors {
        create("public") {
            dimension = "edition"
            applicationId = "com.cupolaos.launcher"
            resValue("string", "app_name", "Cupola OS")
            buildConfigField("boolean", "IS_PUBLIC_EDITION", "true")
            buildConfigField("String", "SELF_UPDATE_URL", "\"\"")
            buildConfigField("String", "DEFAULT_CAR_STYLE", "\"HATCH_3D\"")
            buildConfigField("int", "DEFAULT_CAR_COLOR", "0xFF94A3B8")
            buildConfigField("double", "DEFAULT_TANK_LITERS", "50.0")
        }
        create("personal") {
            dimension = "edition"
            applicationId = "com.cupolaos.launcher.eon"
            resValue("string", "app_name", "Cupola OS Eon")
            buildConfigField("boolean", "IS_PUBLIC_EDITION", "false")
            buildConfigField("String", "SELF_UPDATE_URL", "\"$personalUpdateUrl\"")
            buildConfigField("String", "DEFAULT_CAR_STYLE", "\"EON_MAGNA\"")
            buildConfigField("int", "DEFAULT_CAR_COLOR", "0xFFC41E2A")
            buildConfigField("double", "DEFAULT_TANK_LITERS", "32.0")
        }
    }

    val releaseKeystore = File(projectDir, "cupola-release.jks")
    signingConfigs {
        create("release") {
            if (releaseKeystore.exists()) {
                storeFile = releaseKeystore
                storePassword = System.getenv("CUPOLA_STORE_PASS") ?: "cupolaos2026"
                keyAlias = System.getenv("CUPOLA_KEY_ALIAS") ?: "cupola"
                keyPassword = System.getenv("CUPOLA_KEY_PASS") ?: "cupolaos2026"
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseKeystore.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Xmx2g")
            }
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        disable += setOf("HardcodedText", "SetTextI18n")
    }

    applicationVariants.all {
        val vName = versionName
        val bType = buildType.name
        val archTag = if (flavorName == "personal") "eon-universal" else "universal"
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "cupola-os-v$vName-$archTag-$bType.apk"
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
}
