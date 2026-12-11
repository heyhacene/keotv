package fr.keo.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gestionnaire centralisé de l'authentification et de la synchronisation Cloud Supabase Auth
 * (isolée par RLS auth.uid() = id) avec exécuteur partagé.
 */
public final class CloudSyncManager {

    private static final String TAG = "CloudSyncManager";
    private static final String PREFS_NAME = "keotv_prefs";

    public static final String SUPABASE_URL = "https://qvfmfstwrkcerzlbemzb.supabase.co";
    public static final String SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InF2Zm1mc3R3cmtjZXJ6bGJlbXpiIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTIwNjE1NDksImV4cCI6MjEwNzYzNzU0OX0.-VCES2YX_FDjWct12sTgTaDtfqnqUfXfPcMS39UmRBs";
    public static final String PRIVACY_POLICY_URL = "https://keotv.vercel.app/privacy";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    public static final class UpsertResult {
        public final boolean ok;
        public final int httpCode;
        public final String error;

        UpsertResult(boolean ok, int httpCode, String error) {
            this.ok = ok;
            this.httpCode = httpCode;
            this.error = error;
        }
    }

    public static final class DeleteResult {
        public final boolean ok;
        public final String error;

        DeleteResult(boolean ok, String error) {
            this.ok = ok;
            this.error = error;
        }
    }

    private CloudSyncManager() {}

    public static void runAsync(Runnable task) {
        if (task != null) {
            EXECUTOR.execute(task);
        }
    }

    static String readStreamSafe(InputStream is) {
        if (is == null) return "";
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    static String extractSupabaseError(String rawBody, int httpCode) {
        if (rawBody != null && !rawBody.isEmpty()) {
            try {
                JsonObject errObj = JsonParser.parseString(rawBody).getAsJsonObject();
                if (errObj.has("error_description") && !errObj.get("error_description").isJsonNull()) {
                    return errObj.get("error_description").getAsString();
                }
                if (errObj.has("msg") && !errObj.get("msg").isJsonNull()) {
                    return errObj.get("msg").getAsString();
                }
                if (errObj.has("message") && !errObj.get("message").isJsonNull()) {
                    return errObj.get("message").getAsString();
                }
            } catch (Exception ignored) {
                // ignoré volontairement : corps d'erreur non JSON, repli sur le texte brut
            }
            if (rawBody.length() <= 140) return rawBody;
            return rawBody.substring(0, 140) + "...";
        }
        return "Erreur HTTP " + httpCode;
    }

    public static boolean hasActiveSession(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String cloudUser = prefs.getString("cloud_username", "");
        return !cloudUser.isEmpty()
                && !prefs.getString("cloud_user_id", "").isEmpty()
                && (!prefs.getString("cloud_access_token", "").isEmpty()
                    || !prefs.getString("cloud_refresh_token", "").isEmpty());
    }

    public static void clearLocalSession(Context context) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .remove("cloud_username")
                .remove("cloud_password")
                .remove("cloud_user_id")
                .remove("cloud_access_token")
                .remove("cloud_refresh_token")
                .remove("cloud_token_expires_at")
                .apply();
    }

    // Returns { accessToken, userId, errorOrSignal }
    public static String[] authenticate(Context context, String email, String password, boolean isSignUp) {
        try {
            String cleanEmail = email != null ? email.trim().toLowerCase() : "";
            String cleanPass = password != null ? password.trim() : "";
            if (cleanEmail.isEmpty() || !cleanEmail.contains("@")) {
                return new String[]{null, null, "Veuillez saisir une adresse email valide."};
            }
            if (cleanPass.length() < 6) {
                return new String[]{null, null, "Le mot de passe doit comporter au moins 6 caractères."};
            }

            String endpoint = isSignUp
                    ? SUPABASE_URL + "/auth/v1/signup"
                    : SUPABASE_URL + "/auth/v1/token?grant_type=password";

            JsonObject body = new JsonObject();
            body.addProperty("email", cleanEmail);
            body.addProperty("password", cleanPass);

            HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            conn.setDoOutput(true);
            conn.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));

