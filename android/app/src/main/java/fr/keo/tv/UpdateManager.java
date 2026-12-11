package fr.keo.tv;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UpdateManager {

    private static final String TAG = "KeoUpdate";
    private static final String RELEASES_API = "https://api.github.com/repos/heyhacene/keotv/releases/latest";
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    static final class ReleaseInfo {
        final int remoteBuild;
        final String apkUrl;
        final String sha256Url;

        ReleaseInfo(int remoteBuild, String apkUrl, String sha256Url) {
            this.remoteBuild = remoteBuild;
            this.apkUrl = apkUrl;
            this.sha256Url = sha256Url;
        }
    }

    private static boolean isActivitySafe(Context context) {
        if (context instanceof Activity) {
            Activity act = (Activity) context;
            return !act.isFinishing() && !act.isDestroyed();
        }
        return context != null;
    }

    public static void checkForUpdates(final Context context, final boolean manualCheck) {
        if (!isActivitySafe(context)) return;

        if (!BuildConfig.ENABLE_SELF_UPDATE) {
            if (!manualCheck) return;
            try {
                Intent marketIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + context.getPackageName()));
                context.startActivity(marketIntent);
            } catch (Exception e) {
                try {
                    Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + context.getPackageName()));
                    context.startActivity(webIntent);
                } catch (Exception ignored) {
                    postToast(context, "Mises à jour gérées par Google Play Store.");
                }
            }
            return;
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    int currentBuild = getAppVersionCode(context);

                    URL url = new URL(RELEASES_API);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setRequestProperty("User-Agent", "KeoTV-AndroidTV");
                    conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(10000);

                    if (conn.getResponseCode() != 200) {
                        if (manualCheck) {
                            postToast(context, "Impossible de vérifier les mises à jour (Serveur HTTP " + conn.getResponseCode() + ")");
                        }
                        return;
                    }

                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                    reader.close();
                    conn.disconnect();

                    ReleaseInfo release = parseReleaseJson(sb.toString());
                    final int finalRemoteBuild = release.remoteBuild;
                    final String finalApkUrl = release.apkUrl;
                    final String finalShaUrl = release.sha256Url;

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isActivitySafe(context)) return;

                            try {
                                if (isUpdateAvailable(currentBuild, finalRemoteBuild, finalApkUrl)) {
                                    showUpdateAvailableDialog(context, currentBuild, finalRemoteBuild, finalApkUrl, finalShaUrl);
                                } else if (manualCheck) {
                                    new AlertDialog.Builder(context)
                                            .setTitle(context.getString(R.string.ota_uptodate_title))
                                            .setMessage(context.getString(R.string.ota_uptodate_msg, currentBuild))
                                            .setPositiveButton("OK", null)
                                            .show();
                                }
                            } catch (Throwable t) {
                                LogSafe.e(TAG, "Error displaying update dialog", t);
                            }
                        }
                    });

                } catch (final Exception e) {
                    if (manualCheck) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isActivitySafe(context)) {
                                    Toast.makeText(context, context.getString(R.string.ota_check_error, LogSafe.redact(e.getMessage())), Toast.LENGTH_LONG).show();
                                }
                            }
                        });
                    }
                }
            }
        });
    }

    static ReleaseInfo parseReleaseJson(String jsonBody) {
        if (jsonBody == null || jsonBody.trim().isEmpty()) {
            return new ReleaseInfo(-1, null, null);
        }
        JsonObject releaseObj = JsonParser.parseString(jsonBody).getAsJsonObject();
        String tagName = releaseObj.has("tag_name") && !releaseObj.get("tag_name").isJsonNull()
                ? releaseObj.get("tag_name").getAsString() : "";
        String releaseName = releaseObj.has("name") && !releaseObj.get("name").isJsonNull()
                ? releaseObj.get("name").getAsString() : "";

        int remoteBuild = extractBuildNumber(tagName);
        if (remoteBuild <= 0) {
            remoteBuild = extractBuildNumber(releaseName);
        }

        String apkDownloadUrl = null;
        String apkAssetName = null;
        String exactShaUrl = null;
        String buildShaUrl = null;
        String genericShaUrl = null;
        if (releaseObj.has("assets") && releaseObj.get("assets").isJsonArray()) {
            JsonArray assets = releaseObj.getAsJsonArray("assets");
            for (JsonElement el : assets) {
                if (!el.isJsonObject()) continue;
                JsonObject asset = el.getAsJsonObject();
                String name = asset.has("name") && !asset.get("name").isJsonNull() ? asset.get("name").getAsString() : "";
                String downloadUrl = asset.has("browser_download_url") && !asset.get("browser_download_url").isJsonNull()
                        ? asset.get("browser_download_url").getAsString() : null;
                if (downloadUrl == null || !downloadUrl.startsWith("https://")) continue;

                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".apk")) {
                    if (apkDownloadUrl == null || name.startsWith("KeoTV-Build-")) {
                        apkDownloadUrl = downloadUrl;
                        apkAssetName = name;
                    }
                } else if (lower.endsWith(".sha256")) {
                    if (name.startsWith("KeoTV-Build-")) {
                        buildShaUrl = downloadUrl;
                    } else if ("KeoTV.apk.sha256".equalsIgnoreCase(name)) {
                        genericShaUrl = downloadUrl;
                    }
                }
            }
            if (apkAssetName != null) {
                String wanted = apkAssetName + ".sha256";
                for (JsonElement el : assets) {
                    if (!el.isJsonObject()) continue;
                    JsonObject asset = el.getAsJsonObject();
                    String name = asset.has("name") && !asset.get("name").isJsonNull() ? asset.get("name").getAsString() : "";
                    String downloadUrl = asset.has("browser_download_url") && !asset.get("browser_download_url").isJsonNull()
                            ? asset.get("browser_download_url").getAsString() : null;
                    if (downloadUrl != null && downloadUrl.startsWith("https://") && wanted.equalsIgnoreCase(name)) {
                        exactShaUrl = downloadUrl;
                        break;
                    }
                }
            }
        }

        String shaUrl = exactShaUrl != null ? exactShaUrl : (buildShaUrl != null ? buildShaUrl : genericShaUrl);
        return new ReleaseInfo(remoteBuild, apkDownloadUrl, shaUrl);
    }

    static boolean isUpdateAvailable(int currentBuild, int remoteBuild, String apkUrl) {
        return remoteBuild > currentBuild && apkUrl != null && !apkUrl.isEmpty();
    }

    static int extractBuildNumber(String text) {
        if (text == null) return -1;
        Pattern p = Pattern.compile("(?i)(?:build[._\\s-]+|build\\.)(\\d+)");
        Matcher m = p.matcher(text);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignored) {
                // ignoré volontairement : numéro de build non entier dans le tag
            }
        }
        return -1;
    }

    public static int getAppVersionCode(Context context) {
        try {
            PackageInfo pInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pInfo.versionCode;
        } catch (Exception e) {
            return 148;
        }
    }

    private static void showUpdateAvailableDialog(final Context context, final int currentBuild, final int newBuild, final String downloadUrl, final String sha256Url) {
        if (!isActivitySafe(context)) return;

        try {
            new AlertDialog.Builder(context)
                    .setTitle(context.getString(R.string.ota_title))
                    .setMessage(context.getString(R.string.ota_msg, newBuild, currentBuild))
                    .setPositiveButton(context.getString(R.string.ota_install_btn), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            downloadAndInstallApk(context, downloadUrl, sha256Url, newBuild);
                        }
                    })
                    .setNegativeButton(context.getString(R.string.ota_later_btn), null)
                    .show();
        } catch (Throwable t) {
            LogSafe.e(TAG, "showUpdateAvailableDialog failed", t);
        }
    }

    private static HttpURLConnection openHttpsWithRedirects(String rawUrl, int connectTimeoutMs, int readTimeoutMs) throws Exception {
        String currentUrl = rawUrl;
        for (int hop = 0; hop <= 5; hop++) {
            if (currentUrl == null || !currentUrl.startsWith("https://")) {
                throw new SecurityException("URL non sécurisée (HTTPS requis) pour la mise à jour.");
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(currentUrl).openConnection();
            conn.setRequestProperty("User-Agent", "KeoTV-AndroidTV");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new Exception("Redirection invalide lors du téléchargement.");
                }
                currentUrl = location.startsWith("/") ? new URL(new URL(currentUrl), location).toString() : location;
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new Exception("Serveur HTTP " + code);
            }
            return conn;
        }
        throw new Exception("Trop de redirections HTTP lors du téléchargement.");
    }

    static String parseSha256Hex(String rawText) throws Exception {
        if (rawText == null) {
            throw new Exception("Format d'empreinte SHA-256 invalide.");
        }
        Matcher m = Pattern.compile("([a-fA-F0-9]{64})").matcher(rawText);
        if (!m.find()) {
            throw new Exception("Format d'empreinte SHA-256 invalide.");
        }
        return m.group(1).toLowerCase(Locale.ROOT);
    }

    private static String fetchExpectedSha256(String sha256Url) throws Exception {
        if (sha256Url == null || sha256Url.isEmpty()) {
            throw new SecurityException("Empreinte SHA-256 absente de la release — installation annulée par sécurité.");
        }
        HttpURLConnection conn = openHttpsWithRedirects(sha256Url, 10000, 15000);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return parseSha256Hex(sb.toString());
        } finally {
            conn.disconnect();
        }
    }

    static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    static String computeFileSha256(File file) throws Exception {
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = in.read(buffer)) != -1) {
                sha256.update(buffer, 0, count);
            }
        }
        return bytesToHex(sha256.digest());
    }

    static void verifyApkSha256OrDelete(File apkFile, String actualHash, String expectedHash) throws SecurityException {
        if (actualHash == null || expectedHash == null || actualHash.isEmpty() || expectedHash.isEmpty()
                || !MessageDigest.isEqual(
                        actualHash.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8),
                        expectedHash.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8))) {
            if (apkFile != null && apkFile.exists()) {
                apkFile.delete();
            }
            throw new SecurityException("Vérification d'intégrité SHA-256 échouée : fichier altéré ou corrompu.");
        }
    }

    static boolean isValidApkFile(File apkFile) {
        return apkFile != null && apkFile.exists() && apkFile.length() >= 100000;
    }

    private static void downloadAndInstallApk(final Context context, final String downloadUrl, final String sha256Url, final int newBuild) {
        if (!isActivitySafe(context)) return;

        final ProgressDialog progress = new ProgressDialog(context);
        progress.setTitle(context.getString(R.string.ota_dl_title, newBuild));
        progress.setMessage(context.getString(R.string.ota_dl_msg));
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setProgress(0);
        progress.setCancelable(false);
        try {
            progress.show();
        } catch (Throwable t) {
            LogSafe.e(TAG, "Failed to show progress dialog", t);
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                File outputFile = null;
                HttpURLConnection conn = null;
                try {
                    String expectedHash = fetchExpectedSha256(sha256Url);

                    // Internal cache is always available and safe
                    File cacheDir = context.getCacheDir();
                    outputFile = new File(cacheDir, "KeoTV-update.apk");
                    if (outputFile.exists()) {
                        outputFile.delete();
                    }

                    conn = openHttpsWithRedirects(downloadUrl, 15000, 30000);
                    int totalSize = conn.getContentLength();
                    MessageDigest sha256 = MessageDigest.getInstance("SHA-256");

                    try (InputStream in = new BufferedInputStream(conn.getInputStream());
                         FileOutputStream out = new FileOutputStream(outputFile)) {
                        byte[] buffer = new byte[16384];
                        int count;
                        long downloaded = 0;

                        while ((count = in.read(buffer)) != -1) {
                            sha256.update(buffer, 0, count);
                            out.write(buffer, 0, count);
                            downloaded += count;
                            if (totalSize > 0) {
                                final int percent = (int) ((downloaded * 100) / totalSize);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (progress.isShowing()) {
                                            progress.setProgress(percent);
                                        }
                                    }
                                });
                            }
                        }
                        out.flush();
                    }
                    conn.disconnect();
                    conn = null;

                    String actualHash = bytesToHex(sha256.digest());
                    verifyApkSha256OrDelete(outputFile, actualHash, expectedHash);

                    final File finalApk = outputFile;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                if (progress.isShowing()) progress.dismiss();
                            } catch (Throwable ignored) {
                                // ignoré volontairement : fermeture sûre de la boîte de progression
                            }

                            if (isActivitySafe(context)) {
                                triggerPackageInstaller(context, finalApk);
                            }
                        }
                    });

                } catch (final Exception e) {
                    if (conn != null) {
                        try { conn.disconnect(); } catch (Throwable ignored) {
                            // ignoré volontairement : fermeture de la connexion HTTP après échec
                        }
                    }
                    if (outputFile != null && outputFile.exists()) {
                        outputFile.delete();
                    }
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                if (progress.isShowing()) progress.dismiss();
                            } catch (Throwable ignored) {
                                // ignoré volontairement : fermeture sûre de la boîte de progression après erreur
                            }

                            if (isActivitySafe(context)) {
                                Toast.makeText(context, context.getString(R.string.ota_dl_error, LogSafe.redact(e.getMessage())), Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                }
            }
        });
    }

    private static void triggerPackageInstaller(final Context context, final File apkFile) {
        if (!isActivitySafe(context)) return;

        if (!isValidApkFile(apkFile)) {
            postToast(context, "Erreur : fichier de mise à jour invalide");
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.getPackageManager().canRequestPackageInstalls()) {
                try {
                    new AlertDialog.Builder(context)
                            .setTitle(context.getString(R.string.ota_perm_title))
                            .setMessage(context.getString(R.string.ota_perm_msg))
                            .setPositiveButton(context.getString(R.string.ota_perm_open), new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    try {
                                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                Uri.parse("package:" + context.getPackageName()));
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        context.startActivity(intent);
                                    } catch (Exception e) {
                                        Intent intent = new Intent(Settings.ACTION_SECURITY_SETTINGS);
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        context.startActivity(intent);
                                    }
                                }
                            })
                            .setNegativeButton(context.getString(R.string.btn_cancel), null)
                            .show();
                } catch (Throwable t) {
                    LogSafe.e(TAG, "Failed to show permission dialog", t);
                }
                return;
            }
        }

        try {
            Uri apkUri = FileProvider.getUriForFile(context, "fr.keo.tv.fileprovider", apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception e) {
            postToast(context, "Impossible de lancer l'installateur : " + LogSafe.redact(e.getMessage()));
        }
    }

    private static void postToast(final Context context, final String msg) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isActivitySafe(context)) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }
}
