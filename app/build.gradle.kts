plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.workpay.offline"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.workpay.offline"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "1.8.0"

        ndk {
            // Đóng gói riêng kiến trúc arm64-v8a cho bộ OCR offline để giữ kích thước APK gọn nhẹ
            abiFilters += listOf("arm64-v8a")
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            // Bật R8/ProGuard và thu gọn tài nguyên để giữ APK cài đặt dưới 10MB
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Ký bằng debug signing config mặc định nếu chưa cấu hình keystore cá nhân để dễ test APK release
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Room SQLite lưu trữ cục bộ an toàn trong Internal Storage
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Preferences DataStore phục vụ cơ chế chấm công Timestamp Diffing 0% pin ngầm
    implementation(libs.androidx.datastore.preferences)

    // Khóa sinh trắc học bảo vệ bảng lương cá nhân (ép fragment 1.5.7 để sửa lỗi requestCode 16-bit khi mở SAF/Quyền)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.google.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
