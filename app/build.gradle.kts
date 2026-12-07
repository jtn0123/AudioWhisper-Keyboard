/*
 * Copyright (C) 2022-2025 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.agp.application)
    alias(libs.plugins.kotlin.plugin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.mikepenz.aboutlibraries)
}

val projectMinSdk = providers.gradleProperty("projectMinSdk").get()
val projectTargetSdk = providers.gradleProperty("projectTargetSdk").get()
val projectCompileSdk = providers.gradleProperty("projectCompileSdk").get()
val projectVersionCode = providers.gradleProperty("projectVersionCode").get()
val projectVersionName = providers.gradleProperty("projectVersionName").get()
val projectVersionNameSuffix = projectVersionName.substringAfter("-", "").let { suffix ->
    if (suffix.isNotEmpty()) {
        "-$suffix"
    } else {
        suffix
    }
}

// AudioWhisper: GIF search needs a GIPHY API key. It is read from local.properties
// (giphy.apiKey=...) or the GIPHY_API_KEY environment variable, never committed;
// without one the keyboard has no GIF tab.
val giphyApiKey: String = rootProject.file("local.properties")
    .takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } }.getProperty("giphy.apiKey") }
    ?: System.getenv("GIPHY_API_KEY")
    ?: ""
require(giphyApiKey.all { it.isLetterOrDigit() }) { "giphy.apiKey must be letters and digits only" }

// The old JNI/Kotlin dependency makes the dictation fixture's WAVs, in its builds only.
val sherpaOracle = providers.gradleProperty("dictationFixture").orNull == "true" &&
    providers.gradleProperty("jniFreeFixture").orNull != "true"

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
        // Replaces the deprecated -Xjvm-default=all-compatibility.
        jvmDefault.set(JvmDefaultMode.ENABLE)
        freeCompilerArgs.set(listOf(
            "-opt-in=kotlin.contracts.ExperimentalContracts",
        ))
    }
}

android {
    namespace = "dev.patrickgold.florisboard"
    compileSdk = projectCompileSdk.substringBefore(".").toInt()
    compileSdkMinor = projectCompileSdk.substringAfter(".", "0").toInt()
    buildToolsVersion = tools.versions.buildTools.get()
    ndkVersion = tools.versions.ndk.get()

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    defaultConfig {
        // AudioWhisper Keyboard: a personal fork, installed next to stock FlorisBoard.
        applicationId = "com.jtn0123.audiowhisper.keyboard"
        // Built for one phone (Android 17), so the app needs Android 16 (API 36): that is what
        // lets it use Locale.of and drop window colours, haptic settings and version checks for
        // Android it never runs on. See projectMinSdk in gradle.properties.
        minSdk = projectMinSdk.toInt()
        targetSdk = projectTargetSdk.toInt()
        versionCode = projectVersionCode.toInt()
        versionName = projectVersionName.substringBefore("-")

        testInstrumentationRunner = when {
            providers.gradleProperty("settingsFixture").orNull == "true" -> "com.jtn0123.audiowhisper.settingsui.SettingsInstrumentation"
            providers.gradleProperty("ttsFixture").orNull == "true" -> "com.jtn0123.audiowhisper.reader.TtsInstrumentation"
            providers.gradleProperty("dictationFixture").orNull == "true" -> "com.jtn0123.audiowhisper.dictation.DictationInstrumentation"
            providers.gradleProperty("rendererFixture").orNull == "true" -> "com.jtn0123.audiowhisper.render.FixtureInstrumentation"
            providers.gradleProperty("suggestFixture").orNull == "true" -> "com.jtn0123.audiowhisper.suggest.A1Instrumentation"
            else -> "androidx.test.runner.AndroidJUnitRunner"
        }

        buildConfigField("String", "BUILD_COMMIT_HASH", "\"${getGitCommitHash().get()}\"")
        buildConfigField("String", "GIPHY_API_KEY", "\"$giphyApiKey\"")

        // The phone is arm64; the other ABIs in the sherpa-onnx AAR would
        // only add size. Lint's ChromeOsAbiSupport warning is expected and
        // left showing (warnings aren't suppressed here): x86_64 would mean
        // building the Rust and sherpa-onnx twice and about
        // 30 MB more APK for devices this app isn't for (even the emulators
        // used for testing are arm64).
        ndk { abiFilters += "arm64-v8a" }
    }

    packaging {
        jniLibs {
            // Normal builds package only the pinned C API and onnxruntime payload below.
            excludes += "**/libsherpa-onnx-cxx-api.so"
            // Preserve the checksum-authenticated payload bytes, including ORT ELF padding.
            keepDebugSymbols += setOf("**/libsherpa-onnx-c-api.so", "**/libonnxruntime.so")
            if (!sherpaOracle) excludes += "**/libsherpa-onnx-jni.so"
        }
    }

    bundle {
        language {
            // We disable language split because FlorisBoard does not use
            // runtime Google Play Service APIs and thus cannot dynamically
            // request to download the language resources for a specific locale.
            enableSplit = false
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
        resValues = true
    }

    buildTypes {
        named("debug") {
            versionNameSuffix = "-debug+${getGitCommitHash(short = true).get()}"

            isDebuggable = true
            isJniDebuggable = false

            // AudioWhisper: the debug build is the one on the phone day to day, so it is shrunk
            // like release. Names aren't obfuscated (proguard-rules.pro), and R8 compiles a
            // debuggable build in its debug mode, keeping line numbers and locals for the
            // debugger.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (providers.gradleProperty("suggestFixture").orNull == "true") proguardFile("suggest-fixture.pro")
            if (providers.gradleProperty("dictationFixture").orNull == "true") proguardFile("dictation-fixture.pro")
            if (providers.gradleProperty("ttsFixture").orNull == "true") proguardFile("tts-fixture.pro")
            // The settings fixture's backup test (E19) asks UtilityCases the renderer's acceptance questions too.
            if (listOf("rendererFixture", "settingsFixture").any { providers.gradleProperty(it).orNull == "true" }) {
                proguardFile("acceptance-fixture.pro")
            }
            if (providers.gradleProperty("settingsFixture").orNull == "true") proguardFile("settings-fixture.pro")
            if (providers.gradleProperty("storesFixture").orNull == "true") proguardFile("stores-fixture.pro")
            if (providers.gradleProperty("iconsFixture").orNull == "true") proguardFile("icons-fixture.pro")
            if (providers.gradleProperty("paletteFixture").orNull == "true") proguardFile("palette-fixture.pro")
            isMinifyEnabled = true
            isShrinkResources = true

            resValue("string", "floris_app_name", "AudioWhisper Keyboard")
        }

        create("beta") {
            applicationIdSuffix = ".beta"
            versionNameSuffix = projectVersionNameSuffix

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isMinifyEnabled = true
            isShrinkResources = true

            resValue("string", "floris_app_name", "AudioWhisper Keyboard Beta")
        }

        named("release") {
            versionNameSuffix = projectVersionNameSuffix

            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isMinifyEnabled = true
            isShrinkResources = true

            resValue("string", "floris_app_name", "AudioWhisper Keyboard")
        }

        // AudioWhisper: the build to use every day. Release's shrinking and optimising, not
        // debuggable, and signed with the debug key so it installs over the debug build (and
        // back) keeping the app's data. run-as doesn't work on it: see scripts/install-dev.sh.
        create("personal") {
            initWith(getByName("release"))
            versionNameSuffix = "-personal+${getGitCommitHash(short = true).get()}"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }

        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    aboutLibraries {
        collect {
            configPath = file("src/main/config")
        }
    }

    androidResources {
        // The dictionary and the n-gram model are read straight out of the APK at their
        // offsets, which needs the entries stored uncompressed.
        noCompress += "dict"
        noCompress += "lm"
        // The app is English only; this also leaves out the libraries' translations.
        // Typing languages are unaffected: layouts and dictionaries are assets.
        localeFilters += "en"

    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
    if (providers.gradleProperty("settingsFixture").orNull == "true") {
        sourceSets.getByName("debug").kotlin.directories.add("src/settingsFixture/kotlin")
        sourceSets.getByName("debug").manifest.srcFile("src/settingsFixture/AndroidManifest.xml")
    }
    sourceSets.getByName("androidTest").kotlin.directories.add("src/test/kotlin/com/jtn0123/audiowhisper/suggest/a1")
    // The shipped dictionary's A1 goldens, which the host's A1SessionMatchTest and the device's
    // A1Instrumentation both check. The AOSP engine glue that wrote them ran on the host only.
    sourceSets.getByName("test").resources.directories.add("src/test/a1-goldens")
    sourceSets.getByName("androidTest").assets.directories.add("src/test/a1-goldens")
    sourceSets.getByName("androidTest").kotlin.directories.add("src/test/kotlin/dev/patrickgold/florisboard/lib/ext/replay")
    sourceSets.getByName("androidTest").kotlin.directories.add("src/test/kotlin/com/jtn0123/audiowhisper/stores/shared")
    // The tracked Roboto-Light the Rust text tests use, so the device can record Android's layout of it.
    sourceSets.getByName("androidTest").assets.directories.add("../fastlane/staging/fonts")
    // The icon vectors the Rust crate holds, so the device can record what Android flattened them to.
    sourceSets.getByName("androidTest").kotlin.directories.add("src/test/kotlin/com/jtn0123/audiowhisper/icons/shared")
    sourceSets.getByName("androidTest").assets.directories.add("../lib/rust/crates/icons/data")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Tests that reach Rust load the computer's build of libawnative (see lib/rust). It's an
    // input, so changing the Rust runs them again.
    val rustHost = rootDir.resolve("lib/rust/build/rust/host")
    dependsOn(":lib:rust:cargoBuildHost")
    inputs.dir(rustHost).withPropertyName("rustHostLibrary").withPathSensitivity(PathSensitivity.RELATIVE)
    // The routes Rust draws, which the settings match tests read and the render crate's tests
    // pin to catalogue::native_routes(). It isn't part of the library, so it's its own input.
    inputs.file(rootDir.resolve("lib/rust/crates/render/tests/fixtures/native-routes.txt"))
        .withPropertyName("nativeRoutes").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("java.library.path", rustHost.path)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // PaletteMatchTest's accent count: -PpaletteSeeds=50000 for the full differential.
    providers.gradleProperty("paletteSeeds").orNull?.let { systemProperty("palette.seeds", it) }
}

// AndroidX Test needs two runtime annotations. The full Error Prone compiler-annotation
// jar references javax.lang.model, which Android cannot supply to R8. Package only the
// runtime annotation classes actually used by the test runner; no missing-class suppression.
val fixtureAnnotationSource = configurations.create("fixtureAnnotationSource")
val fixtureAnnotations = tasks.register<Jar>("fixtureAnnotations") {
    from({ zipTree(fixtureAnnotationSource.singleFile) }) {
        include("com/google/errorprone/annotations/CanIgnoreReturnValue.class")
        include("com/google/errorprone/annotations/MustBeClosed.class")
    }
    archiveFileName.set("fixture-runtime-annotations.jar")
    destinationDirectory.set(layout.buildDirectory.dir("fixture-annotations"))
}

// A source set absent from normal APKs: local GIFs, switched in from the shell, for a build
// with no GIPHY key (docs/phase5-edges.md).
if (providers.gradleProperty("gifFixture").orNull == "true") {
    android.sourceSets.getByName("debug") {
        kotlin.directories.add("src/gifFixture/kotlin")
        manifest.srcFile("src/gifFixture/AndroidManifest.xml")
    }
}

// A source set absent from normal APKs. Its shell receiver changes only controlled UI facts.
if (providers.gradleProperty("dictationFixture").orNull == "true") {
    android.sourceSets.getByName("debug") {
        kotlin.directories.add("src/dictationFixture/test/kotlin")
        manifest.srcFile("src/dictationFixture/AndroidManifest.xml")
    }
}

// The drawables IconGoldenDump reads, which the app no longer draws: icons-fixture.pro keeps their R fields, and
// this source set's keep list their resources, in the icons fixture's build only (E97).
if (providers.gradleProperty("iconsFixture").orNull == "true") {
    android.sourceSets.getByName("debug") { res.directories.add("src/iconsFixture/res") }
}

// A source set absent from normal APKs: an autofill service that answers the render probe's login
// form with inline chips, so the keyboard's inline autofill row can be seen on the emulator (E52).
if (providers.gradleProperty("autofillFixture").orNull == "true") {
    android.sourceSets.getByName("debug") {
        kotlin.directories.add("src/autofillFixture/kotlin")
        manifest.srcFile("src/autofillFixture/AndroidManifest.xml")
        res.directories.add("src/autofillFixture/res")
    }
}

dependencies {
    // Enforced so the BOM's stable Compose versions win over transitive pre-releases: material-kolor 5
    // asks for material3 1.5.0-alpha22, and every material3 API it calls already exists in the BOM's 1.4.0.
    val composeBom = enforcedPlatform(libs.androidx.compose.bom)
    implementation(composeBom)
    // testImplementation(composeBom)
    // androidTestImplementation(composeBom)

    implementation(libs.androidx.activity.compose)
    // Version/checksum-pinned C payload is extracted below; no sherpa classes ship normally.
    androidTestImplementation(files("libs/sherpa-onnx-2.0.1.aar"))
    if (sherpaOracle) implementation(files("libs/sherpa-onnx-2.0.1.aar"))
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.collection.ktx)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.emoji2)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.cache4k)
    implementation(libs.kotlin.reflect)
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mikepenz.aboutlibraries.core)
    implementation(libs.mikepenz.aboutlibraries.compose)
    implementation(libs.patrickgold.compose.tooltip)
    implementation(libs.patrickgold.jetpref.datastore.model)
    ksp(libs.patrickgold.jetpref.datastore.model.processor)
    // Its preference screens are unused since the Compose settings went (stage4-compose-host.md) and
    // R8 drops them; it stays for observeAsState, which the keyboard reads preferences with.
    implementation(libs.patrickgold.jetpref.datastore.ui)
    implementation(libs.patrickgold.jetpref.material.ui)

    implementation(projects.lib.android)
    implementation(projects.lib.color)
    implementation(projects.lib.compose)
    implementation(projects.lib.kotlin)
    // The keyboard's Rust code (libawnative), among it the word suggestions and autocorrect
    // ported from AOSP LatinIME (Apache-2.0: lib/rust/crates/latin/NOTICE).
    implementation(projects.lib.rust)
    testImplementation(testFixtures(projects.lib.rust))
    androidTestImplementation(testFixtures(projects.lib.rust))
    // The fixtures' GoldenTape calls kotlin.test, which they only compile against; without it
    // R8 stops the androidTest APK (scripts/palette-art.sh) on the missing AssertionsKt.
    androidTestImplementation(kotlin("test"))
    implementation(projects.lib.snygg)

    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.icu4j)
    fixtureAnnotationSource(libs.errorprone.annotations)
    androidTestImplementation(files(fixtureAnnotations))
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.runner)
}

