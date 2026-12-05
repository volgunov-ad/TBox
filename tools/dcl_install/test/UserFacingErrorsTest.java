package vad.dashing.dclinstall;

/** JDK-only checks for user-facing install error copy. */
public final class UserFacingErrorsTest {
    public static void main(String[] args) {
        int failed = 0;
        failed += check("fail-install", contains(
                UserFacingErrors.forUi("STEP install\nFAIL install_dcl\n"),
                "установить лаунчер"));
        failed += check("fail-wallpaper", contains(
                UserFacingErrors.forUi("FAIL wallpaper_check"),
                "обои"));
        failed += check("fail-grant", contains(
                UserFacingErrors.forUi("FAIL grant_WRITE_SECURE_SETTINGS"),
                "разрешен"));
        failed += check("network", contains(
                UserFacingErrors.forUi("java.net.UnknownHostException: disk.yandex.ru"),
                "Яндекс"));
        failed += check("mail", contains(
                UserFacingErrors.forUi("Failed to connect to cloud.mail.ru"),
                "Mail.ru"));
        failed += check("http", contains(
                UserFacingErrors.forUi("HTTP 503 Service Unavailable"),
                "скачать"));
        failed += check("rootsvc", contains(
                UserFacingErrors.forUi("rootsvc script failed"),
                "Root-служб"));
        failed += check("no-stack", !UserFacingErrors.forUi(
                "java.lang.IllegalStateException: boom\n\tat vad.dashing.Foo.bar(Foo.java:1)")
                .contains("Exception"));
        failed += check("no-path", !UserFacingErrors.forUi(
                "FAIL stage\nsee /sdcard/dcl_install_log.txt")
                .contains("/sdcard/"));
        failed += check("extract", "FAIL hide_com.android.systemui".equals(
                UserFacingErrors.extractFailCode("STEP hide\nFAIL hide_com.android.systemui\n")));
        if (failed != 0) {
            System.out.println(failed + " failed");
            System.exit(1);
        }
        System.out.println("UserFacingErrorsTest OK");
    }

    private static int check(String name, boolean ok) {
        if (ok) return 0;
        System.out.println("FAIL " + name);
        return 1;
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase().contains(needle.toLowerCase());
    }

    private UserFacingErrorsTest() {}
}
