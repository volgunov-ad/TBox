package vad.dashing.dclinstall;

/**
 * Maps technical install/log failures to short Russian UI text for car owners.
 * Keep raw details in logcat; never show HTTP codes, stack traces, or shell jargon.
 */
final class UserFacingErrors {
    private UserFacingErrors() {}

    static String forUi(String raw) {
        if (raw == null || raw.trim().length() == 0) {
            return generic();
        }
        String text = raw.trim();
        String code = extractFailCode(text);
        if (code != null) {
            String mapped = forFailCode(code);
            if (mapped != null) return mapped;
        }
        String lower = text.toLowerCase();
        if (containsAny(lower, "yandex", "disk.yandex", "yadi.sk")) {
            return "Не удалось скачать файл с Яндекс Диска. Проверьте интернет и попробуйте позже "
                    + "или возьмите APK с флешки.";
        }
        if (containsAny(lower, "mail.ru", "cloud.mail")) {
            return "Не удалось скачать файл с Mail.ru. Проверьте интернет и попробуйте позже "
                    + "или возьмите APK с флешки.";
        }
        if (containsAny(lower, "http ", "https://", "status code", "status=", " 404", " 403",
                " 500", " 502", " 503", "html<", "<!doctype")) {
            return "Не удалось скачать файл. Проверьте интернет или возьмите APK с флешки.";
        }
        if (containsAny(lower, "unknownhost", "no address associated", "network is unreachable",
                "failed to connect", "connection refused", "connection timed out",
                "unable to resolve host", "econnrefused", "enotfound", "sockettimeout",
                "sslhandshake", "cleartext")) {
            return "Нет связи с сетью. Проверьте Wi‑Fi на головном устройстве и попробуйте позже.";
        }
        if (containsAny(lower, "timeout", "timed out", "не ответила", "не ответил")) {
            return "Операция слишком долго не отвечает. Подождите или перезагрузите головное устройство "
                    + "и повторите.";
        }
        if (containsAny(lower, "json", "parse", "malformed", "unexpected end", "syntax")) {
            return "Файл каталога или ответа повреждён. Попробуйте позже или возьмите APK с флешки.";
        }
        if (containsAny(lower, "rootsvc reboot failed", "power.reboot")) {
            return "Не удалось перезагрузить головное устройство. Перезагрузите его вручную.";
        }
        if (containsAny(lower, "rootsvc script failed", "rootsvc rejected", "fail rootsvc",
                "rootsvc")) {
            return "Root-служба не выполнила команду. Нажмите «Установить / обновить root-службу» "
                    + "и повторите действие.";
        }
        if (containsAny(lower, "уже выполняется другая команда")) {
            return "Сейчас выполняется другая команда. Дождитесь окончания или перезагрузите ГУ.";
        }
        if (containsAny(lower, "нет записи", "нет папки для обоев",
                "не удалось записать", "не удалось сохранить")) {
            return "Не удалось записать файлы на карту памяти. Освободите место и повторите.";
        }
        if (containsAny(lower, "картинка не читается")) {
            return "Эту картинку не удалось открыть. Выберите другой jpg, png или webp.";
        }
        if (containsAny(lower, "файл не читается как apk")) {
            return "Этот файл не похож на программу установки. Выберите APK лаунчера DCL.";
        }
        if (containsAny(lower, "это не dcl")) {
            return "Выбран не лаунчер DCL. Нужен файл Dashing Club Launcher.";
        }
        if (containsAny(lower, "не удалось прочитать подпись")) {
            return "Не удалось проверить файл APK. Скачайте лаунчер заново и выберите его снова.";
        }
        if (containsAny(lower, "команда прервалась")) {
            return "Команда оборвалась. Можно начать заново.";
        }
        if (containsAny(lower, "команда не ответила")) {
            return "Команда слишком долго не отвечает. Если установка ещё идёт — закройте программу "
                    + "и откройте снова. Иначе перезагрузите ГУ и повторите.";
        }
        if (looksTechnical(text)) {
            return generic();
        }
        // Already short Russian without paths/jargon — keep.
        if (text.length() <= 220 && !text.contains("/") && !text.contains("Exception")) {
            return text;
        }
        return generic();
    }