fun getGitCommitHash(short: Boolean = false): Provider<String> {
    if (!File(".git").exists()) {
        return providers.provider { "null" }
    }

    val execProvider = providers.exec {
        if (short) {
            commandLine("git", "rev-parse", "--short", "HEAD")
        } else {
            commandLine("git", "rev-parse", "HEAD")
        }
    }
    return execProvider.standardOutput.asText.map { it.trim() }
}

// C API, ORT and the test-only JNI oracle come from the same checksum-pinned release.
val verifySherpa = tasks.register("verifySherpa") {
    val aar = layout.projectDirectory.file("libs/sherpa-onnx-2.0.1.aar")
    inputs.file(aar)
    doLast {
        fun digest(input: InputStream): String = input.use { stream ->
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1 shl 20)
            while (true) { val count = stream.read(buffer); if (count < 0) break; hash.update(buffer, 0, count) }
            hash.digest().joinToString("") { "%02x".format(it) }
        }
        check(digest(aar.asFile.inputStream()) == "a8d09d1d32f3eb8520482c6d3d43fae674681c5b050385967c70a3c2c9bf0ee7")
        ZipFile(aar.asFile).use { zip ->
            check(digest(zip.getInputStream(zip.getEntry("jni/arm64-v8a/libsherpa-onnx-c-api.so"))) ==
                "0eadae93c4d595a26584d7eebde7b397b9a36d01eee3ebc7262e0d34df2fce10")
        }
    }
}
tasks.named("preBuild") { dependsOn(verifySherpa) }

