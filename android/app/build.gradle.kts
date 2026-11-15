plugins {
    alias(libs.plugins.android.application)
}

// google-services.json (khóa Firebase của dự án) KHÔNG nằm trong Git. Có file thì bật Firebase (thông báo đẩy); không có thì app vẫn build và
// chạy bình thường, chỉ không nhận được thông báo đẩy.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

/** Địa chỉ backend, đổi trong gradle.properties (pairup.apiBaseUrl) mà không cần sửa code. */
val apiBaseUrl = providers.gradleProperty("pairup.apiBaseUrl")
    .getOrElse("http://10.0.2.2:8080/")

android {
    namespace = "com.example.pairup"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.pairup"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Retrofit yêu cầu URL kết thúc bằng "/".
        val normalizedBaseUrl = if (apiBaseUrl.endsWith("/")) apiBaseUrl else "$apiBaseUrl/"
        buildConfigField("String", "API_BASE_URL", "\"$normalizedBaseUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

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
    implementation(libs.agora.full.sdk)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.glide)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.material)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.translate)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)
    implementation(libs.okhttp)
    implementation(libs.recyclerview)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.security.crypto)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}