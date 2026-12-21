package android.hardware.radio;

import android.content.Context;
import android.os.Handler;
import java.util.List;

/** Compile-only stub. Not packaged; the HU framework supplies the real class. */
public class RadioManager {
    public static final int STATUS_OK = 0;

    public RadioManager(Context context) {
    }

    public int listModules(List<ModuleProperties> modules) {
        return STATUS_OK;
    }

    public RadioTuner openTuner(
            int moduleId,
            BandConfig config,
            boolean withAudio,
            RadioTuner.Callback callback,
            Handler handler) {
        return null;
    }

    public static class ModuleProperties {
        public int getId() {
            return 0;
        }

        public String getServiceName() {
            return "";
        }

        public String getImplementor() {
            return "";
        }
    }

    public static class BandConfig {
    }

    public static class ProgramInfo {
        public int getChannel() {
            return 0;
        }

        public RadioMetadata getMetadata() {
            return null;
        }
    }
}