// No repackaged/downloaded binary: extract exactly these two files after authenticating the AAR.
abstract class ExtractSherpaC : DefaultTask() {
    @get:InputFile abstract val aar: RegularFileProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @TaskAction fun extract() {
        val output = outputDirectory.get().asFile
        ZipFile(aar.get().asFile).use { zip ->
            for (name in listOf("libsherpa-onnx-c-api.so", "libonnxruntime.so")) {
                val target = output.resolve("arm64-v8a/$name")
                target.parentFile.mkdirs()
                zip.getInputStream(zip.getEntry("jni/arm64-v8a/$name")).use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
            }
        }
    }
}
val extractSherpaC = tasks.register<ExtractSherpaC>("extractSherpaC") {
    dependsOn(verifySherpa)
    aar.set(layout.projectDirectory.file("libs/sherpa-onnx-2.0.1.aar"))
    outputDirectory.set(layout.buildDirectory.dir("generated/sherpa-c"))
}
if (!sherpaOracle) {
    androidComponents.onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(extractSherpaC) { it.outputDirectory }
    }
}

// Check the APK itself, including unused production declarations that R8 may discard, and the
// JNI types of every Rust entry point against its declaration's JVM descriptor.
val checkNativeDeclarations = tasks.register<Exec>("checkNativeDeclarations") {
    group = "verification"
    description = "Rejects production native declarations missing from the normal debug APK, " +
        "or whose Rust entry points take or return other JNI types."
    dependsOn("assembleDebug")
    workingDir(rootDir)
    // The descriptors come from each module's debug classes. lib/rust's build generates the
    // Kotlin of the generated boundary, and keeps a copy of the Rust entry points it compiled.
    val modules = rootProject.subprojects.flatMap { listOf("--module", it.projectDir.relativeTo(rootDir).path) }
    commandLine(
        listOf("python3", "-I", "scripts/native-declarations-check.py", "app/build/outputs/apk/debug/app-debug.apk") +
            modules +
            listOf("--generated-kotlin", "lib/rust/build/generated/nativeBoundary/kotlin") +
            listOf("--generated-kotlin", "lib/rust/build/generated/nativeBoundary/libKotlin") +
            listOf("--generated-rust", "lib/rust/build/rust/boundary/arm64-v8a.rs"),
    )
}
tasks.named("check") { dependsOn(checkNativeDeclarations) }

