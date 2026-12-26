plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Khóa ký nằm ngoài kho (GitHub Secrets). Thiếu khóa thì chỉ build được bản thử, không build được bản phát hành.

android {
    namespace = "vn.tomtom.nhonhanh"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.tomtom.nhonhanh"
        minSdk = 26
        targetSdk = 35
        // Bản chính dùng số cố định trong tools/ma-ban-chinh.txt (NN_VC), mỗi lần phát hành phải tăng. Bản thử theo số lần build.
        versionCode = System.getenv("NN_VC")?.toInt() ?: (300 + (System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 0))
        // NN_VN chỉ để dựng bản giả cũ cho bài thử cập nhật; bản phát hành luôn lấy số ghi ở đây.
        versionName = System.getenv("NN_VN") ?: "0.5.0-rc2"
        buildConfigField("String", "COMMIT", "\"${System.getenv("GITHUB_SHA")?.take(7) ?: "local"}\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        // Hai khóa riêng: khóa thử cho mã .thu, khóa chính cho bản phát hành. Cả hai chỉ đến từ GitHub Secrets.
        for (k in listOf("THU", "CHINH")) {
            val f = System.getenv("NN_${k}_KEYSTORE"); val p = System.getenv("NN_${k}_PASS"); val a = System.getenv("NN_${k}_ALIAS")
            if (!f.isNullOrEmpty() && !p.isNullOrEmpty() && !a.isNullOrEmpty()) create("khoa$k") { storeType = "pkcs12"; storeFile = file(f); storePassword = p; keyAlias = a; keyPassword = p }
        }
    }
    buildTypes {
        debug {
            // Bản thử có mã app riêng: cài song song, không bao giờ đụng dữ liệu bản chính.
            applicationIdSuffix = ".thu"
            versionNameSuffix = "-thu" + (System.getenv("GITHUB_RUN_NUMBER")?.let { ".$it" } ?: "")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("khoaCHINH")
        }
        // Bản thử gửi người dùng: thu gọn y như bản chính, ký bằng khóa thử cố định, mã app riêng.
        create("thu") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".thu"
            versionNameSuffix = "-thu" + (System.getenv("GITHUB_RUN_NUMBER")?.let { ".$it" } ?: "")
            signingConfig = signingConfigs.findByName("khoaTHU")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Lưu lược đồ từng phiên bản để kiểm thử nâng cấp dữ liệu.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("com.google.crypto.tink:tink-android:1.15.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    ksp("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
