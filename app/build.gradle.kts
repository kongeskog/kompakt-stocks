import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional built-in keys, from the gitignored local.properties, so they never live in tracked source.
// Without Alpaca keys the app asks for them in its settings. -PnoKey leaves every key out even when set,
// for builds that will be shared.
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun key(name: String): String = if (project.hasProperty("noKey")) "" else local.getProperty(name)?.trim().orEmpty()

android {
    namespace = "com.kongeskog.stocks"
    compileSdk = 35
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "com.kongeskog.stocks"
        minSdk = 31
        targetSdk = 31 // the Kompakt runs Android 12
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "ALPACA_KEY", "\"${key("alpaca.key")}\"")
        buildConfigField("String", "ALPACA_SECRET", "\"${key("alpaca.secret")}\"")
        buildConfigField("String", "FINNHUB_KEY", "\"${key("finnhub.key")}\"")
    }
    // The release key stays out of the repository: its location and passwords come from keystore.properties
    // (see keystore.properties.example). Without that file, builds are signed with the debug key.
    val keystore = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    signingConfigs {
        create("local") {
            if (keystore.isEmpty) {
                initWith(getByName("debug"))
            } else {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        // Same key as release, so either build installs over the other.
        debug { signingConfig = signingConfigs.getByName("local") }
        release {
            // R8 matters here: unminified Compose is noticeably slow on this hardware.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("local")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint { disable += "ExpiredTargetSdkVersion" }
}

dependencies {
    implementation("com.mudita:MMD:1.0.2")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    // android.jar only has throwing stubs of org.json, so the parsers need the real one on the JVM.
    testImplementation("org.json:json:20240303")
}
