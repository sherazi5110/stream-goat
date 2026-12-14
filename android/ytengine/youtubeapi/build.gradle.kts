// MeeTube's YouTube engine (MediaServiceCore/youtubeapi, MIT), compiled from the pinned checkout in upstream/ (scripts/fetch-ytengine.sh).
plugins {
    id("com.android.library")
    kotlin("android")
}

val src = rootProject.file("../upstream/MediaServiceCore/youtubeapi/src/main")
check(src.isDirectory) { "Missing $src: run scripts/fetch-ytengine.sh in the repository root first" }

android {
    namespace = "com.liskovsoft.youtubeapi"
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
}
dependencies {
    implementation("commons-io:commons-io:2.22.0")
    api(project(":yt-sharedutils"))
    api(project(":yt-interfaces"))
    implementation(project(":yt-j2v8"))
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    implementation("com.google.code.gson:gson:2.14.0")
    implementation("com.jayway.jsonpath:json-path:3.0.0")
    implementation("com.google.net.cronet:cronet-okhttp:0.1.1")
    implementation("org.chromium.net:cronet-api:143.7445.0")
    implementation("io.reactivex.rxjava3:rxandroid:3.0.2")
    implementation("io.reactivex.rxjava3:rxjava:3.1.12")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.github.florianingerl.util:regex:1.1.11")
    implementation("androidx.webkit:webkit:1.14.0")
    // NewPipe (in the app) ships its own copy of nanojson with the same classes.
    compileOnly("com.grack:nanojson:1.10")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17); freeCompilerArgs.add("-nowarn") } }
