plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.balni.aptdeal.phone"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.balni.aptdeal.phone"
        minSdk = 28
        targetSdk = 36
        versionCode = 16
        versionName = "1.15"
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // 개인 테스트 빌드 — 기존에 설치된 앱과 같은 debug 키로 서명해야 업데이트가 된다.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    // v1.15 — 주기 스캔을 WorkManager 로 옮겨 dataSync 포그라운드 6시간 한도 소진을 없앤다
    implementation("androidx.work:work-runtime-ktx:2.10.5")

    testImplementation("junit:junit:4.13.2")
}