            int code = conn.getResponseCode();
            String respStr = readStreamSafe(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            conn.disconnect();
            if (code < 200 || code >= 300) {
                return new String[]{null, null, extractSupabaseError(respStr, code)};
            }

            JsonObject obj = JsonParser.parseString(respStr).getAsJsonObject();
            String accessToken = obj.has("access_token") && !obj.get("access_token").isJsonNull()
                    ? obj.get("access_token").getAsString() : "";
            String refreshToken = obj.has("refresh_token") && !obj.get("refresh_token").isJsonNull()
                    ? obj.get("refresh_token").getAsString() : "";
            long expiresIn = obj.has("expires_in") && !obj.get("expires_in").isJsonNull()
                    ? obj.get("expires_in").getAsLong() : 3600L;
            String userId = "";
            if (obj.has("user") && obj.get("user").isJsonObject()) {
                JsonObject uObj = obj.getAsJsonObject("user");
                if (uObj.has("id") && !uObj.get("id").isJsonNull()) {
                    userId = uObj.get("id").getAsString();
                }
            }

            if (isSignUp && accessToken.isEmpty()) {
                return new String[]{null, null, "CONFIRM_EMAIL"};
            }
            if (accessToken.isEmpty() || userId.isEmpty()) {
                return new String[]{null, null, "Session Supabase invalide."};
            }

            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .putString("cloud_username", cleanEmail)
                    .putString("cloud_user_id", userId)
                    .putString("cloud_access_token", SecureVault.encrypt(accessToken))
                    .putString("cloud_refresh_token", SecureVault.encrypt(refreshToken))
                    .putLong("cloud_token_expires_at", System.currentTimeMillis() + (expiresIn * 1000L))
                    .remove("cloud_password")
                    .apply();

            return new String[]{accessToken, userId, null};
        } catch (Exception e) {
            return new String[]{null, null, e.getMessage() != null ? LogSafe.redact(e.getMessage()) : "Erreur réseau"};
        }
    }

    // Returns { accessToken, userId } or null if not logged in / refresh failed
    public static String[] ensureValidSession(Context context, boolean forceRefresh) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String rawAccess = prefs.getString("cloud_access_token", "");
        String rawRefresh = prefs.getString("cloud_refresh_token", "");
        String accessToken = SecureVault.decrypt(rawAccess);
        String refreshToken = SecureVault.decrypt(rawRefresh);
        String userId = prefs.getString("cloud_user_id", "");
        long expiresAt = prefs.getLong("cloud_token_expires_at", 0L);

        boolean needsAccessMigrate = !rawAccess.isEmpty() && !SecureVault.isEncrypted(rawAccess);
        boolean needsRefreshMigrate = !rawRefresh.isEmpty() && !SecureVault.isEncrypted(rawRefresh);
        if (needsAccessMigrate || needsRefreshMigrate) {
            SharedPreferences.Editor migEd = prefs.edit();
            if (needsAccessMigrate) migEd.putString("cloud_access_token", SecureVault.encrypt(accessToken));
            if (needsRefreshMigrate) migEd.putString("cloud_refresh_token", SecureVault.encrypt(refreshToken));
            migEd.apply();
        }

        if (!forceRefresh && !accessToken.isEmpty() && !userId.isEmpty()
                && System.currentTimeMillis() < (expiresAt - 60000L)) {
            return new String[]{accessToken, userId};
        }

        if (refreshToken.isEmpty()) {
            return null;
        }

        try {
            JsonObject body = new JsonObject();
            body.addProperty("refresh_token", refreshToken);

            HttpURLConnection conn = (HttpURLConnection) new URL(SUPABASE_URL + "/auth/v1/token?grant_type=refresh_token").openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            conn.setDoOutput(true);
            conn.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                conn.disconnect();
                return null;
            }
            String respStr = readStreamSafe(conn.getInputStream());
            conn.disconnect();
            JsonObject obj = JsonParser.parseString(respStr).getAsJsonObject();
            String newAccess = obj.has("access_token") && !obj.get("access_token").isJsonNull()
                    ? obj.get("access_token").getAsString() : "";
            String newRefresh = obj.has("refresh_token") && !obj.get("refresh_token").isJsonNull()
                    ? obj.get("refresh_token").getAsString() : refreshToken;
            long expiresIn = obj.has("expires_in") && !obj.get("expires_in").isJsonNull()
                    ? obj.get("expires_in").getAsLong() : 3600L;
            String newUid = userId;
            if (obj.has("user") && obj.get("user").isJsonObject()) {
                JsonObject uObj = obj.getAsJsonObject("user");
                if (uObj.has("id") && !uObj.get("id").isJsonNull()) {
                    newUid = uObj.get("id").getAsString();
                }
            }

            if (newAccess.isEmpty() || newUid.isEmpty()) return null;

            prefs.edit()
                    .putString("cloud_user_id", newUid)
                    .putString("cloud_access_token", SecureVault.encrypt(newAccess))
                    .putString("cloud_refresh_token", SecureVault.encrypt(newRefresh))
                    .putLong("cloud_token_expires_at", System.currentTimeMillis() + (expiresIn * 1000L))
                    .remove("cloud_password")
                    .apply();

            return new String[]{newAccess, newUid};
        } catch (Exception e) {
            LogSafe.w(TAG, "Supabase token refresh failed", e);
            return null;
        }
    }

    public static JsonArray fetchUserProfile(Context context, String[] session) throws Exception {
        String accessToken = session[0];
        String userId = session[1];
        String urlStr = SUPABASE_URL + "/rest/v1/keotv_users?id=eq." + URLEncoder.encode(userId, "UTF-8") + "&select=*";

        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
            conn.setRequestProperty("Authorization", "Bearer " + accessToken);
            conn.setRequestProperty("Accept", "application/json");

            int code = conn.getResponseCode();
            if (code == 401 && attempt == 0) {
                conn.disconnect();
                String[] refreshed = ensureValidSession(context, true);
                if (refreshed != null) {
                    accessToken = refreshed[0];
                    session[0] = refreshed[0];
                    session[1] = refreshed[1];
                    continue;
                }
            }
            if (code != 200) {
                String errBody = readStreamSafe(conn.getErrorStream());
                conn.disconnect();
                throw new Exception(extractSupabaseError(errBody, code));
            }
            String respStr = readStreamSafe(conn.getInputStream());
            conn.disconnect();
            return JsonParser.parseString(respStr).getAsJsonArray();
        }
        throw new Exception("Session expirée (HTTP 401)");
    }

    public static UpsertResult upsertUserProfile(Context context, String[] session, JsonObject payload) throws Exception {
        byte[] out = payload.toString().getBytes(StandardCharsets.UTF_8);
        String urlStr = SUPABASE_URL + "/rest/v1/keotv_users?on_conflict=id";

        int code = -1;
        String respErr = "";
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
            conn.setRequestProperty("Authorization", "Bearer " + session[0]);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Prefer", "resolution=merge-duplicates,return=representation");
            conn.setDoOutput(true);
            conn.getOutputStream().write(out);

            code = conn.getResponseCode();
            if (code == 401 && attempt == 0) {
                conn.disconnect();
                String[] refreshed = ensureValidSession(context, true);
                if (refreshed != null) {
                    session[0] = refreshed[0];
                    session[1] = refreshed[1];
                    continue;
                }
            }
            if (code < 200 || code >= 300) {
                respErr = extractSupabaseError(readStreamSafe(conn.getErrorStream()), code);
            }
            conn.disconnect();
            break;
        }
        return new UpsertResult(code >= 200 && code < 300, code, respErr);
    }

    public static DeleteResult deleteOwnAccount(Context context) {
        try {
            String[] session = ensureValidSession(context, false);
            if (session == null) {
                return new DeleteResult(false, "Session expirée : reconnectez-vous pour supprimer votre compte.");
            }

            // 1. Tenter la RPC complète (supprime keotv_users + auth.users)
            String rpcUrl = SUPABASE_URL + "/rest/v1/rpc/delete_own_account";
            for (int attempt = 0; attempt < 2; attempt++) {
                HttpURLConnection conn = (HttpURLConnection) new URL(rpcUrl).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
                conn.setRequestProperty("Authorization", "Bearer " + session[0]);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write("{}".getBytes(StandardCharsets.UTF_8));

                int code = conn.getResponseCode();
                if (code == 401 && attempt == 0) {
                    conn.disconnect();
                    String[] refreshed = ensureValidSession(context, true);
                    if (refreshed != null) {
                        session = refreshed;
                        continue;
                    }
                }
                if (code >= 200 && code < 300) {
                    conn.disconnect();
                    clearLocalSession(context);
                    return new DeleteResult(true, null);
                }
                if (code == 404) {
                    // Fallback si la RPC n'est pas encore déployée côté SQL : supprimer la ligne protégée par RLS
                    conn.disconnect();
                    break;
                }
                String err = extractSupabaseError(readStreamSafe(conn.getErrorStream()), code);
                conn.disconnect();
                return new DeleteResult(false, err);
            }

            String delUrl = SUPABASE_URL + "/rest/v1/keotv_users?id=eq." + URLEncoder.encode(session[1], "UTF-8");
            HttpURLConnection delConn = (HttpURLConnection) new URL(delUrl).openConnection();
            delConn.setRequestMethod("DELETE");
            delConn.setConnectTimeout(10000);
            delConn.setReadTimeout(15000);
            delConn.setRequestProperty("apikey", SUPABASE_ANON_KEY);
            delConn.setRequestProperty("Authorization", "Bearer " + session[0]);
            int delCode = delConn.getResponseCode();
            if (delCode >= 200 && delCode < 300) {
                delConn.disconnect();
                clearLocalSession(context);
                return new DeleteResult(true, null);
            }
            String err = extractSupabaseError(readStreamSafe(delConn.getErrorStream()), delCode);
            delConn.disconnect();
            return new DeleteResult(false, err);
        } catch (Exception e) {
            return new DeleteResult(false, e.getMessage() != null ? LogSafe.redact(e.getMessage()) : "Erreur réseau");
        }
    }

    public static List<String> parseIdListFromJson(JsonObject userObj, String field) {
        List<String> out = new ArrayList<>();
        if (userObj == null || !userObj.has(field) || userObj.get(field).isJsonNull()) return out;
        try {
            JsonElement el = userObj.get(field);
            if (el.isJsonArray()) {
                JsonArray arr = el.getAsJsonArray();
                for (int i = 0; i < arr.size(); i++) {
                    if (!arr.get(i).isJsonNull()) {
                        String val = arr.get(i).getAsString();
                        if (val != null && !val.isEmpty()) out.add(val);
                    }
                }
            } else if (el.isJsonObject()) {
                for (String key : el.getAsJsonObject().keySet()) {
                    if (key != null && !key.isEmpty()) out.add(key);
                }
            }
        } catch (Exception e) {
            LogSafe.w(TAG, "Error parsing list field " + field, e);
        }
        return out;
    }

    public static Set<String> mergeCloudAndLocalIds(Collection<String> local,
                                                    Collection<String> pending,
                                                    Collection<String> cloud) {
        Set<String> merged = new HashSet<>();
        if (local != null) for (String s : local) if (s != null && !s.isEmpty()) merged.add(s);
        if (pending != null) for (String s : pending) if (s != null && !s.isEmpty()) merged.add(s);
        if (cloud != null) for (String s : cloud) if (s != null && !s.isEmpty()) merged.add(s);
        return merged;
    }
}
