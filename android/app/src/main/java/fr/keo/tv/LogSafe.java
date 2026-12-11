package fr.keo.tv;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Utilitaire de journalisation sécurisée : masque automatiquement les identifiants,
 * mots de passe, jetons JWT, en-têtes Authorization et chemins Xtream avant
 * d'écrire dans logcat ou d'afficher un message d'erreur technique.
 */
public final class LogSafe {

    private static final String REDACTED = "***";
    private static final int MAX_CAUSE_DEPTH = 8;

    private static final Pattern AUTH_HEADER_PATTERN = Pattern.compile(
            "(?i)(Authorization\\s*:\\s*(?:(?:Bearer|Basic|Token|Digest)\\s+)?)([^\\r\\n,;]+)"
    );
    private static final Pattern BEARER_PATTERN = Pattern.compile(
            "(?i)\\b(Bearer\\s+)([A-Za-z0-9._~+/=-]{6,})"
    );
    private static final Pattern JWT_PATTERN = Pattern.compile(
            "eyJ[A-Za-z0-9_-]{6,}\\.[A-Za-z0-9_-]{6,}(?:\\.[A-Za-z0-9_-]*)?"
    );
    private static final Pattern URL_USERINFO_PATTERN = Pattern.compile(
            "(?i)((?:https?|rtsp|rtmp)://)([^/\\s@:]+):([^/\\s@]+)@"
    );
    private static final Pattern XTREAM_MEDIA_PATH_PATTERN = Pattern.compile(
            "(?i)((?:https?|rtsp|rtmp)://[^/\\s]+/(?:live|movie|series|timeshift)/)([^/\\s?&#]+)/([^/\\s?&#]+)(?=/)"
    );
    private static final Pattern JSON_SECRET_PATTERN = Pattern.compile(
            "(?i)(\"(?:username|password|user|pass|pwd|access_token|refresh_token|token|apikey|api_key|key|secret)\"\\s*:\\s*\")([^\"]*)(\")"
    );
    private static final Pattern QUERY_PARAM_PATTERN = Pattern.compile(
            "(?i)((?:^|[?&;,\\s])(?:username|password|user|pass|pwd|access_token|refresh_token|token|apikey|api_key|key|secret)\\s*[=:]\\s*)([^\\s&;,\"'\\]\\)\\}]+)"
    );

    private LogSafe() {}

    /** Masque tous les secrets connus dans une chaîne sans altérer un texte normal. */
    public static String redact(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String out = AUTH_HEADER_PATTERN.matcher(text).replaceAll("$1" + REDACTED);
        out = BEARER_PATTERN.matcher(out).replaceAll("$1" + REDACTED);
        out = JWT_PATTERN.matcher(out).replaceAll(REDACTED);
        out = URL_USERINFO_PATTERN.matcher(out).replaceAll("$1" + REDACTED + ":" + REDACTED + "@");
        out = XTREAM_MEDIA_PATH_PATTERN.matcher(out).replaceAll("$1" + REDACTED + "/" + REDACTED);
        out = JSON_SECRET_PATTERN.matcher(out).replaceAll("$1" + REDACTED + "$3");
        out = QUERY_PARAM_PATTERN.matcher(out).replaceAll("$1" + REDACTED);
        return out;
    }

    /** Formate une exception (type + message masqué + causes, ou stack trace masquée en debug). */
    public static String formatThrowable(Throwable t, boolean includeStackTrace) {
        if (t == null) {
            return "";
        }
        if (includeStackTrace) {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            t.printStackTrace(pw);
            pw.flush();
            return redact(sw.toString());
        }

        StringBuilder sb = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < MAX_CAUSE_DEPTH && seen.add(cur)) {
            if (depth > 0) {
                sb.append(" | cause: ");
            }
            sb.append(cur.getClass().getSimpleName());
            String msg = cur.getMessage();
            if (msg != null && !msg.trim().isEmpty()) {
                sb.append(": ").append(redact(msg));
            }
            cur = cur.getCause();
            depth++;
        }
        return sb.toString();
    }

    private static String buildMessage(String msg, Throwable t) {
        String safeMsg = redact(msg);
        if (t == null) {
            return safeMsg;
        }
        String formatted = formatThrowable(t, BuildConfig.DEBUG);
        if (formatted.isEmpty()) {
            return safeMsg;
        }
        return safeMsg.isEmpty() ? formatted : (safeMsg + " [" + formatted + "]");
    }

    public static void d(String tag, String msg) {
        android.util.Log.d(tag, redact(msg));
    }

    public static void d(String tag, String msg, Throwable t) {
        android.util.Log.d(tag, buildMessage(msg, t));
    }

    public static void w(String tag, String msg) {
        android.util.Log.w(tag, redact(msg));
    }

    public static void w(String tag, String msg, Throwable t) {
        android.util.Log.w(tag, buildMessage(msg, t));
    }

    public static void e(String tag, String msg) {
        android.util.Log.e(tag, redact(msg));
    }

    public static void e(String tag, String msg, Throwable t) {
        android.util.Log.e(tag, buildMessage(msg, t));
    }
}
