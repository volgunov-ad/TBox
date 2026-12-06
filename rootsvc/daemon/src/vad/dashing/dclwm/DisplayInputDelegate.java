package vad.dashing.dclwm;

/** Pure-Java hook so Session can inject keys on Android while staying desktop-testable. */
public interface DisplayInputDelegate {
    boolean sendKey(int displayId, int keyCode);
}