// The counted-line rule of the 500-line file limit (scripts/counted_lines.py), which the JVM ledger
// and :lib:rust:checkRustLineLimit both apply.
val testCountedLines = tasks.register<Exec>("testCountedLines") {
    group = "verification"
    description = "Runs the counted-line rule's unit tests, for Kotlin and Java and for Rust."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts", "-p", "test_counted_lines.py")
}

// Ratchet for the hand-written production JVM files: each file's counted lines against its budget in
// docs/jvm-ledger.tsv. It reads the source only, so it needs no APK.
val testJvmLedger = tasks.register<Exec>("testJvmLedger") {
    group = "verification"
    description = "Runs the JVM ledger script's own unit tests."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts", "-p", "test_jvm_ledger.py")
}
val checkJvmLedger = tasks.register<Exec>("checkJvmLedger") {
    group = "verification"
    description = "Rejects production JVM files that have no ledger row or are over or under their budget."
    dependsOn(testCountedLines, testJvmLedger)
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "scripts/jvm-ledger.py", "--check")
}
tasks.named("check") { dependsOn(checkJvmLedger) }

// Every mutation script's cases still apply at this commit: each file a case edits exists and each
// search text is where the case expects it (scripts/mutation_cases.py). It reads the source only.
val testMutationCases = tasks.register<Exec>("testMutationCases") {
    group = "verification"
    description = "Runs the mutation case check's own unit tests."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts", "-p", "test_mutation_cases.py")
}
val checkMutationCases = tasks.register<Exec>("checkMutationCases") {
    group = "verification"
    description = "Rejects mutation cases whose lines have moved, and STALE entries that apply again."
    dependsOn(testMutationCases)
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "scripts/mutation_cases.py")
}
tasks.named("check") { dependsOn(checkMutationCases) }

