plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "pt.minhabiblioteca"
    compileSdk = 36

    defaultConfig {
        applicationId = "pt.minhabiblioteca"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "1.7"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLabel"] = "Biblioteca Pessoal"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("biblioteca.keystore")
            storePassword = "biblioteca"
            keyAlias = "biblioteca"
            keyPassword = "biblioteca"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
        // App separada, instala-se ao lado da versão anterior (dados próprios)
        create("nova") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".nova"
            manifestPlaceholders["appLabel"] = "Biblioteca Pessoal"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

// Na Google Play a app chama-se pt.bibliotecapessoal (definitivo).
// As versões instaladas à mão (debug/nova) mantêm os identificadores antigos.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.applicationId.set("pt.bibliotecapessoal")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Base de dados local
    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    // Câmara + leitura de código de barras
    val camerax = "1.4.0"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")

    // Capas
    implementation("io.coil-kt:coil-compose:2.7.0")
}
