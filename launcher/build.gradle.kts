plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.secrets)
}

android {
  namespace = "app.ember.launcher"
  compileSdk = 36

  defaultConfig {
    applicationId = "app.ember.launcher"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "0.1.0"
    // The game engine (JVM bridge, LWJGL, GL4ES) is only built and shipped for 64-bit ARM phones.
    ndk { abiFilters += listOf("arm64-v8a") }
  }
  ndkVersion = "25.2.9519653"
  externalNativeBuild { ndkBuild { path = file("engine/jni/Android.mk") } }
  // Prebuilt natives + the LWJGL/GLFW jar from engine/fetch-binaries.sh (absent => engine is reported missing at run time).
  sourceSets.getByName("main") {
    jniLibs.srcDir("engine/vendor/jniLibs")
    assets.srcDir("engine/vendor/assets")
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // shortcut: debug-signed so the release APK installs for sideloading, swap for a real key before publishing.
      signingConfig = signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
    prefab = true // bytehook, used by the exit hook
  }
  packaging {
    resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    // The JVM dlopen()s these by path, so they must be extracted to the native library directory.
    jniLibs { useLegacyPackaging = true; pickFirsts += "**/libbytehook.so" }
  }
  testOptions { unitTests.isReturnDefaultValues = true }
}

// MS_CLIENT_ID comes from .env (see .env.example); it is a public client id, not a secret.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("GEMINI_API_KEY")
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.okhttp)
  implementation("com.bytedance:bytehook:1.0.9")
  implementation("org.tukaani:xz:1.10")

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
