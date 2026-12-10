import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services) apply false
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
// Emulator opt-in can be configured in Android Studio's ignored local.properties, no terminal flags needed.
val authEmulatorHost = providers.gradleProperty("firebaseAuthEmulatorHost")
    .orElse(localProperties.getProperty("firebaseAuthEmulatorHost", "")).get()
// La vinculación rápida solo se habilita en debug cuando Authentication/Firestore usan emuladores.
val quickRegistrationWebBaseUrl = providers.gradleProperty("quickRegistrationWebBaseUrl")
    .orElse(if (authEmulatorHost.isNotBlank()) "http://127.0.0.1:4173" else "").get()
// Las pruebas de UI usan otra aplicación para que su desinstalación no borre datos de desarrollo.
val homeUiTests = providers.gradleProperty("homeUiTests").orElse("false").get().toBoolean()
// Opt-in local: una CA de desarrollo ya confiable en Windows, nunca incluida en Release.
val localDebugTls = localProperties.getProperty("debug.trustedCa", "false").toBoolean()
if (file("google-services.json").isFile && authEmulatorHost.isBlank() && !homeUiTests) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.example.gestorempresa"
    compileSdk = 36

    defaultConfig {
        applicationId = if (homeUiTests) "com.example.gestorempresa.uitests" else "com.example.gestorempresa"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "AUTH_EMULATOR_HOST", "\"\"")
        buildConfigField("String", "QUICK_REGISTRATION_WEB_BASE_URL", "\"\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            val host = authEmulatorHost
            require(host.matches(Regex("[A-Za-z0-9.:-]*"))) { "Host de pruebas no válido" }
            buildConfigField("String", "AUTH_EMULATOR_HOST", "\"$host\"")
            val webBase = quickRegistrationWebBaseUrl.trimEnd('/')
            require(webBase.matches(Regex("https?://[A-Za-z0-9.:-]+(/[A-Za-z0-9._~!$&'()*+,;=:@%-]*)*|"))) {
                "quickRegistrationWebBaseUrl debe ser una URL local/de desarrollo o quedar vacío."
            }
            buildConfigField("String", "QUICK_REGISTRATION_WEB_BASE_URL", "\"$webBase\"")
            manifestPlaceholders["authEmulatorCleartext"] = host.isNotBlank().toString()
            if (host.isNotBlank()) {
                applicationIdSuffix = ".pruebas"
                versionNameSuffix = "-pruebas"
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets.getByName("test").resources.srcDir("$projectDir/schemas")
    if (localDebugTls && authEmulatorHost.isBlank()) {
        val localTls = rootProject.file(".local/debug-tls")
        require(localTls.resolve("res/raw/local_development_ca.cer").isFile && localTls.resolve("AndroidManifest.xml").isFile) {
            "Ejecuta tools/configure-local-debug-ca.ps1 con la huella de la CA de desarrollo o desactiva debug.trustedCa en local.properties."
        }
        sourceSets.getByName("debug").apply {
            manifest.srcFile(localTls.resolve("AndroidManifest.xml"))
            res.srcDir(localTls.resolve("res"))
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

tasks.configureEach {
    if (name.startsWith("connected") && name.endsWith("AndroidTest")) {
        doFirst {
            check(homeUiTests) {
                "Ejecuta las pruebas con -PhomeUiTests=true para proteger los datos de la app de desarrollo."
            }
        }
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.libphonenumber)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.osmdroid.android)
    implementation(libs.androidx.work.runtime.ktx)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.compose.material:material-icons-extended")
}
