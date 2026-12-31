import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    kotlin("android")
    id("com.google.devtools.ksp") version "2.0.21-1.0.25"
    id("io.gitlab.arturbosch.detekt") version "1.23.1"
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}

/** A build setting from local.properties, else from an environment variable (how CI passes secrets). */
fun setting(name: String, default: String = ""): String =
    localProperties.getProperty(name) ?: System.getenv(name)?.takeIf { it.isNotEmpty() } ?: default

android {
    namespace = "pk.org.x.stickerport"
    compileSdk = 36

    defaultConfig {
        applicationId = "pk.org.x.stickerport"
        minSdk = 30
        targetSdk = 36
        versionCode = 11
        versionName = "1.9.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        
        // Your own Cloudflare Worker (see worker/). Empty: importing from Telegram is unavailable.
        val proxyUrl = setting("PROXY_BASE_URL").trim()
        buildConfigField("String", "PROXY_BASE_URL", "\"$proxyUrl\"")

        // "owner/repo" on GitHub: in-app updates come from its Releases. Empty: no update checks.
        val githubRepo = setting("GITHUB_REPO").trim()
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepo\"")

        // Site with privacy-policy.html, terms-of-service.html and open-source-licenses.html (docs/).
        // Defaults to the repo's GitHub Pages address. Empty: the legal links are hidden.
        val defaultSite = githubRepo.split('/').takeIf { it.size == 2 }
            ?.let { (owner, repo) -> "https://${owner.lowercase()}.github.io/$repo" }
            .orEmpty()
        val siteUrl = setting("SITE_URL", defaultSite).trim().trimEnd('/')
        buildConfigField("String", "SITE_URL", "\"$siteUrl\"")

        externalNativeBuild {
            cmake {
                cppFlags("-std=c++17 -O3")
                arguments("-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON") // 16 KB memory pages (Android 15+)
                // Only build minimal modern architectures to restrict APK bloat
                abiFilters.add("arm64-v8a")
                abiFilters.add("armeabi-v7a")
                abiFilters.add("x86_64") // Chromebooks and emulators; App Bundles ship only the needed ABI
            }
        }
    }

    val keystoreFile = setting("KEYSTORE_FILE")
    signingConfigs {
        create("release") {
            if (keystoreFile.isNotEmpty()) {
                storeFile = file(keystoreFile)
                storePassword = setting("KEYSTORE_PASSWORD")
                keyAlias = setting("KEY_ALIAS")
                keyPassword = setting("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (keystoreFile.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    applicationVariants.all {
        val variant = this
        variant.outputs
            .map { it as com.android.build.gradle.internal.api.BaseVariantOutputImpl }
            .forEach { output ->
                output.outputFileName = "StickerPort-v${variant.versionName}.apk"
            }
    }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(file("config/detekt.yml"))
}

// Detekt 1.23 cannot target JVM 21; keep its analysis on the project's Java 17 target.
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    jvmTarget = "17"
}

val robolectricSdk by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")

    // Navigation Component
    val nav_version = "2.8.5"
    implementation("androidx.navigation:navigation-fragment-ktx:$nav_version")
    implementation("androidx.navigation:navigation-ui-ktx:$nav_version")

    // Glide for image loading
    implementation("com.github.bumptech.glide:glide:4.16.0")
    
    // Lifecycle and Coroutines
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Room Database
    val room_version = "2.6.1"
    implementation("androidx.room:room-runtime:$room_version")
    implementation("androidx.room:room-ktx:$room_version")
    ksp("androidx.room:room-compiler:$room_version")
    
    // Networking
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Background update checks, about twice a day, only on a network
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    
    // Animation & Media Processing
    implementation("com.airbnb.android:lottie:6.0.0")

    // Sticker editor: on-device background removal (Google Play services ML Kit; the model downloads once)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-mlkit-image-labeling:16.0.8")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // Matches sdk=35 in src/test/resources/robolectric.properties for Robolectric 4.14.1 so tests run offline via Gradle cache.
    robolectricSdk("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}

val robolectricSdkDir = layout.buildDirectory.dir("robolectric-sdks")
val syncRobolectricSdks by tasks.registering(Sync::class) {
    from(robolectricSdk)
    into(robolectricSdkDir)
}

tasks.withType<Test>().configureEach {
    dependsOn(syncRobolectricSdks)
    systemProperty("robolectric.offline", "true")
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf("-Drobolectric.dependency.dir=${robolectricSdkDir.get().asFile.absolutePath}")
        }
    )
}