// The plain-View render path names no Compose class (docs/phase3-compose-free-path.md): every compiled class in
// com.jtn0123.audiowhisper.render, ImeRoot* included, read from the debug compilers' output.
val checkComposeFreeRender = tasks.register<Exec>("checkComposeFreeRender") {
    group = "verification"
    description = "Rejects a compiled class in com.jtn0123.audiowhisper.render that references androidx.compose."
    dependsOn("compileDebugKotlin", "compileDebugJavaWithJavac")
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "scripts/compose-free-check.py",
        "app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes",
        "app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes")
}
tasks.named("check") { dependsOn(checkComposeFreeRender) }

// A fixture build's test APK calls the shrunk app directly, so every class, method and field the fixture's own
// tests use must survive R8, found through supertypes (E90, docs/fixture-references.md). A fixture build of the
// test APK runs it; the gate makes no fixture build, so it runs only the script's unit tests.
val fixtures = listOf("settings", "tts", "dictation", "renderer", "suggest", "stores", "icons", "palette")
    .filter { providers.gradleProperty("${it}Fixture").orNull == "true" }
val testFixtureReferences = tasks.register<Exec>("testFixtureReferences") {
    group = "verification"
    description = "Runs the fixture reference check's own unit tests."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts",
        "-p", "test_fixture_references.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testFixtureReferences) }
val checkFixtureReferences = tasks.register<Exec>("checkFixtureReferences") {
    group = "verification"
    description = "Rejects a class, method or field a fixture's tests use that R8 left out of the fixture app."
    dependsOn(testFixtureReferences, "assembleDebug", "assembleDebugAndroidTest")
    workingDir(rootDir)
    val sdk = androidComponents.sdkComponents
    executable("python3")
    argumentProviders.add(CommandLineArgumentProvider {
        check(fixtures.isNotEmpty()) { "checkFixtureReferences needs a fixture build: -P<fixture>Fixture=true" }
        listOf("-I", "-B", "scripts/fixture_references.py") + fixtures.flatMap { listOf("--fixture", it) } + listOf(
            "--app", "app/build/outputs/apk/debug/app-debug.apk",
            "--test", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
            "--lib", sdk.bootClasspath.get().first().asFile.path,
            "--r8", com.android.tools.r8.Version::class.java.protectionDomain.codeSource.location.path,
            "--dexdump", sdk.sdkDirectory.get().file("build-tools/${android.buildToolsVersion}/dexdump").asFile.path,
            "--java", File(System.getProperty("java.home"), "bin/java").path,
        )
    })
}
if (fixtures.isNotEmpty()) {
    tasks.matching { it.name == "assembleDebugAndroidTest" }.configureEach { finalizedBy(checkFixtureReferences) }
}

// What a failed settings step leaves behind (E91): the trees scripts/settings-device-baseline.py and SettingsDevice
// check need an emulator, as does the baseline's choice of AVD; these tests of them need none, so the gate runs
// them through `test`.
val testSettingsBaseline = tasks.register<Exec>("testSettingsBaseline") {
    group = "verification"
    description = "Runs the unit tests of the settings baseline's leftover and AVD checks."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts",
        "-p", "test_settings_device_baseline.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testSettingsBaseline) }

// Which device the settings runners take (scripts/render-benchmark/settings_ui_device.py): the serial and the AVD
// their baseline was taken on. These tests of it, and of the walk's selectors, need no emulator, so the gate runs
// them through `test`.
val testSettingsUi = tasks.register<Exec>("testSettingsUi") {
    group = "verification"
    description = "Runs the unit tests of the settings runners' device choice and selectors."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_settings_ui.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testSettingsUi) }

// The dictionary session's put-aside and put-back (E39): scripts/render-benchmark/store-session.py needs an
// emulator, but its tests run it against a fake device, so the gate runs them through `test`.
val testStoreSession = tasks.register<Exec>("testStoreSession") {
    group = "verification"
    description = "Runs the unit tests of the device checks' dictionary session."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_store_session.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testStoreSession) }

