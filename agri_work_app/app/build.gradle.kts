plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.entya.agri_work_app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.entya.agri_work_app"
        minSdk = 25
        targetSdk = 37
        versionCode = 6
        versionName = "2.3.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    testOptions.unitTests.isIncludeAndroidResources = true

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.work)
    implementation(libs.exif)
    testImplementation(libs.robolectric)
    implementation(libs.appcompat)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}