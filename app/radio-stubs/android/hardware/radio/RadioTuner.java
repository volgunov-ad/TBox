package android.hardware.radio;

/** Compile-only stub. Not packaged; the HU framework supplies the real class. */
public abstract class RadioTuner {
    public static final int DIRECTION_DOWN = 0;
    public static final int DIRECTION_UP = 1;

    public abstract static class Callback {
        public void onError(int status) {
        }

        public void onProgramInfoChanged(RadioManager.ProgramInfo info) {
        }

        public void onConfigurationChanged(RadioManager.BandConfig config) {
        }
    }

    public abstract int scan(int direction, boolean skipSubChannel);

    public abstract int setConfiguration(RadioManager.BandConfig config);

    public abstract void tune(ProgramSelector selector);

    public abstract int setMute(boolean mute);

    public abstract boolean getMute();

    public abstract int getProgramInformation(RadioManager.ProgramInfo[] info);

    public abstract void close();
}
