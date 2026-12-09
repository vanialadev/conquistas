plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

android {
    namespace = "app.vaniala.achievements.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.vaniala.achievements"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.2"
        // Padrão: backend no computador, alcançado pelo cabo com `adb reverse tcp:3000 tcp:3000`.
        val apiUrl = providers.gradleProperty("apiUrl").getOrElse("https://vaniala-achievements.onrender.com")
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared:feature-auth"))
    implementation(project(":shared:feature-stores"))
    implementation(project(":shared:feature-achievements"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.biometric:biometric:1.1.0")
    // O biometric traz um fragment antigo, que quebra o seletor de fotos.
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.navigation:navigation-compose:2.8.5")
}
