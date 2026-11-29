import javax.inject.Inject

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.zepinto.goaviagem"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.zepinto.goaviagem"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.4"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Sideloaded: the debug key keeps updates installable over each other.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

// waypoints.json, audio/*.mp3 and fotos/*.jpg live at the root of the repository (the web version
// uses them too); they are copied into the APK's assets at build time.
abstract class TourAssetsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val tourFiles: ConfigurableFileCollection

    @get:Internal
    abstract val tourRoot: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fileOps: FileSystemOperations

    @TaskAction
    fun copy() {
        fileOps.sync {
            from(tourRoot) { include("waypoints.json", "audio/*.mp3", "fotos/*.jpg") }
            into(outputDir)
        }
    }
}

val tourAssets = tasks.register<TourAssetsTask>("tourAssets") {
    val root = rootProject.layout.projectDirectory.dir("..")
    tourRoot.set(root)
    tourFiles.from(
        root.file("waypoints.json"),
        root.dir("audio").asFileTree.matching { include("*.mp3") },
        root.dir("fotos").asFileTree.matching { include("*.jpg") },
    )
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(tourAssets, TourAssetsTask::outputDir)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
}
