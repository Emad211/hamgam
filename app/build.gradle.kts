import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: environment variables (CI) or the gitignored keystore.properties (local, written by
// tools/studio/make-release-key.ps1). Without them the release APK is signed with the debug key: fine on your own phone,
// not for publishing (an APK signed with another key can't update it).
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun signingValue(env: String, prop: String): String? = System.getenv(env) ?: keystoreProps.getProperty(prop)

val releaseStoreFile = signingValue("SUFLYOR_KEYSTORE_FILE", "storeFile")

android {
    namespace = "com.olerast.suflyor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.emadbuilds.hamgam"
        minSdk = 29
        targetSdk = 36
        versionCode = 101
        versionName = "1.1"
        ndk {
            abiFilters += "arm64-v8a"
        }
        // Persian and English models are inside the APK; the lite build leaves them out (see below).
        buildConfigField("boolean", "BUNDLED_MODELS", "true")
        // Cafe Bazaar caps APKs at 150 MB: its build ships the English model as the store's OBB attachment instead.
        buildConfigField("boolean", "EN_FROM_OBB", "false")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = signingValue("SUFLYOR_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("SUFLYOR_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("SUFLYOR_KEY_PASSWORD", "keyPassword")
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release app, so testing never touches the real script library.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // No release key yet (see tools/studio/make-release-key.ps1): signed with the debug key, installable for testing.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        // Suflyor-<version>-lite.apk: the release build without speech models (about 100 MB smaller). Every language,
        // Russian, English and Turkish too, is a speech pack installed from Settings. Same package and key as the full
        // APK, so either installs over the other and keeps the scripts.
        create("lite") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            versionNameSuffix = "-lite"
            buildConfigField("boolean", "BUNDLED_MODELS", "false")
        }
        // Hamgam for Cafe Bazaar: Persian inside the APK, English from main.<versionCode>.<package>.obb (packBazaarObb).
        create("bazaar") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "EN_FROM_OBB", "true")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // Models are stored compressed (about 25% smaller download); sherpa-onnx inflates them once at load.
        // Only the app's own languages: library strings (Compose, Material) otherwise show up in a third language.
        localeFilters += listOf("fa", "en")
    }

    packaging {
        jniLibs {
            // The JNI library links only onnxruntime; sherpa-onnx's C and C++ API libraries are not used.
            excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
        }
    }

    // CI runs lintDebug: new problems fail the build, the ones known when lint was added sit in the baseline.
    lint {
        baseline = file("lint-baseline.xml")
        abortOnError = true
        checkReleaseBuilds = false
    }

    // No encrypted dependency blob for Google in the APK: keeps builds reproducible and scanners quiet.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// Preview tooling is optional for builds from the offline speech-model cache.
val includePreviews = !gradle.startParameter.isOffline || providers.gradleProperty("hamgamPreviews").isPresent
if (includePreviews) {
    android.sourceSets.getByName("debug").java.srcDir("src/preview/java")
}

dependencies {
    if (includePreviews) {
        debugImplementation("androidx.compose.ui:ui-tooling-preview")
        debugImplementation("androidx.compose.ui:ui-tooling")
    }
    // sherpa-onnx v1.13.8 (Apache-2.0), downloaded by fetchSpeechAssets.
    implementation(files("libs/sherpa-onnx-1.13.8.aar"))

    // 2026.06.01 = Compose 1.11 / Material3 1.4: the last line that builds with AGP 9.0 and compileSdk 36.
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")

    testImplementation("junit:junit:4.13.2")
}

// ---- Speech engine, Persian and English models -------------------------------------------------------
// Not stored in git (about 215 MB of binaries): downloaded once from their official sources, pinned to exact revisions and
// checked by SHA-256. Licenses: see THIRD_PARTY_NOTICES.md.

private val enModelBase =
    "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-2023-06-26/resolve/672fbf1b30579d6585301139bb363f42a0ad4a24"

// Persian: Shenava Koochik v1.0 (114M FastConformer, streaming NeMo CTC, int8; CC BY-NC 4.0, personal use), the sherpa-onnx
// export by mah92 of Reza2kn's model. WER 12-14% on golden-6669 / FLEURS-fa.
private val faModelBase =
    "https://huggingface.co/mah92/sherpa-onnx-nemo-ctc-fa-shenava-koochik-v1.0-streaming-int8-2026-06-26/resolve/4be3d2375c98a985154122d69b43360eb8bdca5a"