// Key repeat timing (E14): repeat-timing.py and the delete-timing.py oracle it reads need an emulator,
// but their analysis runs on synthetic timestamps, so the gate runs those tests through `test`.
val testRepeatTiming = tasks.register<Exec>("testRepeatTiming") {
    group = "verification"
    description = "Runs the unit tests of the key repeat timing checks."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_*_timing.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testRepeatTiming) }

// The seeded differential's system poses (E53): scripts/render-benchmark/view-root-diff.py needs an emulator, but
// its tests run put_system against a fake device whose SystemUI lags a cutout change, so the gate runs them.
val testViewRootSystem = tasks.register<Exec>("testViewRootSystem") {
    group = "verification"
    description = "Runs the unit tests of the seeded differential's system poses."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_view_root_system.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testViewRootSystem) }

// Why a typing trial typed another digest (E29): scripts/render-benchmark/typing_verdict.py reads a
// trial's digests, frame log and edit trace, so its tests run on synthetic ones and need no device.
val testTypingVerdict = tasks.register<Exec>("testTypingVerdict") {
    group = "verification"
    description = "Runs the unit tests of the typing trials' verdict."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_typing_verdict.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testTypingVerdict) }

// agent-device's and adb's own failures, ridden out (E30, E35, E40): scripts/render-benchmark/device_steady.py
// and the UI transport over it drive an emulator, but their tests run on made-up failure texts.
val testDeviceSteady = tasks.register<Exec>("testDeviceSteady") {
    group = "verification"
    description = "Runs the unit tests of the device checks' agent-device and adb retries."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_device_steady.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testDeviceSteady) }
