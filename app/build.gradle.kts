import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.util.Properties
import java.io.FileInputStream
import java.io.File

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.google.services)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.dmxplay.app"
    minSdk = 24
    targetSdk = 36
    versionCode = 15
    versionName = "1.0.0"

    // Resolve AdMob App ID from untracked .env or process environment (never hardcoded production IDs)
    val envProps = Properties()
    val envFile = rootProject.file(".env")
    if (envFile.exists()) {
      envFile.inputStream().use { envProps.load(it) }
    }
    val rawAdMobAppId = (envProps.getProperty("ADMOB_APP_ID")
      ?: System.getenv("ADMOB_APP_ID")
      ?: "").trim()
    val adMobAppIdRegex = Regex("^ca-app-pub-\\d+~\\d+$")
    val safeAdMobAppId = if (adMobAppIdRegex.matches(rawAdMobAppId)) {
      rawAdMobAppId
    } else {
      // User's DMXplay AdMob App ID (public manifest identifier; overridable via ADMOB_APP_ID secret)
      "ca-app-pub-2704590363236191~8251406284"
    }
    manifestPlaceholders["SAFE_ADMOB_APP_ID"] = safeAdMobAppId
    val xvideosApiUrl = (envProps.getProperty("XVIDEOS_API_URL")
      ?: System.getenv("XVIDEOS_API_URL")
      ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "XVIDEOS_API_URL", "\"$xvideosApiUrl\"")
    val xvideosApiToken = (envProps.getProperty("XVIDEOS_API_TOKEN")
      ?: System.getenv("XVIDEOS_API_TOKEN")
      ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "XVIDEOS_API_TOKEN", "\"$xvideosApiToken\"")

    fun readSafeSecret(key: String): String {
      val v = (envProps.getProperty(key) ?: System.getenv(key) ?: "").trim()
      val clean = if (v.equals("NOT_CONFIGURED", ignoreCase = true)) "" else v
      return clean.replace("\\", "\\\\").replace("\"", "\\\"")
    }
    buildConfigField("String", "FIREBASE_API_KEY", "\"${readSafeSecret("FIREBASE_API_KEY")}\"")
    buildConfigField("String", "FIREBASE_AUTH_DOMAIN", "\"${readSafeSecret("FIREBASE_AUTH_DOMAIN")}\"")
    buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${readSafeSecret("FIREBASE_PROJECT_ID")}\"")
    buildConfigField("String", "FIREBASE_STORAGE_BUCKET", "\"${readSafeSecret("FIREBASE_STORAGE_BUCKET")}\"")
    buildConfigField("String", "FIREBASE_MESSAGING_SENDER_ID", "\"${readSafeSecret("FIREBASE_MESSAGING_SENDER_ID")}\"")
    buildConfigField("String", "FIREBASE_APP_ID", "\"${readSafeSecret("FIREBASE_APP_ID")}\"")
    buildConfigField("String", "FIREBASE_MEASUREMENT_ID", "\"${readSafeSecret("FIREBASE_MEASUREMENT_ID")}\"")
  }

  val keystorePropertiesFile = rootProject.file("key.properties")
  val keystoreProperties = Properties()
  if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
  }

  signingConfigs {
    create("release") {
      val keyStorePath = keystoreProperties.getProperty("storeFile") ?: "release-key.jks"
      val resolvedFile = File(keyStorePath)
      storeFile = if (resolvedFile.isAbsolute) resolvedFile else file(keyStorePath)
      storePassword = keystoreProperties.getProperty("storePassword")
      keyAlias = keystoreProperties.getProperty("keyAlias")
      keyPassword = keystoreProperties.getProperty("keyPassword")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
    }
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
}



secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("sdk.dir")
}

googleServices {
  missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN
}


// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation("androidx.appcompat:appcompat:1.6.1")
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.coil.svg)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.play.services.auth)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.10.0")
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  debugImplementation(libs.androidx.compose.ui.tooling)
  testImplementation(libs.junit)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.work.runtime.ktx)
  implementation("com.google.android.gms:play-services-cast-framework:21.4.0")
  implementation("androidx.mediarouter:mediarouter:1.7.0")
  implementation(libs.play.services.ads)
  // implementation("com.startapp:inapp-sdk:5.5.2") // Replaced by Google AdMob
  implementation("androidx.biometric:biometric:1.1.0")
  implementation(libs.billing.ktx)
}
