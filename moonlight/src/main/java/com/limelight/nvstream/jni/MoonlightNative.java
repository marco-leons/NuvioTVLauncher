package com.limelight.nvstream.jni;

/** Where the launcher saved Moonlight's native library. Set before the first use of {@link MoonBridge}. */
public final class MoonlightNative {
    public static volatile String library;

    private MoonlightNative() {}
}
