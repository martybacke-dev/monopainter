package io.github.mpdairy.monopaint;

interface DrawingStroke {
    /** Optional hint that multiple historical samples from one touch event are about to arrive. */
    default void beginBatch() { }
    void sample(float x, float y, float pressure, float tiltX, float tiltY);
    /** Commits any samples coalesced since {@link #beginBatch()}. */
    default void endBatch() { }
    boolean finish();
    /** Wet paint holds still while this stroke is drawn, and moves once it is finished. */
    default boolean holdsWetPaint() { return false; }
}
