package com.limelight.ui;

public interface GameGestures {
    void toggleKeyboard();

    /** Holding Start turns the sticks into a mouse and back; the page says so on screen. */
    void mouseModeChanged(boolean on);
}