val testAgentTransport = tasks.register<Exec>("testAgentTransport") {
    group = "verification"
    description = "Runs the unit tests of the device checks' UI transport."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_agent_transport.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testAgentTransport) }

// A finger across a keyboard replacement (E115): scripts/render-benchmark/replaced-touch.py drives an emulator,
// but its verdicts read traces, logs and dispatcher dumps, so its tests run on made-up ones.
val testReplacedTouch = tasks.register<Exec>("testReplacedTouch") {
    group = "verification"
    description = "Runs the unit tests of the device check of a finger across a keyboard replacement."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_replaced_touch.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testReplacedTouch) }

// The harness's settings switch and IME tree waits (E123): a11y_device.py drives an emulator, but its
// tests script what the screen does with each tap against a fake probe, so the gate runs them.
val testDeviceWaits = tasks.register<Exec>("testDeviceWaits") {
    group = "verification"
    description = "Runs the unit tests of the harness's settings switch and IME tree waits."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_device_waits.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testDeviceWaits) }

// The probe's call trace (E123): CallRecorder.java writes it on an emulator, but calls.py reads it,
// so its tests run on made-up traces of method names.
val testCallTrace = tasks.register<Exec>("testCallTrace") {
    group = "verification"
    description = "Tests the reader of the probe's InputConnection call trace (calls.py)."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_calls.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testCallTrace) }

// The keyboard's stop key against a muted reading (E15): scripts/render-benchmark/stop-key.py drives an
// emulator, but it reads the state from dumpsys and pm alone, so its tests run on made-up texts.
val testStopKey = tasks.register<Exec>("testStopKey") {
    group = "verification"
    description = "Runs the unit tests of the device check of the keyboard's stop key."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_stop_key.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testStopKey) }

// The device harnesses' pure parts: panels.py and acceptance-extras.py drive an emulator (E122), but
// how they find the emoji key and overflow targets, and how a run reports its records, run on made-up
// trees and phases, as do the chrome and NLP harnesses' own tests.
val testHarnesses = tasks.register<Exec>("testHarnesses") {
    group = "verification"
    description = "Tests the device harnesses' target finding and run reports (test_*_harness.py)."
    workingDir(rootDir)
    commandLine("python3", "-I", "-B", "-m", "unittest", "discover", "-s", "scripts/render-benchmark",
        "-p", "test_*_harness.py")
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(testHarnesses) }
