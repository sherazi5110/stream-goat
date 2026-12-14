// MeeTube's YouTube engine (SharedModules/sharedutils, MIT), compiled from the pinned checkout in upstream/ (scripts/fetch-ytengine.sh).
plugins {
    id("com.android.library")
    kotlin("android")
}

val src = rootProject.file("../upstream/SharedModules/sharedutils/src/main")
check(src.isDirectory) { "Missing $src: run scripts/fetch-ytengine.sh in the repository root first" }

android {
    namespace = "com.liskovsoft.sharedutils"
    compileSdk = 36
    defaultConfig { minSdk = 23 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = false; checkReleaseBuilds = false }
    sourceSets["main"].apply {
        manifest.srcFile(File(src, "AndroidManifest.xml"))
        java.srcDirs(File(src, "java"))
        res.srcDirs(File(src, "res"))
        assets.srcDirs(File(src, "assets"))
        jniLibs.srcDirs(File(src, "jniLibs"))
        resources.srcDirs(File(src, "resources"))
    }
    buildFeatures { buildConfig = true }
}
dependencies {
    implementation("commons-io:commons-io:2.22.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.preference:preference:1.2.1")
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.4.0")
    implementation("com.squareup.okhttp3:logging-interceptor:5.4.0")
    implementation("com.squareup.okhttp3:okhttp-brotli:5.4.0")
    implementation("org.chromium.net:cronet-api:143.7445.0")
    implementation("org.chromium.net:cronet-embedded:143.7445.0")
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("io.reactivex.rxjava3:rxandroid:3.0.2")
    implementation("io.reactivex.rxjava3:rxjava:3.1.12")
    implementation("com.jakewharton:disklrucache:2.0.2")
    implementation("info.guardianproject.netcipher:netcipher:2.1.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("dnsjava:dnsjava:3.6.5")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17); freeCompilerArgs.add("-nowarn") } }
