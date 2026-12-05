import java.io.File

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.kotlin.serialization)
}

val armsx2Dir = rootProject.file("external/armsx2")
val armsx2CMakeLists = File(armsx2Dir, "platforms/android/app/src/main/cpp/CMakeLists.txt")
val upstreamEmucore = rootProject.file("vendor/ametrine/emucore/src/main/java")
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

android {
    namespace = "com.kira3.ametrine.emucore"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("../vendor/ametrine/emucore/consumer-rules.pro")
        ndk { abiFilters.add("arm64-v8a") }
    }

    sourceSets.getByName("main").java.srcDirs(upstreamEmucore, generatedJava)
    sourceSets.getByName("main").assets.srcDir(generatedAssets)

    buildTypes {
        debug { externalNativeBuild { cmake { arguments += armsx2Args("Debug") } } }
        release { externalNativeBuild { cmake { arguments += armsx2Args("Release") } } }
    }

    externalNativeBuild {
        cmake {
            path = armsx2CMakeLists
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

val syncArmsx2Java by tasks.registering(Sync::class) {
    into(generatedJava)
    from(File(armsx2Dir, "platforms/android/app/src/main/java")) {
        include("org/libsdl/app/**")
        include("kr/co/iefriends/pcsx2/ContentChdFiles.java")
    }
}

val syncArmsx2Resources by tasks.registering(Sync::class) {
    into(generatedAssets)
    from(File(armsx2Dir, "bin/resources")) {
        into("resources")
        exclude("shaders/dx11/**", "fonts/Twemoji*", "arcade/**", "sounds/achievements/**", "icons/ra-icon.svg")
    }
    from(File(armsx2Dir, "bin/resources-overlay/armsx2_overrides.yaml")) {
        into("resources")
    }
    from(File(armsx2Dir, "platforms/android/app/src/main/assets/resources/patches.zip")) {
        into("resources")
    }
}

tasks.named("preBuild").configure {
    dependsOn(syncArmsx2Java, syncArmsx2Resources)
}
