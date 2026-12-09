plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

// Firebase só liga quando o google-services.json (do seu projeto no Firebase) está em android/app.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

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
        // Anúncios: por padrão, os IDs de teste do Google (nunca geram receita nem risco de bloqueio).
        // Os reais vão em ~/.gradle/gradle.properties ou no -P do build de loja.
        val adApp = providers.gradleProperty("admobAppId").getOrElse("ca-app-pub-3940256099942544~3347511713")
        val adBanner = providers.gradleProperty("admobBannerId").getOrElse("ca-app-pub-3940256099942544/6300978111")
        manifestPlaceholders["admobAppId"] = adApp
        buildConfigField("String", "AD_BANNER_ID", "\"$adBanner\"")
    }
    buildTypes {
        // Build de loja: anúncios reais da conta AdMob. Debug fica com os IDs de teste.
        release {
            manifestPlaceholders["admobAppId"] = providers.gradleProperty("admobAppId").getOrElse("ca-app-pub-5596348008142385~3190076902")
            buildConfigField("String", "AD_BANNER_ID", "\"${providers.gradleProperty("admobBannerId").getOrElse("ca-app-pub-5596348008142385/1489982423")}\"")
        }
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
    implementation("com.android.billingclient:billing-ktx:7.1.1")
    implementation("com.google.android.gms:play-services-ads:23.6.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-auth")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    // O biometric traz um fragment antigo, que quebra o seletor de fotos.
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.navigation:navigation-compose:2.8.5")
}
