import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
  val f = rootProject.file("local.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}
val meteredDomain = localProps.getProperty("METERED_DOMAIN", "").trim().replace("\"", "\\\"")
val meteredApiKey = localProps.getProperty("METERED_API_KEY", "").trim().replace("\"", "\\\"")
val meteredTurnUser = localProps.getProperty("METERED_TURN_USERNAME", "").trim().replace("\"", "\\\"")
val meteredTurnPass = localProps.getProperty("METERED_TURN_PASSWORD", "").trim().replace("\"", "\\\"")

android {
  namespace = "com.chatify.accessible"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.chatify.accessible"
    minSdk = 24
    targetSdk = 36
    versionCode = 103
    versionName = "4.9.1"
    buildConfigField("String", "METERED_DOMAIN", "\"$meteredDomain\"")
    buildConfigField("String", "METERED_API_KEY", "\"$meteredApiKey\"")
    buildConfigField("String", "METERED_TURN_USERNAME", "\"$meteredTurnUser\"")
    buildConfigField("String", "METERED_TURN_PASSWORD", "\"$meteredTurnPass\"")
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(21)
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)

  implementation(libs.okhttp)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.stream.webrtc.android)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}
