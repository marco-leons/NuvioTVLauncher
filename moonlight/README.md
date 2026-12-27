# Moonlight

Moonlight's streaming code from [moonlight-android](https://github.com/moonlight-stream/moonlight-android), tag
`v12.2`, GPLv3 (the same licence as this launcher). The launcher's own pages are in
`app/src/main/java/com/nuvio/tv/ui/screens/gaming/`, and its own streaming screen is in
`app/src/main/java/com/nuvio/tv/core/gaming/moonlight/`.

Changed here, and nothing else:
- `MoonBridge` loads the library from the file the launcher downloaded (`MoonlightNative.library`).
- `PairingManager` uses Android's own AES instead of BouncyCastle's.
- `ControllerHandler` has no USB driver, no Shield extras, no on-screen controller and no texts of its own.
- `MediaCodecDecoderRenderer` has no statistics overlay.
- `PreferenceConfiguration` holds only the values this code asks for.

To move to a newer Moonlight, copy its Java over again, redo these changes, and update the version, positions and
checksums in `GamingParts.kt` in the same commit: the Java and the native library must be the same version.
