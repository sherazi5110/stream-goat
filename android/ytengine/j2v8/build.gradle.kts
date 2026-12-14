// MeeTube's YouTube engine (SharedModules/j2v8, MIT), compiled from the pinned checkout in upstream/ (scripts/fetch-ytengine.sh).
plugins {
    id("com.android.library")

}

val src = rootProject.file("../upstream/SharedModules/j2v8/src/main")
check(src.isDirectory) { "Missing $src: run scripts/fetch-ytengine.sh in the repository root first" }

android {
    namespace = "com.eclipsesource.v8"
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
    implementation("androidx.annotation:annotation:1.9.1")
}