private val speechAssets = listOf(
    Triple("src/main/assets/asr-fa/model.int8.onnx", "$faModelBase/model.int8.onnx", "439983c95ab83c55c841e0795ba3a61d56718ec5c972a3a208548b93470b04b1"),
    Triple("src/main/assets/asr-fa/tokens.txt", "$faModelBase/tokens.txt", "8e192963f6e666dfa5721e5cbd4710bc1ef592460a45f08cefc94b2db16a6954"),
    Triple(
        "libs/sherpa-onnx-1.13.8.aar",
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar",
        "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96",
    ),
    // English: streaming Zipformer trained on LibriSpeech (icefall 2023-05-17, 320 ms chunks), int8 encoder and joiner.
    Triple("src/main/assets/asr-en/encoder.int8.onnx", "$enModelBase/encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx", "563fde436d16cf7607cf408cd6b30909819d03162652ef389c2450ced3f45ac1"),
    Triple("src/main/assets/asr-en/decoder.onnx", "$enModelBase/decoder-epoch-99-avg-1-chunk-16-left-128.onnx", "7bf787f90b194b307e5a4ad6a34fadb4e748304c35f78a8d66358a05b13ee6ef"),
    Triple("src/main/assets/asr-en/joiner.int8.onnx", "$enModelBase/joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx", "d944208d660d67c8d72cd2acaeac971fa5ceb8c80e76c1968148846fedd6e297"),
    Triple("src/main/assets/asr-en/tokens.txt", "$enModelBase/tokens.txt", "49e3c2646595fd907228b3c6787069658f67b17377c60aeb8619c4551b2316fb"),
    // The same LibriSpeech BPE-500 vocabulary (its model file equals the one in the repo above), for script-word hints.
    Triple(
        "src/main/assets/asr-en/bpe.vocab",
        "https://huggingface.co/csukuangfj/icefall-asr-librispeech-conformer-ctc-jit-bpe-500-2021-11-09/resolve/66448a2164b7a67cc4d2118a2f1b2709d9fde148/data/lang_bpe_500/unigram_500.vocab",
        "28c02989b3cd8c2ffa974b1e33f97ec6cded170bda622ca627b7330b41c6c827",
    ),
)

private fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

private fun download(url: String, to: File) {
    var lastError: Exception? = null
    repeat(3) { attempt ->
        try {
            val conn = URI(url).toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = 30_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            conn.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
            return
        } catch (e: Exception) {
            lastError = e
            if (attempt < 2) Thread.sleep(2_000L * (attempt + 1))
        }
    }
    throw GradleException("Could not download $url", lastError)
}

val fetchSpeechAssets by tasks.registering {
    group = "build setup"
    description = "Downloads the speech recognition library and the speech models (not stored in git)."
    val dir = layout.projectDirectory.asFile
    doLast {
        for ((path, url, sha) in speechAssets) {
            val target = File(dir, path)
            if (target.exists() && sha256(target) == sha) continue
            target.parentFile.mkdirs()
            logger.lifecycle("Downloading $url")
            val part = File(target.parentFile, target.name + ".part")
            download(url, part)
            val got = sha256(part)
            if (got != sha) {
                part.delete()
                throw GradleException("Checksum mismatch for $path: expected $sha, got $got")
            }
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

tasks.named("preBuild") { dependsOn(fetchSpeechAssets) }

// The lite build packs no model folders (asr-fa, asr-en); they stay in src/main/assets for the other builds.
androidComponents {
    onVariants(selector().withBuildType("lite")) { variant ->
        variant.androidResources.ignoreAssetsPatterns.add("<dir>asr-*")
    }
    onVariants(selector().withBuildType("bazaar")) { variant ->
        variant.androidResources.ignoreAssetsPatterns.add("<dir>asr-en")
    }
}

// The English model as a Bazaar OBB attachment: upload it next to the bazaar APK.
tasks.register<Zip>("packBazaarObb") {
    from("src/main/assets/asr-en")
    archiveFileName.set("main.${android.defaultConfig.versionCode}.${android.defaultConfig.applicationId}.obb")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/obb"))
}
