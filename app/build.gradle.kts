import java.security.MessageDigest
import java.util.Properties
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.nizamkhadijah.laundrymanagement"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sumberbarokah.zamira"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.0-shell"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val rawPinnedH2PublicKeys = (System.getenv("ZAMIRA_H2_PINNED_PUBLIC_KEYS") ?: "")
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", "")
            .replace("\n", ";")
        buildConfigField("String", "H2_PINNED_PUBLIC_KEYS", "\"$rawPinnedH2PublicKeys\"")
    }


    // Use a persistent CI signing identity when the keystore environment is supplied.
    // Local builds without these variables continue using Android's default debug key.
    val signingStorePath = System.getenv("ANDROID_KEYSTORE_PATH")
    val signingStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    val signingKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
    val signingKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
    val signingValues = listOf(
        signingStorePath,
        signingStorePassword,
        signingKeyAlias,
        signingKeyPassword
    )
    val hasAnySigningValue = signingValues.any { !it.isNullOrBlank() }
    val hasCompleteSigningValues = signingValues.all { !it.isNullOrBlank() }

    if (hasAnySigningValue && !hasCompleteSigningValues) {
        throw GradleException(
            "Incomplete Android signing configuration. Provide ANDROID_KEYSTORE_PATH, " +
                "ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, and ANDROID_KEY_PASSWORD."
        )
    }

    if (hasCompleteSigningValues) {
        signingConfigs.create("stable") {
            storeFile = file(signingStorePath!!)
            storePassword = signingStorePassword
            keyAlias = signingKeyAlias
            keyPassword = signingKeyPassword
        }
    }

    buildTypes {
        debug {
            if (hasCompleteSigningValues) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.erdtman.jcs)
    implementation(libs.zxing.core)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)
}

// Resolve Robolectric's pre-instrumented Android SDK artifacts through Gradle's
// repository cache instead of Robolectric's runtime MavenArtifactFetcher (which
// uses unretried HttpURLConnection calls to repo1.maven.org and fails with HTTP 429).
// Each SDK version needs its own Configuration because Gradle resolves at most one
// version per (group, module) within a single Configuration.
val expectedRobolectricSdkSha512 = mapOf(
    "org.robolectric:android-all-instrumented:8.0.0_r4-robolectric-r1-i7" to
        "c55e2053f3ae35d617ce02b0ecd311c1f72fcd671eaff873fb203e106b2dc444b870677b71be546a062045fc0a473926bb1668bd43f9051176826aab3f732aab",
    "org.robolectric:android-all-instrumented:9-robolectric-4913185-2-i7" to
        "24687b9ea919eb20f5e27e47274f2aa711e98eb332d4769d34044a3b4952a71393831d0a3f61ba726dc8fe220673a76138c11a0716f304999e5b029146fe88eb",
    "org.robolectric:android-all-instrumented:11-robolectric-6757853-i7" to
        "686c3d5faf7772795fc28f356baf9a92dcd89dedc2f7a16720ce4eb8d7b5ee5932500c623c3028355cc13a14c855210bcba796180681a01b0a7f2a276eb5303d",
    "org.robolectric:android-all-instrumented:13-robolectric-9030017-i7" to
        "0ffcb15c867dcfd87e57b6eef601067de84d23db0e818f8ea8a6035745482a144e91eb65a7f532dd9614ce27eba67204b117b7185058c2aac074dcb26e62acc9",
    "org.robolectric:android-all-instrumented:16-robolectric-13921718-i7" to
        "0576318b89abb0a1c9a760a61bb68ccd2d509b33164b8265d6b1fb587a4b7629e1e805b6c7f8fbefab94fc03c8db8100b1d4856a32728803c242d2677aa7ec76"
)

val robolectricSdkConfigs = expectedRobolectricSdkSha512.keys.mapIndexed { index, coordinate ->
    configurations.create("robolectricSdk$index") {
        isCanBeConsumed = false
        isCanBeResolved = true
        isTransitive = false
        dependencies.add(project.dependencies.create(coordinate))
    }
}

val robolectricDepsFile = layout.buildDirectory.file("generated/robolectric-deps/robolectric-deps.properties")

val generateRobolectricDepsProperties by tasks.registering {
    val sdkArtifactsProviders = robolectricSdkConfigs.map { it.incoming.artifacts.resolvedArtifacts }
    robolectricSdkConfigs.forEach { inputs.files(it) }
    inputs.property("expectedSha512", expectedRobolectricSdkSha512)
    outputs.file(robolectricDepsFile)
    doLast {
        val outputFile = robolectricDepsFile.get().asFile
        outputFile.parentFile.mkdirs()
        val props = Properties()
        sdkArtifactsProviders.forEach { provider ->
            provider.get().forEach { artifact ->
                val id = artifact.id.componentIdentifier
                if (id is ModuleComponentIdentifier) {
                    val coordinate = "${id.group}:${id.module}:${id.version}"
                    val expectedHash = expectedRobolectricSdkSha512[coordinate]
                        ?: throw GradleException("Missing pinned SHA-512 checksum for $coordinate")
                    val digest = MessageDigest.getInstance("SHA-512")
                    artifact.file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                        }
                    }
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                        throw GradleException(
                            "SHA-512 checksum mismatch for $coordinate: expected $expectedHash, got $actualHash"
                        )
                    }
                    props.setProperty(coordinate, artifact.file.absolutePath)
                }
            }
        }
        if (props.size != expectedRobolectricSdkSha512.size) {
            throw GradleException(
                "Expected ${expectedRobolectricSdkSha512.size} Robolectric SDK artifacts, resolved ${props.size}"
            )
        }
        outputFile.outputStream().use { out ->
            props.store(out, "Generated by Gradle for Robolectric PropertiesDependencyResolver")
        }
    }
}

tasks.withType<Test>().configureEach {
    dependsOn(generateRobolectricDepsProperties)
    val depsFileProvider = robolectricDepsFile
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf("-Drobolectric-deps.properties=${depsFileProvider.get().asFile.absolutePath}")
        }
    )
}