    static String forFailCode(String code) {
        if (code == null) return null;
        String c = code.trim();
        if (c.startsWith("FAIL ")) c = c.substring(5).trim();
        if (c.startsWith("fail ")) c = c.substring(5).trim();
        int sp = c.indexOf(' ');
        if (sp > 0) c = c.substring(0, sp);
        if (c.length() == 0) return null;

        if ("stage".equals(c)) {
            return "Не удалось подготовить файлы установки. Проверьте свободное место на карте памяти.";
        }
        if ("install_dcl".equals(c)) {
            return "Не удалось установить лаунчер DCL. Выберите другой APK или удалите старый DCL и повторите.";
        }
        if ("uninstall".equals(c)) {
            return "Не удалось удалить старый DCL. Перезагрузите ГУ и попробуйте снова.";
        }
        if ("no_dcl".equals(c)) {
            return "Лаунчер DCL не установлен. Сначала выполните установку.";
        }
        if ("rootsvc".equals(c)) {
            return "Не удалось поставить root-службу. Повторите или нажмите «Установить / обновить root-службу».";
        }
        if ("uninstall_usb".equals(c)) {
            return "Не удалось удалить старую программу флешек. Повторите позже.";
        }
        if ("dealer_flag".equals(c)) {
            return "Не удалось переключить режим дилера. Освободите место на карте и повторите.";
        }
        if ("home".equals(c) || "home_check".equals(c)) {
            return "Не удалось назначить домашний экран. Повторите настройку установленного DCL.";
        }
        if ("enable_launcher".equals(c)) {
            return "Не удалось вернуть штатный лаунчер. Перезагрузите ГУ и повторите.";
        }
        if ("freeform".equals(c) || "policy_control".equals(c)) {
            return "Не удалось применить системные настройки экрана. Повторите настройку.";
        }
        if ("notification".equals(c) || "accessibility".equals(c)) {
            return "Не удалось выдать разрешения лаунчеру. Нажмите «Выдать разрешения».";
        }
        if ("compile".equals(c)) {
            return "Не удалось подготовить код лаунчера. Подождите и нажмите «Скомпилировать DCL».";
        }
        if ("wallpaper".equals(c) || "wallpaper_check".equals(c)) {
            return "Не удалось поставить обои. Выберите картинку снова и повторите.";
        }
        if (c.startsWith("grant_") || c.startsWith("appops_")) {
            return "Не удалось выдать нужное разрешение. Нажмите «Выдать разрешения» или повторите установку.";
        }
        if (c.startsWith("hide_")) {
            return "Не удалось скрыть выбранное приложение. Повторите скрытие или перезагрузите ГУ.";
        }
        if ("put".equals(c) || c.startsWith("put")) {
            return "Не удалось записать системную настройку. Повторите действие.";
        }
        return "Операция не выполнена. Попробуйте ещё раз. Если снова не выйдет — перезагрузите ГУ.";
    }

    static String extractFailCode(String text) {
        if (text == null) return null;
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.startsWith("FAIL ") || line.startsWith("fail ")) {
                return line;
            }
            if (line.startsWith("OK")) continue;
            if (line.startsWith("STEP ") || line.startsWith("WARN ")) continue;
        }
        if (text.startsWith("FAIL ") || text.startsWith("fail ")) return text.trim();
        return null;
    }

    private static boolean looksTechnical(String text) {
        String lower = text.toLowerCase();
        return containsAny(lower,
                "exception", "stacktrace", "at vad.", "at android.", "caused by",
                "errno", "eacces", "permission denial", "nullpointer",
                "illegalstate", "jsonexception", "http/", "httpd",
                "/sdcard/dcl_", "dumpsys", "pm install", "app_process",
                "mb_daemon", "autorun.sh");
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (int i = 0; i < needles.length; i++) {
            if (haystack.contains(needles[i])) return true;
        }
        return false;
    }

    private static String generic() {
        return "Что-то пошло не так. Попробуйте ещё раз. Если снова не выйдет — перезагрузите "
                + "головное устройство.";
    }
}
