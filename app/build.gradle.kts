plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
}

android {
    namespace = "com.example.myapplication"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.example.myapplication"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildTypes.create("benchmark") {
        // Release-like build (minified, not debuggable) signed with the debug key, for measuring
        // performance on a device: ./gradlew :app:assembleBenchmark
        initWith(buildTypes.getByName("release"))
        signingConfig = signingConfigs.getByName("debug")
        matchingFallbacks += listOf("release")
        isDebuggable = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // Exported Room schemas, needed by MigrationTestHelper in instrumented tests.
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.moshi.kotlin)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.vico.compose.m3)
    implementation(libs.androidx.profileinstaller)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    "ksp"(libs.androidx.room.compiler)
    "ksp"(libs.moshi.kotlin.codegen)
}
// Compose artifacts are compiled against the compile classpath but run on the runtime classpath. A library such as
// Vico can raise the runtime version (through its own BOM) above what the code was compiled against, which crashes
// with NoSuchMethodError on the device. Fail the build when the two disagree.
val verifyComposeVersionAlignment by tasks.registering {
    val compileConfig = configurations.named("debugCompileClasspath")
    val runtimeConfig = configurations.named("debugRuntimeClasspath")
    doLast {
        fun composeVersions(configuration: Configuration): Map<String, String> =
            configuration.incoming.resolutionResult.allComponents
                .mapNotNull { it.moduleVersion }
                .filter { it.group.startsWith("androidx.compose") }
                .associate { "${it.group}:${it.name.removeSuffix("-android")}" to it.version }

        val compiled = composeVersions(compileConfig.get())
        val running = composeVersions(runtimeConfig.get())
        val mismatches = compiled.filter { (key, version) -> running[key]?.let { it != version } == true }
        check(mismatches.isEmpty()) {
            "Compose compile/runtime versions differ (compile -> runtime): " +
                mismatches.entries.joinToString { "${it.key} ${it.value} -> ${running[it.key]}" } +
                ". Raise the Compose BOM in gradle/libs.versions.toml."
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyComposeVersionAlignment) }
