package vad.dashing.dclwm;

/** Pure-Java hook so Session can ensure and register the uid=1000 VdAgent while staying desktop-testable. */
public interface VdAgentDelegate {
    String registerVdAgent();

    /**
     * {@code republish=true}: only if this boot already needed VdAgent; otherwise {@code OK idle}.
     */
    String registerVdAgent(boolean republish);
}
