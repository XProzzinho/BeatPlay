plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.geanalves.transmiplay"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.geanalves.transmiplay"
        minSdk = 24
        targetSdk = 34
        // o GitHub Actions passa o número do build: cada build novo é uma versão maior
        val build = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.$build"

        // o mesmo projeto Firebase do SoundBeat (Secret do repositório no GitHub); vazio = sem anúncios pela internet
        val fb = ((project.findProperty("FIREBASE_PROJECT_ID") as String?) ?: System.getenv("FIREBASE_PROJECT_ID") ?: "").trim()
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$fb\"")
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        create("geanplay") {
            storeFile = file("release.jks")
            storePassword = "geanplay"
            keyAlias = "geanplay"
            keyPassword = "geanplay"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("geanplay")
        }
        debug {
            signingConfig = signingConfigs.getByName("geanplay")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("shots", System.getProperty("shots") ?: "")
            it.setForkEvery(1)   // o Hub é um só por processo: cada classe de teste roda separada
        }
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
