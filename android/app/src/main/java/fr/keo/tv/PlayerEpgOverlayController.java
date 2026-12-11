package fr.keo.tv;

import android.text.TextUtils;
import android.view.View;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Contrôleur de la carte d'information EPG en superposition (Live TV).
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerEpgOverlayController {

    private final PlayerActivity activity;
    private final Map<Integer, PlayerActivity.EpgItem> dynamicEpgCache = new ConcurrentHashMap<>();
    private final ExecutorService epgFetchExecutor = Executors.newSingleThreadExecutor();

    PlayerEpgOverlayController(PlayerActivity activity) {
        this.activity = activity;
    }

    void updateEpgOverlayForIndex(int idx) {
        if (!activity.isLive || activity.epgOverlayCard == null) return;

        // 1. Check in-memory session cache
        if (dynamicEpgCache.containsKey(idx)) {
            applyEpgToViews(dynamicEpgCache.get(idx));
            return;
        }

        // 2. Check pending EPG lists passed from Web
        String title = (idx >= 0 && idx < PlayerActivity.pendingEpgTitles.size()) ? PlayerActivity.pendingEpgTitles.get(idx) : "";
        String desc = (idx >= 0 && idx < PlayerActivity.pendingEpgDescs.size()) ? PlayerActivity.pendingEpgDescs.get(idx) : "";
        String time = (idx >= 0 && idx < PlayerActivity.pendingEpgTimes.size()) ? PlayerActivity.pendingEpgTimes.get(idx) : "";
        String next = (idx >= 0 && idx < PlayerActivity.pendingEpgNextTitles.size()) ? PlayerActivity.pendingEpgNextTitles.get(idx) : "";

        // If this is the initial index and pendingCurrentProgramTitle was passed, fallback to it
        if (idx == PlayerActivity.pendingIndex && TextUtils.isEmpty(title) && !TextUtils.isEmpty(PlayerActivity.pendingCurrentProgramTitle)) {
            title = PlayerActivity.pendingCurrentProgramTitle;
            desc = PlayerActivity.pendingCurrentProgramDesc != null ? PlayerActivity.pendingCurrentProgramDesc : "";
            time = PlayerActivity.pendingCurrentProgramTime != null ? PlayerActivity.pendingCurrentProgramTime : "";
            next = PlayerActivity.pendingNextProgramTitle != null ? PlayerActivity.pendingNextProgramTitle : "";
        }

        if (!TextUtils.isEmpty(title)) {
            PlayerActivity.EpgItem item = new PlayerActivity.EpgItem(title, time, desc, next);
            dynamicEpgCache.put(idx, item);
            applyEpgToViews(item);
            return;
        }

        // 3. Fallback: fetch EPG directly from Xtream API in a background thread
        fetchEpgForIndexAsync(idx);
    }

    private void applyEpgToViews(PlayerActivity.EpgItem item) {
        if (activity.epgOverlayCard == null) return;
        if (item == null || TextUtils.isEmpty(item.title)) {
            activity.epgOverlayCard.setVisibility(View.GONE);
            return;
        }
        if (activity.epgNowTitle != null) activity.epgNowTitle.setText(item.title);
        if (activity.epgNowTime != null) {
            activity.epgNowTime.setText(item.time != null ? item.time : "");
            activity.epgNowTime.setVisibility(!TextUtils.isEmpty(item.time) ? View.VISIBLE : View.GONE);
        }
        if (activity.epgNowDesc != null) {
            activity.epgNowDesc.setText(item.desc != null ? item.desc : "");
            activity.epgNowDesc.setVisibility(!TextUtils.isEmpty(item.desc) ? View.VISIBLE : View.GONE);
        }
        if (activity.epgNextTitle != null) {
            if (!TextUtils.isEmpty(item.next)) {
                activity.epgNextTitle.setText("⏭  À suivre : " + item.next);
                activity.epgNextTitle.setVisibility(View.VISIBLE);
            } else {
                activity.epgNextTitle.setVisibility(View.GONE);
            }
        }
        activity.epgOverlayCard.setVisibility(View.VISIBLE);
        activity.epgOverlayCard.animate().cancel();
        activity.epgOverlayCard.setAlpha(1f);
        activity.epgOverlayCard.setTranslationY(0f);
    }

    private void fetchEpgForIndexAsync(int idx) {
        if (idx < 0 || idx >= PlayerActivity.pendingUrls.size()) return;
        String chName = (idx < PlayerActivity.pendingTitles.size()) ? PlayerActivity.pendingTitles.get(idx) : "En direct";

        // Display immediate placeholder while fetching over network
        applyEpgToViews(new PlayerActivity.EpgItem(chName, "", "Programme en direct", ""));

        String streamUrl = PlayerActivity.pendingUrls.get(idx);
        if (TextUtils.isEmpty(streamUrl)) return;

        epgFetchExecutor.execute(() -> {
            try {
                // Parse Xtream live stream URL format: http(s)://server:port/[live/]username/password/streamId[.ext]
                Pattern p = Pattern.compile("^(https?://[^/]+)(?:/live)?/([^/]+)/([^/]+)/(\\d+)(?:\\.[a-zA-Z0-9]+)?");
                Matcher m = p.matcher(streamUrl);
                if (!m.find()) return;

                String base = m.group(1);
                String user = m.group(2);
                String pass = m.group(3);
                String streamId = m.group(4);

                String apiUrl = base + "/player_api.php?username=" + URLEncoder.encode(user, "UTF-8")
                        + "&password=" + URLEncoder.encode(pass, "UTF-8")
                        + "&action=get_short_epg&stream_id=" + streamId + "&limit=4";

                URL url = new URL(apiUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                TlsTrust.configureConnection(conn, apiUrl);
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                conn.setRequestProperty("User-Agent", PlayerActivity.pendingUserAgent != null ? PlayerActivity.pendingUserAgent : "IPTVSmartersPro/3.1.5 (Linux; Android 12)");

                if (conn.getResponseCode() == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();

                    JSONObject json = new JSONObject(sb.toString());
                    JSONArray listings = json.optJSONArray("epg_listings");
                    if (listings != null && listings.length() > 0) {
                        PlayerActivity.EpgItem parsed = parseEpgJson(listings);
                        if (parsed != null) {
                            dynamicEpgCache.put(idx, parsed);
                            activity.runOnUiThread(() -> {
                                if (activity.player != null && activity.player.getCurrentMediaItemIndex() == idx) {
                                    applyEpgToViews(parsed);
                                }
                            });
                        }
                    }
                }
            } catch (Exception e) {
                LogSafe.w("KeoTV/PlayerActivity", "Échec récupération EPG dynamique lecteur", e);
            }
        });
    }

    private String decodeBase64IfNeeded(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String trimmed = raw.trim();
        if (trimmed.length() >= 4 && trimmed.length() % 4 == 0 && trimmed.matches("^[A-Za-z0-9+/=]+$")) {
            try {
                byte[] decoded = android.util.Base64.decode(trimmed, android.util.Base64.DEFAULT);
                return new String(decoded, "UTF-8");
            } catch (Exception ignored) {
                // ignoré volontairement : texte EPG non encodé en Base64
            }
        }
        return trimmed;
    }

    private PlayerActivity.EpgItem parseEpgJson(JSONArray listings) {
        try {
            if (listings == null || listings.length() == 0) return null;
            long nowSec = System.currentTimeMillis() / 1000;
            JSONObject currentObj = null;
            JSONObject nextObj = null;

            for (int i = 0; i < listings.length(); i++) {
                JSONObject item = listings.optJSONObject(i);
                if (item == null) continue;
                long start = parseTimestamp(item.optString("start_timestamp"), item.optString("start"));
                long stop = parseTimestamp(item.optString("stop_timestamp"), item.optString("stop", item.optString("end")));
                if (stop > nowSec && start <= nowSec) {
                    currentObj = item;
                    if (i + 1 < listings.length()) {
                        nextObj = listings.optJSONObject(i + 1);
                    }
                    break;
                }
            }
            if (currentObj == null) {
                currentObj = listings.optJSONObject(0);
                if (listings.length() > 1) nextObj = listings.optJSONObject(1);
            }
            if (currentObj == null) return null;

            String title = decodeBase64IfNeeded(currentObj.optString("title"));
            String desc = decodeBase64IfNeeded(currentObj.optString("description"));
            long startSec = parseTimestamp(currentObj.optString("start_timestamp"), currentObj.optString("start"));
            long stopSec = parseTimestamp(currentObj.optString("stop_timestamp"), currentObj.optString("stop", currentObj.optString("end")));

            SimpleDateFormat sdf = new SimpleDateFormat("HH:mm", Locale.getDefault());
            String timeStr = "";
            if (startSec > 0 && stopSec > 0) {
                timeStr = sdf.format(new Date(startSec * 1000)) + " - " + sdf.format(new Date(stopSec * 1000));
            }

            String nextTitle = "";
            if (nextObj != null) {
                nextTitle = decodeBase64IfNeeded(nextObj.optString("title"));
            }

            return new PlayerActivity.EpgItem(title.isEmpty() ? "Programme en cours" : title, timeStr, desc, nextTitle);
        } catch (Exception ignored) {
            return null;
        }
    }

    private long parseTimestamp(String rawTs, String dateStr) {
        return PlayerActivity.parseEpgTimestampSec(rawTs, dateStr);
    }

    void shutdown() {
        try {
            epgFetchExecutor.shutdownNow();
        } catch (Exception ignored) {
            // ignoré volontairement : arrêt du pool EPG à la fermeture
        }
    }
}
