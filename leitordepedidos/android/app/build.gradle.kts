plugins {
    id("com.android.application") version "8.8.2"
    kotlin("android") version "2.1.10"
    kotlin("plugin.compose") version "2.1.10"
    id("com.google.devtools.ksp") version "2.1.10-1.0.31"
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
android {
    namespace = "br.com.leitordepedidos"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.com.leitordepedidos"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions.unitTests.isIncludeAndroidResources = true
    signingConfigs.getByName("debug") {
        storeFile = file("../../build/android-user/debug.keystore")
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
    sourceSets["main"].java.srcDir("../../shared/src/main/kotlin")
    sourceSets["test"].java.srcDir("../../shared/src/test/kotlin")
    sourceSets["test"].resources.srcDir("../../specs")
    sourceSets["test"].resources.srcDir("schemas")
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(files("libs/receipt-domain-legacy.jar"))
    testImplementation(files("test-libs/domain-checks-legacy.jar"))
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.7.0")
    implementation("androidx.room:room-ktx:2.7.0")
    ksp("androidx.room:room-compiler:2.7.0")
    listOf("core", "camera2", "lifecycle", "view").forEach {
        implementation("androidx.camera:camera-$it:1.4.1")
    }
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.code.gson:gson:2.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
