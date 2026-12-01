# Pinscope for Linux

The desktop app is the same Kotlin as the phone app, compiled for a normal JVM and packaged as an AppImage.
It has the Board, Parts and Bench pages: the pin reference, the serial monitor and plotter, Firmata pins, the
instruments, uploads with backups, the sketch editor, the simulator and the [Node-RED link](NODE-RED.md).
The camera pages (live board scan) are phone-only.

## Run it

```
chmod +x Pinscope-0.1.1-x86_64.AppImage
./Pinscope-0.1.1-x86_64.AppImage
```

Data (sketches, backups, settings) is kept in `~/.local/share/pinscope`.

**Serial port access.** Linux only lets members of a group open serial ports: `uucp` on Arch, `dialout` on
Debian and Ubuntu. Add yourself (`sudo usermod -aG uucp $USER`) and log in again. Boards appear as `ttyACM*`
(genuine boards) or `ttyUSB*` (CH340 clones).

**Compiling sketches.** The editor uses `arduino-cli` (the Arduino IDE ships one) when it can find it. Without
it, a plain `avr-gcc` is used together with the Arduino core and libraries that are bundled in the app. Sketches
that are already compiled (the examples and quick-start sketches) simulate and upload without either.

## Build it

```
cd desktop
./build-appimage.sh
```

You need a JDK 21 or newer for Gradle (`JAVA_HOME`), a JDK that includes `jpackage` (`PINSCOPE_JDK`), and
[appimagetool](https://github.com/AppImage/appimagetool) on the `PATH` (or `APPIMAGETOOL=/path/to/it`).
`APPDIR_ONLY=1 ./build-appimage.sh` stops after assembling `build/AppDir`, which starts with `build/AppDir/AppRun`.

To run it straight from Gradle: `./gradlew run`.

## How the two apps share code

`desktop/build.gradle.kts` copies the shared Kotlin from `android/app/src/main/java` into `desktop/build/shared-src`
and leaves out the phone-only files (activity, USB, camera, on-phone compiler). A few Material 3 Expressive
calls that the multiplatform release keeps internal are swapped for plain equivalents while copying.
What the desktop needs in their place is in `desktop/src/main/kotlin`: the serial port (jSerialComm), the
compiler wrapper, audio, the window, and small stand-ins in `shim/` for the handful of Android classes the shared
code touches (`Context`, preferences, file picker, back handling).

`RenderTest` draws the real screens without a window: `./gradlew test -Dpinscope.shots=/some/folder`.
