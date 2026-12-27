package com.swordfish.libretrodroid;

/** Where the launcher saved LibretroDroid's native library. Set before the first use of {@link GLRetroView}. */
public final class LibretroNative {
    public static volatile String library;

    private LibretroNative() {}
}
