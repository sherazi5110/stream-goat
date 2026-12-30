// The YouTube engine of the YouTube and Music sections, the same one as in the Android app: MeeTube's MediaServiceCore
// (MIT), compiled from the pinned checkout in upstream/ (scripts/fetch-ytengine.sh). src/main here has desktop versions
// of the few files that need a phone (the helpers around Android's screens, packages and media).
plugins {
    kotlin("jvm")
    `java-library`
}

val msc = rootProject.file("upstream/MediaServiceCore")
val shared = rootProject.file("upstream/SharedModules/sharedutils/src/main/java")
check(msc.isDirectory && shared.isDirectory) { "Missing $msc: run scripts/fetch-ytengine.sh first" }

/** Files replaced by the ones in src/main, or not used on a computer (its Google Drive backup, web views, Cronet). */
val notHere = listOf(
    "**/sharedutils/helpers/*Helpers.*", "**/sharedutils/helpers/ScreenHelper.java", "**/sharedutils/helpers/AssetHelper.java", "**/sharedutils/helpers/GlobalConstants.java",
    "**/sharedutils/cronet/**", "**/sharedutils/dialogs/**", "**/sharedutils/locale/**", "**/sharedutils/configparser/**",
    "**/sharedutils/mylogger/FileLogger.java", "**/sharedutils/misc/*Span.java", "**/sharedutils/okhttp/old/**", "**/interceptors/*Old.java",
    "**/com/liskovsoft/googleapi/drive3/**", "**/com/liskovsoft/googleapi/service/Drive*", "**/potokennp2/generators/**", "**/potokennp2/misc/WebViewUtil.kt", "**/nsigsolver/common/Utils.kt", "**/MediaHostPreconnect.java",
    "**/googlecommon/common/helpers/tests/**",
)

/** Lines that name an Android class the app's stand-ins don't have (a stand-in of ours could mislead extensions). */
val changes = mapOf(
    "RetrofitOkHttpHelper.kt" to listOf(
        "import com.google.net.cronet.okhttptransport.CronetInterceptor" to "",
        "import com.liskovsoft.sharedutils.cronet.CronetManager" to "",
        """(?s)(private fun activeNetworkId\(\): String \{).*?\n    \}\n""" to "$1 return \"computer\" }\n",
        """(?s)(private fun addCronetInterceptor\([^)]*\) \{).*?\n    \}\n""" to "$1 }\n",
    ),
    "HTTPClient.kt" to listOf("""requestUrl\.scheme \+ "://" \+ requestUrl\.host""" to "requestUrl.getScheme() + \"://\" + requestUrl.getHost()"),
    "VideoInfoService.java" to listOf(
        "import android\\.net\\.ConnectivityManager;" to "", "import android\\.net\\.Network;" to "", "import android\\.net\\.NetworkCapabilities;" to "",
        """(?s)(private static String activeNetworkKey\(\) \{).*?\n    \}\n""" to "$1 return \"computer\"; }\n",
        """(?s)(private static String activeTransportKey\(\) \{).*?\n    \}\n""" to "$1 return \"computer\"; }\n",
        """(?s)private static String transportName\(.*?\n    \}\n""" to "",
    ),
    "ServiceHelper.java" to listOf(
        "import android\\.text\\.SpannableStringBuilder;" to "", "import android\\.text\\.TextUtils;" to "",
        "SpannableStringBuilder result = new SpannableStringBuilder" to "StringBuilder result = new StringBuilder",
        """TextUtils\.isEmpty\(strItem\)""" to "strItem.length() == 0",
    ),
    "MediaItem.java" to listOf("import android\\.media\\.Rating;" to ""),
    "OkHttpCommons.java" to listOf("import com\\.liskovsoft\\.sharedutils\\.BuildConfig;" to "", "BuildConfig\\.DEBUG" to "false"),
    "AppSchedulerProvider.java" to listOf("import io\\.reactivex\\.rxjava3\\.android\\.schedulers\\.AndroidSchedulers;" to "", "AndroidSchedulers\\.mainThread" to "Schedulers.io"),
    "RxHelper.java" to listOf("import io\\.reactivex\\.rxjava3\\.android\\.schedulers\\.AndroidSchedulers;" to "", "AndroidSchedulers\\.mainThread" to "Schedulers.io"),
    "SharedPreferencesBase.java" to listOf("""context\.getApplicationInfo\(\)\.dataDir""" to "context.getFilesDir().getParentFile()"),
    "NewPipeService.kt" to listOf("""Uri\.parse\(it\.url\)""" to "Uri.parse(it.url.orEmpty())"),
)

val engineSources by tasks.registering(Sync::class) {
    from("$msc/youtubeapi/src/main/java", "$msc/mediaserviceinterfaces/src/main/java", shared)
    exclude(notHere)
    into(layout.buildDirectory.dir("engine"))
    inputs.property("changes", changes.toString())
    doLast {
        val left = changes.keys.toMutableSet()
        destinationDir.walkTopDown().filter { it.isFile }.forEach { f ->
            val before = f.readText()
            var text = before.replace("\r\n", "\n")
            if ("SuppressLint" in text) text = text.replace("import android.annotation.SuppressLint;?".toRegex(), "").replace("""@SuppressLint\([^)]*\)""".toRegex(), "")
            changes[f.name]?.let { list ->
                left -= f.name
                list.forEach { (what, with) -> check(what.toRegex().containsMatchIn(text)) { "${f.name} changed upstream: $what" }; text = text.replace(what.toRegex(), with) }
            }
            if (text != before) f.writeText(text)
        }
        check(left.isEmpty()) { "Gone from upstream: $left" }
    }
}
sourceSets["main"].java.srcDir(engineSources)
kotlin.sourceSets["main"].kotlin.srcDir(engineSources)
sourceSets["main"].resources.srcDir("$msc/youtubeapi/src/main").include("assets/**")

kotlin { jvmToolchain(21) }
kotlin { compilerOptions { freeCompilerArgs.add("-nowarn") } }
tasks.withType<JavaCompile>().configureEach { options.isWarnings = false; options.compilerArgs.add("-Xmaxerrs"); options.compilerArgs.add("2000") }

dependencies {
    implementation(project(":android-shim"))
    api("io.reactivex.rxjava3:rxjava:3.1.12")
    implementation("commons-io:commons-io:2.22.0")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.3.2")
    implementation("com.squareup.okhttp3:logging-interceptor:5.3.2")
    implementation("com.squareup.okhttp3:okhttp-brotli:5.3.2")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.jayway.jsonpath:json-path:3.0.0")
    implementation("com.github.florianingerl.util:regex:1.1.11")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("net.sf.kxml:kxml2:2.3.0")   // the XML reader and writer Android itself uses
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")   // @Nullable and @NonNull
    implementation("dnsjava:dnsjava:3.6.5")
    // The JavaScript the engine runs (V8 on phones): QuickJS, with its own code for Mac, Windows and Linux. Rhino, which
    // the app has already, can't read classes, which the scripts use.
    implementation("io.github.dokar3:quickjs-kt-jvm:1.0.5")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")   // the one NewPipe Extractor brings
}
