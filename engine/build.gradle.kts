plugins {
    alias(libs.plugins.android.library)
}

val jdkVersion = libs.versions.jdk.get().toInt()

android {
    namespace = "ru.digitalpunk.lumi.engine"
    compileSdk {
        version = release(libs.versions.sdkCompile.get().toInt()) {
            minorApiLevel = libs.versions.sdkCompileMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.sdkMin.get().toInt()
    }

    compileOptions {
        val compatibility = JavaVersion.toVersion(jdkVersion)
        sourceCompatibility = compatibility
        targetCompatibility = compatibility
    }
}

kotlin {
    jvmToolchain(jdkVersion)
}

// PageEndContentScriptTest runs the extension's scripts from the source tree, so they are inputs of the unit tests.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/assets/lumi-page-end").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(libs.geckoview)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.kotlin.test.junit)
    // org.json in the android.jar stub throws "not mocked"; PageReportTest builds real JSON objects.
    testImplementation(libs.json)
}
