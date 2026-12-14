import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

android {
    namespace = "app.muse.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.muse"
        minSdk = 26
        targetSdk = 36
        versionCode = 105
        versionName = "1.0.5"
    }

    // The release key lives outside the repo (docs/release.md): MUSE_KEYSTORE_PROPERTIES or ~/.muse/keystore.properties
    // with storeFile, storePassword, keyAlias, keyPassword. Without it the release is signed with the debug key (personal use only).
    val keyProps = (System.getenv("MUSE_KEYSTORE_PROPERTIES") ?: "${System.getProperty("user.home")}/.muse/keystore.properties")
        .let(::file).takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs {
        if (keyProps != null) create("release") {
            storeFile = file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keyProps != null) signingConfigs.getByName("release") else {
                logger.warn("Muse: no release keystore found; signing the release with the debug key (see docs/release.md)")
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }

    testOptions { unitTests { isIncludeAndroidResources = true } }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// The Manhwa Development skill ships inside the APK; the agent server hands it to Claude Code on the phone.
val skillDir = layout.buildDirectory.dir("generated/skill")
val packSkill by tasks.registering(Tar::class) {
    from(rootProject.file("../skills")) { include("manhwa-development/**"); exclude("**/tools/**", "**/__pycache__/**") }
    archiveFileName.set("manhwa-development.tgz")
    destinationDirectory.set(skillDir.map { it.dir("bridge") })
    compression = Compression.GZIP
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
android.sourceSets["main"].assets.srcDir(skillDir)
tasks.named("preBuild") { dependsOn(packSkill) }

dependencies {
    implementation(project(":adapter"))
    implementation(platform("androidx.compose:compose-bom:2025.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.media3:media3-transformer:1.11.1")
    implementation("androidx.media3:media3-effect:1.11.1")
    implementation("androidx.media3:media3-common:1.11.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
