import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Pinscope for Linux (and any desktop with a JVM). It compiles the app's shared Kotlin straight from
// ../android, swaps the Android-only pieces (USB, camera, compiler, audio) for desktop ones in src/main/kotlin,
// and packages the result for Linux.

plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.compose") version "2.3.21"
    id("org.jetbrains.compose") version "1.13.0"
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

val shared = "../android/app/src/main"

// Android-only pieces, or pieces that have a desktop version in src/main/kotlin
val androidOnly = listOf(
    "MainActivity", "AndroidBenchHost", "UsbSerial", "ScanScreen", "LiveScan", "Detector", "BoardMemory",
    "Updater", "Compiler", "BuzzerAudio", "AppViewModel", "AppTheme", "Ink",
)

// The shared Kotlin is copied with a few Material 3 Expressive calls swapped for plain equivalents
// (the compose-multiplatform release keeps those internal).
fun desktopLine(line: String): String = line
    .replace("androidx.compose.material3.ButtonDefaults.shapes()", "androidx.compose.material3.ButtonShapes()")
    .replace("ButtonDefaults.shapes()", "androidx.compose.material3.ButtonShapes()")
    .replace(Regex("""MaterialTheme\.motionScheme\.\w+\(\)"""), "androidx.compose.animation.core.tween(250)")
    .replace("LinearWavyProgressIndicator(", "LinearProgressIndicator(")
    .replace("Talk to your Mega over a USB OTG cable", "Talk to your Mega over USB")
    .replace("Plug the Mega in with a USB-C OTG cable", "Plug the Mega in with a USB cable")
    .replace("Plug the Mega into the phone with a USB-C OTG cable or adapter.", "Plug the Mega into this computer with a USB cable.")
    .replace("Connect it with a USB-C OTG cable or adapter.", "Connect it with a USB cable.")
    .replace("On this phone", "On this computer")
    .replace("removed from this phone", "removed from this computer")
    .replace("tap a pin · pinch to zoom · draw wires with a pen", "click a pin · Ctrl+scroll to zoom · + − 0 keys")
    .let { l -> if (l.contains('"')) l.replace(Regex("""\bTap\b"""), "Click").replace(Regex("""\btap\b"""), "click") else l }
    .replace("import androidx.compose.material3.LinearWavyProgressIndicator", "import androidx.compose.material3.LinearProgressIndicator")

val prepareShared by tasks.registering(Sync::class) {
    from("$shared/java") {
        exclude(androidOnly.map { "io/github/eagle10021/pinscope/$it.kt" })
        filter { desktopLine(it) }
    }
    into(layout.buildDirectory.dir("shared-src"))
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) }
    sourceSets.main {
        kotlin.srcDir(prepareShared)
        resources.srcDir("$shared/assets")
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.fazecast:jSerialComm:2.11.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20250517")
    implementation("org.jetbrains.compose.ui:ui-backhandler:1.13.0")
    implementation("androidx.graphics:graphics-shapes-desktop:1.1.0")
    implementation(compose.components.resources)
    testImplementation(kotlin("test"))
}

tasks.test {
    systemProperty("pinscope.shots", System.getProperty("pinscope.shots") ?: "")
    jvmArgs("-Djava.awt.headless=true")
}

compose.desktop {
    application {
        mainClass = "io.github.eagle10021.pinscope.DesktopMainKt"
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED", "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
        // jpackage comes from a full JDK; PINSCOPE_JDK can point at one when Gradle runs on another
        javaHome = System.getenv("PINSCOPE_JDK") ?: System.getProperty("java.home")
        nativeDistributions {
            targetFormats(TargetFormat.AppImage)
            modules("java.desktop", "java.logging", "java.naming", "java.net.http", "java.sql", "jdk.unsupported", "jdk.crypto.ec", "jdk.zipfs")
            packageName = "Pinscope"
            packageVersion = "0.1.1"
            description = "Arduino Mega pin reference, serial bench, simulator and Node-RED link"
            linux {
                iconFile.set(project.file("packaging/pinscope.png"))
                appCategory = "Development"
            }
        }
    }
}
