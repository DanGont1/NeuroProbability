plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.neuroprobability"
    compileSdk = 35
    defaultConfig { applicationId = "com.neuroprobability"; minSdk = 26; targetSdk = 35; versionCode = 53; versionName = "5.3" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    sourceSets.getByName("main").java.setSrcDirs(listOf("src/main/physical"))
    sourceSets.getByName("main").assets.setSrcDirs(listOf("src/main/physicalAssets"))
}
kotlin { sourceSets.getByName("main").kotlin.setSrcDirs(listOf("src/main/physical")) }
