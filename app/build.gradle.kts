plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    jvmToolchain(17)
}

android {
    namespace = "com.kuro.lite"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.kuro.lite"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "2.2.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:telemetry"))

    implementation(project(":feature:guard:domain"))
    implementation(project(":feature:guard:data"))
    implementation(project(":feature:guard:ui"))

    implementation(project(":feature:browser:domain"))
    implementation(project(":feature:browser:data"))
    implementation(project(":feature:browser:ui"))

    implementation(project(":feature:ritual:domain"))
    implementation(project(":feature:ritual:data"))
    implementation(project(":feature:ritual:ui"))

    implementation(project(":feature:night:domain"))
    implementation(project(":feature:night:data"))

    implementation(project(":feature:network:domain"))
    implementation(project(":feature:network:data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
