import java.util.Properties
import java.io.File
import groovy.json.JsonSlurper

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
// Los emuladores son opt-in: solo se activan al pasar -PfirebaseAuthEmulatorHost.
// Se ignora cualquier valor antiguo de local.properties para que Run no apunte por accidente a localhost.
val authEmulatorHost = providers.gradleProperty("firebaseAuthEmulatorHost").orElse("").get().trim()
// La vinculación rápida solo se habilita en debug cuando Authentication/Firestore usan emuladores.
val quickRegistrationWebBaseUrl = providers.gradleProperty("quickRegistrationWebBaseUrl")
    .orElse(if (authEmulatorHost.isNotBlank()) "http://127.0.0.1:4173" else "").get()
val quickRegistrationReleaseEnabled = providers.gradleProperty("quickRegistrationEnabled").orElse("true").get().toBoolean()
val quickRegistrationReleaseUrl = providers.gradleProperty("quickRegistrationWebBaseUrl")
    .orElse("https://gestor-empresa-74d8b.web.app").get().trimEnd('/')
// Opcional: la firma release se configura solo mediante variables de entorno locales, nunca en Git.
val releaseStorePath = providers.environmentVariable("GESTIPRO_RELEASE_STORE_FILE").orNull?.trim()?.takeIf(String::isNotEmpty)
val releaseStorePassword = providers.environmentVariable("GESTIPRO_RELEASE_STORE_PASSWORD").orNull?.takeIf(String::isNotEmpty)
val releaseKeyAlias = providers.environmentVariable("GESTIPRO_RELEASE_KEY_ALIAS").orNull?.takeIf(String::isNotEmpty)
val releaseKeyPassword = providers.environmentVariable("GESTIPRO_RELEASE_KEY_PASSWORD").orNull?.takeIf(String::isNotEmpty)
val releaseSigningValues = listOf(releaseStorePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val releaseSigningConfigured = releaseSigningValues.all { it != null }
require(releaseSigningConfigured || releaseSigningValues.all { it == null }) {
    "La firma local Release requiere configurar las cuatro variables GESTIPRO_RELEASE_* en la sesión actual."
}
val releaseKeyStore = releaseStorePath?.let { File(it).canonicalFile }
if (releaseKeyStore != null) {
    require(releaseKeyStore.isFile) { "No se encuentra el keystore Release configurado fuera del repositorio." }
    val repositoryPath = rootProject.projectDir.canonicalFile.toPath()
    require(!releaseKeyStore.toPath().startsWith(repositoryPath)) {
        "Guarda el keystore Release fuera del repositorio para evitar publicarlo en Git."
    }
}
// Las pruebas de UI usan otra aplicación para que su desinstalación no borre datos de desarrollo.
val homeUiTests = providers.gradleProperty("homeUiTests").orElse("false").get().toBoolean()
// Opt-in local: una CA de desarrollo ya confiable en Windows, nunca incluida en Release.
val localDebugTls = localProperties.getProperty("debug.trustedCa", "false").toBoolean()

fun jsonMap(value: Any?): Map<*, *> = value as? Map<*, *> ?: emptyMap<Any, Any>()
fun buildConfigString(value: String): String = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
val googleServices = file("google-services.json").takeIf { it.isFile }?.let {
    jsonMap(JsonSlurper().parse(it))
}
val googleProject = jsonMap(googleServices?.get("project_info"))
val matchingClient = (googleServices?.get("client") as? List<*>)
    ?.map(::jsonMap)
    ?.firstOrNull { jsonMap(jsonMap(it["client_info"])["android_client_info"])["package_name"] == "com.example.gestorempresa" }
val clientAppId = jsonMap(matchingClient?.get("client_info"))["mobilesdk_app_id"]?.toString().orEmpty()
val clientApiKey = ((matchingClient?.get("api_key") as? List<*>)?.firstOrNull()?.let(::jsonMap))?.get("current_key")?.toString().orEmpty()
val firebaseProjectId = googleProject["project_id"]?.toString().orEmpty()
val firebaseSenderId = googleProject["project_number"]?.toString().orEmpty()
val firebaseStorageBucket = googleProject["storage_bucket"]?.toString().orEmpty()
require(firebaseProjectId.isNotBlank() && clientAppId.isNotBlank() && clientApiKey.isNotBlank()) {
    "google-services.json debe incluir un cliente Android de com.example.gestorempresa para Firebase real."
}
require(!quickRegistrationReleaseEnabled || (quickRegistrationReleaseUrl.startsWith("https://") && firebaseProjectId == "gestor-empresa-74d8b")) {
    "Registro rápido en Release requiere la URL HTTPS de Hosting y el proyecto Firebase gestor-empresa-74d8b."
}
if (file("google-services.json").isFile && authEmulatorHost.isBlank() && !homeUiTests) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.example.gestorempresa"
    compileSdk = 36

    if (releaseSigningConfigured) {
        signingConfigs {
            create("localRelease") {
                storeFile = releaseKeyStore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = if (homeUiTests) "com.example.gestorempresa.uitests" else "com.example.gestorempresa"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        buildConfigField("String", "AUTH_EMULATOR_HOST", "\"\"")
        buildConfigField("String", "QUICK_REGISTRATION_WEB_BASE_URL", "\"\"")
        buildConfigField("boolean", "QUICK_REGISTRATION_ENABLED", "false")
        buildConfigField("String", "FIREBASE_API_KEY", buildConfigString(clientApiKey))
        buildConfigField("String", "FIREBASE_APP_ID", buildConfigString(clientAppId))
        buildConfigField("String", "FIREBASE_PROJECT_ID", buildConfigString(firebaseProjectId))
        buildConfigField("String", "FIREBASE_SENDER_ID", buildConfigString(firebaseSenderId))
        buildConfigField("String", "FIREBASE_STORAGE_BUCKET", buildConfigString(firebaseStorageBucket))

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
            buildConfigField("boolean", "QUICK_REGISTRATION_ENABLED", host.isNotBlank().toString())
            manifestPlaceholders["authEmulatorCleartext"] = host.isNotBlank().toString()
            if (host.isNotBlank()) {
                applicationIdSuffix = ".pruebas"
                versionNameSuffix = "-pruebas"
            }
        }
        release {
            buildConfigField("String", "QUICK_REGISTRATION_WEB_BASE_URL", buildConfigString(quickRegistrationReleaseUrl))
            buildConfigField("boolean", "QUICK_REGISTRATION_ENABLED", quickRegistrationReleaseEnabled.toString())
            if (releaseSigningConfigured) signingConfig = signingConfigs.getByName("localRelease")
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

// Automated guard for release publication and accidental local-emulator selection.
tasks.register("verifyFirebaseVariantIsolation") {
    dependsOn("generateDebugBuildConfig", "generateReleaseBuildConfig")
    doLast {
        val debugConfig = layout.buildDirectory.file("generated/source/buildConfig/debug/com/example/gestorempresa/BuildConfig.java").get().asFile
        val releaseConfig = layout.buildDirectory.file("generated/source/buildConfig/release/com/example/gestorempresa/BuildConfig.java").get().asFile
        check(debugConfig.isFile && releaseConfig.isFile) { "No se generaron los BuildConfig de Debug y Release." }
        val debugSource = debugConfig.readText()
        val releaseSource = releaseConfig.readText()
        check("AUTH_EMULATOR_HOST = \"$authEmulatorHost\"" in debugSource) {
            "Debug no coincide con el host emulator pasado explícitamente por Gradle."
        }
        check("AUTH_EMULATOR_HOST = \"\"" in releaseSource) { "Release no debe usar Firebase Emulator." }
        check("FIREBASE_PROJECT_ID = \"gestor-empresa-74d8b\"" in releaseSource) {
            "Release debe utilizar el proyecto real gestor-empresa-74d8b."
        }
        check("QUICK_REGISTRATION_ENABLED = $quickRegistrationReleaseEnabled" in releaseSource) {
            "La disponibilidad de Registro rápido Release no coincide con la opción Gradle."
        }
        check("QUICK_REGISTRATION_WEB_BASE_URL = \"$quickRegistrationReleaseUrl\"" in releaseSource) {
            "Release no usa la URL de Hosting configurada."
        }
        println("Debug Emulator opt-in=$authEmulatorHost; Release Firebase real, sin Emulator, Registro rápido=$quickRegistrationReleaseEnabled.")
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
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.compose.material:material-icons-extended")
}
