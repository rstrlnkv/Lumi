import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.aboutlibraries)
}

// CoreModules Updater Android 0.3.1. Pin the source for offline and standalone builds.
val updaterPin = "9e15610c8d2e255d3fa5b64941d506e54e3b28a1147365c2ed232ca3299d08be"
val updaterSource = listOf("AndroidUpdatePolicy.kt", "AndroidApkCache.kt", "InstalledCandidate.kt", "AndroidCandidate.kt").joinToString("") { source ->
    providers.fileContents(layout.projectDirectory.file("src/main/java/io/github/rstrlnkv/updater/$source")).asText.get()
}
require(MessageDigest.getInstance("SHA-256")
    .digest(updaterSource.replace("\r\n", "\n").toByteArray())
    .joinToString("") { "%02x".format(it) } == updaterPin) {
    "The vendored Android update policy does not match the reviewed pin."
}

// CoreModules Changelog Android 0.1.0. Match the reviewed reader even in standalone builds.
val changelogPin = "55ade2ffcbaeade397621bd9f98f06569754390934efdc30bb227c1a4ed75969"
val changelogSource = providers.fileContents(layout.projectDirectory.file("src/main/java/io/github/rstrlnkv/changelog/ChangelogReader.kt")).asText.get()
require(MessageDigest.getInstance("SHA-256")
    .digest(changelogSource.replace("\r\n", "\n").toByteArray())
    .joinToString("") { "%02x".format(it) } == changelogPin) {
    "The vendored changelog reader does not match the reviewed pin."
}

val jdkVersion = libs.versions.jdk.get().toInt()

// Signing keys come from four Gradle properties kept outside the repo. Presence is checked; values are never printed.
val signingValues = listOf("LUMI_RELEASE_STORE_FILE", "LUMI_RELEASE_STORE_PASSWORD", "LUMI_RELEASE_KEY_ALIAS", "LUMI_RELEASE_KEY_PASSWORD")
    .associateWith { providers.gradleProperty(it).orNull?.takeIf(String::isNotBlank) }
val canSign = signingValues.values.all { it != null }

android {
    namespace = "ru.digitalpunk.lumi"
    compileSdk {
        version = release(libs.versions.sdkCompile.get().toInt()) {
            minorApiLevel = libs.versions.sdkCompileMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "ru.digitalpunk.lumi"
        minSdk = libs.versions.sdkMin.get().toInt()
        targetSdk = libs.versions.sdkTarget.get().toInt()
        // From git and gradle.properties, checked in the root build script.
        versionCode = rootProject.extra["lumiVersionCode"] as Int
        versionName = rootProject.extra["lumiVersionName"] as String
        manifestPlaceholders["distributionChannel"] = rootProject.extra["lumiChannel"] as String
        val distributionIdentifier = rootProject.extra["lumiBuildIdentifier"] as String
        buildConfigField("String", "BUILD_IDENTIFIER", "\"$distributionIdentifier\"")
        manifestPlaceholders["distributionIdentifier"] = distributionIdentifier
        buildConfigField("String", "CHANNEL", "\"${rootProject.extra["lumiChannel"]}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        val compatibility = JavaVersion.toVersion(jdkVersion)
        sourceCompatibility = compatibility
        targetCompatibility = compatibility
    }

    signingConfigs {
        if (canSign) create("release") {
            storeFile = file(signingValues.getValue("LUMI_RELEASE_STORE_FILE")!!)
            storePassword = signingValues.getValue("LUMI_RELEASE_STORE_PASSWORD")
            keyAlias = signingValues.getValue("LUMI_RELEASE_KEY_ALIAS")
            keyPassword = signingValues.getValue("LUMI_RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // x86_64 for the emulator.
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        release {
            // GeckoView adds tens of MB per ABI: ship arm64 only.
            //noinspection ChromeOsAbiSupport
            ndk { abiFilters += listOf("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (canSign) signingConfigs.getByName("release") else null
        }
    }
}

// One clear line when the keys are missing; the unsigned APK is still built. A task with no outputs runs every time,
// so the line also shows when packaging is up to date, and on every release path (assemble, install, bundle).
val warnUnsignedRelease by tasks.registering {
    val unsigned = !canSign
    onlyIf { unsigned }
    doLast { logger.warn("WARNING: LUMI_RELEASE_* signing properties are missing; building an UNSIGNED release APK.") }
}
tasks.matching { it.name == "packageRelease" || it.name == "packageReleaseBundle" }.configureEach { dependsOn(warnUnsignedRelease) }

// Localized raw resources follow Android's own language selection, including per-app overrides.
abstract class ChangelogResources : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val english: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val russian: RegularFileProperty
    @get:OutputDirectory abstract val outDir: DirectoryProperty

    @TaskAction fun generate() {
        english.get().asFile.copyTo(outDir.file("raw/changelog.md").get().asFile, overwrite = true)
        russian.get().asFile.copyTo(outDir.file("raw-ru/changelog.md").get().asFile, overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val copy = tasks.register<ChangelogResources>("copyChangelog${variant.name.replaceFirstChar(Char::uppercase)}") {
            english.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
            russian.set(rootProject.layout.projectDirectory.file("CHANGELOG.ru.md"))
        }
        variant.sources.res?.addGeneratedSourceDirectory(copy, ChangelogResources::outDir)
    }
}

kotlin {
    jvmToolchain(jdkVersion)
}

aboutLibraries {
    // Material Symbols are copied into res/drawable, not a dependency, so they are listed by hand.
    collect.configPath = file("config")
}

// Some unit tests read the manifest, resources and Kotlin sources from the source tree, so they are inputs of the unit tests.
tasks.withType<Test>().configureEach {
    inputs.files(rootProject.files("CHANGELOG.md", "CHANGELOG.ru.md")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("src/main/AndroidManifest.xml").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/res").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("src/main/java").withPathSensitivity(PathSensitivity.RELATIVE)
    // ReleaseBuildPinsTest reads both build scripts.
    inputs.file("build.gradle.kts").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.file("build.gradle.kts")).withPathSensitivity(PathSensitivity.RELATIVE)
    // BuildNumberScriptTest and BuildNumberEdgeTest run gradle/build-number.sh.
    inputs.file(rootProject.file("gradle/build-number.sh")).withPathSensitivity(PathSensitivity.RELATIVE)
    // LicenseCompletenessTest reads the debug license export: generate it first and rerun the tests when it changes.
    inputs.files(tasks.named("prepareLibraryDefinitionsDebug")).withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":data"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.compose.material.icons.core)
    implementation(libs.biometric)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.json)
}
