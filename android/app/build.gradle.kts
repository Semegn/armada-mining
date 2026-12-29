plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.armadamining.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.armadamining.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "SUPABASE_URL", "\"https://fweibxyncvjmuxxbqhan.supabase.co\"")
        buildConfigField("String", "TRANSLATE_URL", "\"https://api.mymemory.translated.net/get\"")
    }

    buildTypes {
        release {
            // Leaves out unused code and pictures, which also makes the app quicker.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with this computer's test key, for trying it out. scripts/release.sh signs the version for other people.
            signingConfig = signingConfigs.getByName("debug")
        }
        // Talks to the made-up server in android/mock-server on this computer instead of the live database.
        // It installs next to the real app under its own name.
        create("mockserver") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".mockserver"
            versionNameSuffix = "-mockserver"
            buildConfigField("String", "SUPABASE_URL", "\"http://10.0.2.2:54399\"")
            buildConfigField("String", "TRANSLATE_URL", "\"http://10.0.2.2:54399/translate\"")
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

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
}
