package com.limelight.preferences;

/**
 * What the decoder and the gamepad code ask about. Moonlight reads these from its own settings page; the launcher
 * fills in width, height, fps, bitrate, picture format and HDR from Experimental settings, and the rest keeps
 * Moonlight's defaults.
 */
public class PreferenceConfiguration {
    public enum FormatOption { AUTO, FORCE_AV1, FORCE_HEVC, FORCE_H264 }

    public enum AnalogStickForScrolling { NONE, RIGHT, LEFT }

    public static final int FRAME_PACING_MIN_LATENCY = 0;
    public static final int FRAME_PACING_BALANCED = 1;
    public static final int FRAME_PACING_CAP_FPS = 2;
    public static final int FRAME_PACING_MAX_SMOOTHNESS = 3;

    public int width = 1920;
    public int height = 1080;
    public int fps = 60;
    public int bitrate = 20000;
    public FormatOption videoFormat = FormatOption.AUTO;
    public int framePacing = FRAME_PACING_MIN_LATENCY;
    public boolean fullRange = false;
    public int deadzonePercentage = 7;
    public boolean multiController = true;
    public boolean gamepadMotionSensors = true;
    public boolean gamepadMotionSensorsFallbackToDevice = false;
    public boolean gamepadTouchpadAsMouse = false;
    public boolean flipFaceButtons = false;
    public boolean mouseEmulation = true;
    public AnalogStickForScrolling analogStickForScrolling = AnalogStickForScrolling.RIGHT;
}
