# LibretroDroid

The Kotlin and Java half of [LibretroDroid](https://github.com/Swordfish90/LibretroDroid), tag `0.14.0`, GPLv3 (the
same licence as this launcher). The launcher's own game screen is in
`app/src/main/java/com/nuvio/tv/core/gaming/retro/`.

Changed here, and nothing else:
- `LibretroDroid` loads the library from the file the launcher downloaded (`LibretroNative.library`).
- `GLRetroView` uses `DefaultLifecycleObserver` instead of the old lifecycle annotations.

To move to a newer version, copy its files over again, redo these changes, and update the version, positions and
checksums in `GamingParts.kt` in the same commit: this code and the native library must be the same version.
