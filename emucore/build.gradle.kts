import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.library")
    alias(libs.plugins.kotlin.serialization)
}

val armsx2Dir = rootProject.file("external/armsx2")
val armsx2AndroidJava = File(armsx2Dir, "platforms/android/app/src/main/java")
val armsx2Resources = File(armsx2Dir, "bin/resources")
val upstreamEmucoreJava = rootProject.file("vendor/ametrine/emucore/src/main/java")
val generatedJava = layout.buildDirectory.dir("generated/armsx2/java")
val generatedAssets = layout.buildDirectory.dir("generated/armsx2/assets")

fun armsx2Args(type: String) = listOf(
    "-DANDROID=true",
    "-DANDROID_STL=c++_static",
    "-DCMAKE_BUILD_TYPE=$type",
    "-DARMSX2_EMUCORE_LIBRARY_NAME=emucore_4k",
    "-DARMSX2_ANDROID_HOST_PAGE_SIZE=0x1000",
    "-DARMSX2_ENABLE_LSFG=OFF",
    "-DARMSX2_DISABLE_LIBRASHADER=ON",
    "-DCMAKE_C_FLAGS=-O3 -g",
    "-DCMAKE_CXX_FLAGS=-O3 -g"
)

/**
 * Collects the Ametrine Kotlin/JNI wrapper sources and the small Java slice that ARMSX2
 * resolves by class name. A generated source directory avoids AGP's legacy SourceSet
 * adapters, which are incompatible with AGP 9's AndroidLibrarySourceSet implementation.
 */
abstract class SyncEmucoreJava @Inject constructor(
    private val fs: FileSystemOperations
) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val sources = sourceFiles
        fs.sync {
            from(sources)
            into(outputDir)
        }
    }
}

/** Copies runtime database, shader and font assets required by EmulatorCore. */
abstract class SyncEmucoreAssets @Inject constructor(
    private val fs: FileSystemOperations
) : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resourceDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val extraFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val resources = resourceDir.get().asFile
        val extras = extraFiles.files
        fs.sync {
            into(outputDir)
            into("resources") {
                from(resources) {
                    exclude(
                        "shaders/dx11/**",
                        "fonts/Twemoji*",
                        "arcade/**",
                        "sounds/achievements/**",
                        "icons/ra-icon.svg"
                    )
                }
                from(extras)
            }
        }
    }
}

android {
    namespace = "com.kira3.ametrine.emucore"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("../vendor/ametrine/emucore/consumer-rules.pro")
        ndk { abiFilters.add("arm64-v8a") }
    }

    buildTypes {
        debug {
            externalNativeBuild {
                cmake { arguments += armsx2Args("Debug") }
            }
        }
        release {
            externalNativeBuild {
                cmake { arguments += armsx2Args("Release") }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = File(armsx2Dir, "platforms/android/app/src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(libs.kotlinx.coroutines.android)
    api(libs.kotlinx.serialization.json)
}

val syncEmucoreJava = tasks.register<SyncEmucoreJava>("syncEmucoreJava") {
    sourceFiles.from(fileTree(upstreamEmucoreJava))
    sourceFiles.from(fileTree(armsx2AndroidJava) {
        include("org/libsdl/app/**")
        include("kr/co/iefriends/pcsx2/ContentChdFiles.java")
    })
    outputDir.set(generatedJava)
}

val syncEmucoreAssets = tasks.register<SyncEmucoreAssets>("syncEmucoreAssets") {
    resourceDir.set(armsx2Resources)
    extraFiles.from(File(armsx2Dir, "bin/resources-overlay/armsx2_overrides.yaml"))
    extraFiles.from(File(armsx2Dir, "platforms/android/app/src/main/assets/resources/patches.zip"))
    outputDir.set(generatedAssets)
}

androidComponents {
    onVariants { variant ->
        variant.sources.java?.addGeneratedSourceDirectory(
            syncEmucoreJava,
            SyncEmucoreJava::outputDir
        )
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncEmucoreAssets,
            SyncEmucoreAssets::outputDir
        )
    }
}
