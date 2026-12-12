
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.vicky.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vicky.assistant"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("permanent") {
            val keystorePath = System.getenv("VICKY_KEYSTORE_PATH")
                ?: error("VICKY_KEYSTORE_PATH is missing")

            storeFile = file(keystorePath)
            storePassword = System.getenv("VICKY_STORE_PASSWORD")
                ?: error("VICKY_STORE_PASSWORD is missing")
            keyAlias = System.getenv("VICKY_KEY_ALIAS")
                ?: error("VICKY_KEY_ALIAS is missing")
            keyPassword = System.getenv("VICKY_KEY_PASSWORD")
                ?: error("VICKY_KEY_PASSWORD is missing")
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("permanent")
        }

        getByName("release") {
            signingConfig = signingConfigs.getByName("permanent")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-auth:21.2.0")
}
