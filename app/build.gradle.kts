plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.neuroprobability"
    compileSdk = 35
    defaultConfig { applicationId = "com.neuroprobability"; minSdk = 26; targetSdk = 35; versionCode = 15; versionName = "2.0-rc2" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
