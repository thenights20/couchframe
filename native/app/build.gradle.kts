plugins { id("com.android.application") version "8.13.0" }
android {
 namespace = "dev.framex.nativeapp"
 compileSdk = 35
 defaultConfig {
   applicationId = "dev.framex.nativeapp"
   minSdk = 28
   targetSdk = 34
   versionCode = 3
   versionName = "0.3.0"
 }
 buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") } }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
 implementation("androidx.media3:media3-exoplayer:1.6.1")
 implementation("androidx.media3:media3-ui:1.6.1")
 implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
 implementation("org.libtorrent4j:libtorrent4j-android-arm:2.1.0-39")
 implementation("org.libtorrent4j:libtorrent4j-android-arm64:2.1.0-39")
 implementation("org.libtorrent4j:libtorrent4j-android-x86_64:2.1.0-39")
}
