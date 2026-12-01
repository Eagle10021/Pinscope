package io.github.eagle10021.pinscope

object AppInfo {
    // jpackage sets this for the packaged app; it is also the version in desktop/build.gradle.kts
    val version: String = System.getProperty("jpackage.app-version") ?: "0.1.1"
}
