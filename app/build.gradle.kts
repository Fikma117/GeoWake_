plugins {
    alias(libs.plugins.android.application)
    // Официальная замена org.jetbrains.kotlin.kapt для встроенного Kotlin в AGP 9
    alias(libs.plugins.legacy.kapt)
}
import java.util.Properties

// Ключ MapKit хранится только в local.properties и не попадает в VCS
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.reader(Charsets.UTF_8).use { load(it) }
    }
}
val mapkitApiKey: String = localProperties.getProperty("MAPKIT_API_KEY") ?: "ЗАМЕНИ_МЕНЯ"
val escapedMapkitApiKey = mapkitApiKey.replace("\\", "\\\\").replace("\"", "\\\"")
android {
    namespace = "com.example.geowake_"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.geowake_"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Ключ доступен из кода как BuildConfig.MAPKIT_API_KEY
        buildConfigField("String", "MAPKIT_API_KEY", "\"$escapedMapkitApiKey\"")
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
    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // UI
    implementation(libs.material)

    // MVVM: ViewModel + LiveData
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.livedata.ktx)

    // Список будильников и шаблонов
    implementation(libs.recyclerview)

    // Room (кодогенерация через kapt)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.room.compiler)

    // Yandex MapKit
    implementation(libs.mapkit)

    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)



        val fragment_version = "1.9.1"

        // Java language implementation
        implementation("androidx.fragment:fragment:$fragment_version")
        // Kotlin
        implementation("androidx.fragment:fragment-ktx:$fragment_version")

}