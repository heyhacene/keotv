package fr.keo.tv;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * Client M3U / M3U8 & XMLTV (EPG facultatif) 100 % natif pour KeoTV.
 * Le parseur M3U et le parseur XMLTV sont purs Java (testables directement en JUnit JVM).
 */
public final class M3uClient {

    private static final String TAG = "M3uClient";
    private static final String USER_AGENT = "KeoTV/1.4 (Android TV; IPTV Player)";
    private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final ExecutorService XMLTV_EXECUTOR = Executors.newSingleThreadExecutor();

    private static final long XMLTV_CACHE_TTL_MS = 30L * 60L * 1000L;
    private static final Map<String, CachedXmltv> XMLTV_CACHE = new ConcurrentHashMap<>();

    private static final Pattern PAT_ATTR = Pattern.compile("([A-Za-z0-9_-]+)\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern PAT_VOD_EXT = Pattern.compile("(?i)\\.(mp4|mkv|avi|mov|m4v|wmv|flv|webm)(\\?.*)?$");

    private static final class CachedXmltv {
        final long fetchedAtMs;
        final Map<String, List<XtreamClient.EpgProgram>> byChannelLower;

        CachedXmltv(long fetchedAtMs, Map<String, List<XtreamClient.EpgProgram>> byChannelLower) {
            this.fetchedAtMs = fetchedAtMs;
            this.byChannelLower = byChannelLower;
        }
    }

    public static final class ParseResult {
        public final String detectedEpgUrl;
        public final List<KeoDatabase.CategoryItem> liveCategories = new ArrayList<>();
        public final List<KeoDatabase.ChannelItem> liveChannels = new ArrayList<>();
        public final List<KeoDatabase.CategoryItem> vodCategories = new ArrayList<>();
        public final List<KeoDatabase.ChannelItem> vodChannels = new ArrayList<>();

        ParseResult(String detectedEpgUrl) {
            this.detectedEpgUrl = detectedEpgUrl != null ? detectedEpgUrl : "";
        }
    }

    private M3uClient() {}

    public static ParseResult parseM3uContent(String content, String playlistId) {
        if (content == null || content.trim().isEmpty()) {
            return new ParseResult("");
        }
        String normalized = content;
        if (normalized.startsWith("\uFEFF")) {
            normalized = normalized.substring(1);
        }
        String[] lines = normalized.split("\\r?\\n");
        String detectedEpgUrl = "";
        String prefix = PlaylistManager.idPrefixFor(playlistId);

        Map<String, KeoDatabase.CategoryItem> liveCatMap = new LinkedHashMap<>();
        Map<String, KeoDatabase.CategoryItem> vodCatMap = new LinkedHashMap<>();
        List<KeoDatabase.ChannelItem> liveList = new ArrayList<>();
        List<KeoDatabase.ChannelItem> vodList = new ArrayList<>();

        String pendingTvgId = "";
        String pendingTvgName = "";
        String pendingLogo = "";
        String pendingGroup = "";
        String pendingTitle = "";
        boolean hasExtInf = false;

        for (String rawLine : lines) {
            if (rawLine == null) continue;
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("#EXTM3U")) {
                Map<String, String> hdrAttrs = parseAttributes(line);
                if (hdrAttrs.containsKey("url-tvg") && !hdrAttrs.get("url-tvg").isEmpty()) {
                    detectedEpgUrl = hdrAttrs.get("url-tvg").trim();
                } else if (hdrAttrs.containsKey("x-tvg-url") && !hdrAttrs.get("x-tvg-url").isEmpty()) {
                    detectedEpgUrl = hdrAttrs.get("x-tvg-url").trim();
                }
                continue;
            }

            if (line.startsWith("#EXTINF:")) {
                hasExtInf = true;
                pendingTvgId = "";
                pendingTvgName = "";
                pendingLogo = "";
                pendingGroup = "";
                pendingTitle = "";

                int commaIdx = findExtInfTitleComma(line);
                String metaPart = commaIdx >= 0 ? line.substring(0, commaIdx) : line;
                pendingTitle = commaIdx >= 0 ? line.substring(commaIdx + 1).trim() : "";

                Map<String, String> attrs = parseAttributes(metaPart);
                pendingTvgId = safeAttr(attrs, "tvg-id");
                pendingTvgName = safeAttr(attrs, "tvg-name");
                pendingLogo = safeAttr(attrs, "tvg-logo");
                pendingGroup = safeAttr(attrs, "group-title");
                if (pendingTitle.isEmpty()) {
                    pendingTitle = pendingTvgName;
                }
                continue;
            }

            if (line.startsWith("#")) {
                continue;
            }

            if (!(line.startsWith("http://") || line.startsWith("https://") || line.startsWith("rtsp://") || line.startsWith("rtmp://"))) {
                hasExtInf = false;
                continue;
            }

            String name = hasExtInf && !pendingTitle.isEmpty() ? pendingTitle : ("Flux " + (liveList.size() + vodList.size() + 1));
            if (XtreamClient.isSeparatorChannel(name)) {
                hasExtInf = false;
                continue;
            }

            String groupName = (hasExtInf && !pendingGroup.isEmpty()) ? pendingGroup : "Général";
            boolean isVod = isVodStream(line, groupName);
            String streamType = isVod ? "vod" : "live";

            String catKey = streamType + "|" + groupName.toLowerCase(Locale.ROOT);
            Map<String, KeoDatabase.CategoryItem> catMap = isVod ? vodCatMap : liveCatMap;
            KeoDatabase.CategoryItem cat = catMap.get(catKey);
            if (cat == null) {
                String catId = prefix + "m3u_grp_" + streamType + "_" + shortHash(catKey);
                cat = new KeoDatabase.CategoryItem(catId, groupName, streamType, 0, catMap.size() + 1);
                cat.isAdult = XtreamClient.isAdultCategory(groupName);
                cat.playlistId = playlistId;
                catMap.put(catKey, cat);
            }

            KeoDatabase.ChannelItem ch = new KeoDatabase.ChannelItem();
            ch.id = prefix + "m3u_" + streamType + "_" + shortHash(streamType + "|" + name + "|" + line);
            ch.name = name;
            ch.num = (isVod ? vodList.size() : liveList.size()) + 1;
            ch.groupId = cat.id;
            ch.groupName = cat.name;
            ch.streamUrl = line;
            ch.streamType = streamType;
            ch.logo = hasExtInf ? pendingLogo : "";
            ch.isFav = false;
            ch.resolution = XtreamClient.detectResolution(name);
            ch.isSeparator = false;
            ch.streamId = shortHash(line);
            ch.epgChannelId = (hasExtInf && !pendingTvgId.isEmpty()) ? pendingTvgId : pendingTvgName;
            ch.playlistId = playlistId;

            if (isVod) {
                vodList.add(ch);
            } else {
                liveList.add(ch);
            }
            hasExtInf = false;
        }

        ParseResult result = new ParseResult(detectedEpgUrl);
        result.liveCategories.addAll(liveCatMap.values());
        result.liveChannels.addAll(liveList);
        result.vodCategories.addAll(vodCatMap.values());
        result.vodChannels.addAll(vodList);
        return result;
    }

    private static Map<String, String> parseAttributes(String text) {
        Map<String, String> map = new HashMap<>();
        Matcher m = PAT_ATTR.matcher(text);
        while (m.find()) {
            String key = m.group(1);
            String val = m.group(2);
            if (key != null && val != null) {
                map.put(key.toLowerCase(Locale.ROOT), val.trim());
            }
        }
        return map;
    }

    private static String safeAttr(Map<String, String> attrs, String key) {
        String v = attrs.get(key);
        return v != null ? v.trim() : "";
    }

    private static int findExtInfTitleComma(String line) {
        boolean inQuotes = false;
        int lastCommaOutsideQuotes = -1;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                lastCommaOutsideQuotes = i;
            }
        }
        return lastCommaOutsideQuotes;
    }

    private static boolean isVodStream(String url, String groupTitle) {
        if (url != null) {
            if (PAT_VOD_EXT.matcher(url).find()) return true;
            String lower = url.toLowerCase(Locale.ROOT);
            if (lower.contains("/movie/") || lower.contains("/vod/")) return true;
        }
        if (groupTitle != null) {
            String gLower = groupTitle.toLowerCase(Locale.ROOT);
            if (gLower.contains("vod") || gLower.startsWith("films ") || "films".equals(gLower)) return true;
        }
        return false;
    }

    static String shortHash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((input != null ? input : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8 && i < digest.length; i++) {
                sb.append(String.format(Locale.US, "%02x", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return Long.toHexString(Math.abs((input != null ? input.hashCode() : 0)));
        }
    }

    public static void syncPlaylist(final KeoDatabase.PlaylistItem targetPl,
                                    final KeoDatabase db,
                                    final XtreamClient.SyncCallback callback) {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        SYNC_EXECUTOR.execute(() -> {
            String rawUrl = targetPl != null
                    ? ((targetPl.m3uUrl != null && !targetPl.m3uUrl.trim().isEmpty()) ? targetPl.m3uUrl.trim() : (targetPl.serverUrl != null ? targetPl.serverUrl.trim() : ""))
                    : "";
            try {
                if (rawUrl.isEmpty()) {
                    throw new Exception("L'URL de la playlist M3U est vide.");
                }
                if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                    rawUrl = "http://" + rawUrl;
                }
                final String finalUrl = rawUrl;
                mainHandler.post(() -> {
                    if (callback != null) callback.onProgress("Téléchargement de la playlist M3U...");
                });

                String body = downloadText(finalUrl, 60000);
                if (body == null || body.trim().isEmpty()) {
                    throw new Exception("Le fichier M3U retourné est vide.");
                }

                mainHandler.post(() -> {
                    if (callback != null) callback.onProgress("Analyse des chaînes M3U...");
                });

                String playlistId = (targetPl.id != null && !targetPl.id.isEmpty())
                        ? targetPl.id : PlaylistManager.generatePlaylistId();
                ParseResult parsed = parseM3uContent(body, playlistId);
                if (parsed.liveChannels.isEmpty() && parsed.vodChannels.isEmpty()) {
                    throw new Exception("Aucune chaîne ou média valide trouvé dans cette playlist M3U.");
                }

                KeoDatabase.PlaylistItem pl = new KeoDatabase.PlaylistItem();
                pl.id = playlistId;
                pl.name = (targetPl.name != null && !targetPl.name.isEmpty()) ? targetPl.name : "Playlist M3U";
                pl.type = "m3u";
                pl.serverUrl = finalUrl;
                pl.m3uUrl = finalUrl;
                pl.epgUrl = (targetPl.epgUrl != null && !targetPl.epgUrl.trim().isEmpty())
                        ? targetPl.epgUrl.trim() : parsed.detectedEpgUrl;
                pl.username = "";
                pl.password = "";
                pl.expDate = "";
                pl.colorHex = (targetPl.colorHex != null && !targetPl.colorHex.isEmpty())
                        ? targetPl.colorHex : PlaylistManager.PALETTE[0];
                pl.enabled = targetPl.enabled;
                pl.sortOrder = targetPl.sortOrder;
                pl.lastSyncAt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(new Date());
                db.savePlaylist(pl);

                db.bulkInsertCategories(parsed.liveCategories, "live", playlistId);
                db.bulkInsertChannels(parsed.liveChannels, "live", playlistId);
                db.bulkInsertCategories(parsed.vodCategories, "vod", playlistId);
                db.bulkInsertChannels(parsed.vodChannels, "vod", playlistId);
                db.bulkInsertCategories(Collections.emptyList(), "series", playlistId);
                db.bulkInsertChannels(Collections.emptyList(), "series", playlistId);
                db.updateCategoryCounts();

                final int liveCnt = parsed.liveChannels.size();
                final int vodCnt = parsed.vodChannels.size();
                mainHandler.post(() -> {
                    if (callback != null) callback.onSuccess(liveCnt, vodCnt, 0);
                });
            } catch (final Exception e) {
                LogSafe.e(TAG, "M3U sync error", e);
                final String hostHint = TlsTrust.hostOf(rawUrl);
                mainHandler.post(() -> {
                    if (callback == null) return;
                    String rawErr = e.getMessage() != null ? e.getMessage() : e.toString();
                    String err = LogSafe.redact(rawErr);
                    if (TlsTrust.isCertificateProblem(e) && hostHint != null) {
                        err = XtreamClient.TLS_ERROR_PREFIX + hostHint + "::" + err;
                    }
                    callback.onError(err);
                });
            }
        });
    }

    private static InputStream openUrlStream(String urlStr, int readTimeoutMs) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 4; hops++) {
            URL url = new URL(current);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            TlsTrust.configureConnection(conn, current);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP || code == HttpURLConnection.HTTP_MOVED_PERM || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null && !loc.isEmpty()) {
                    current = new URL(url, loc).toString();
                    continue;
                }
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new Exception("HTTP " + code);
            }
            InputStream raw = conn.getInputStream();
            String enc = conn.getContentEncoding();
            if ((enc != null && enc.toLowerCase(Locale.ROOT).contains("gzip"))
                    || current.toLowerCase(Locale.ROOT).endsWith(".gz")) {
                return new GZIPInputStream(raw);
            }
            return raw;
        }
        throw new Exception("Trop de redirections HTTP");
    }

    private static String downloadText(String urlStr, int readTimeoutMs) throws Exception {
        try (InputStream is = openUrlStream(urlStr, readTimeoutMs);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        }
    }

    // --- XMLTV OPTIONAL EPG SUPPORT ---

    public static void fetchXmltvTimeline(final String epgUrl, final String tvgId, final XtreamClient.EpgCallback callback) {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        if (epgUrl == null || epgUrl.trim().isEmpty() || tvgId == null || tvgId.trim().isEmpty()) {
            mainHandler.post(() -> {
                if (callback != null) callback.onError("EPG XMLTV non configuré");
            });
            return;
        }

        final String cleanUrl = epgUrl.trim();
        final String keyLower = tvgId.trim().toLowerCase(Locale.ROOT);
        final long nowMs = System.currentTimeMillis();

        CachedXmltv cached = XMLTV_CACHE.get(cleanUrl);
        if (cached != null && (nowMs - cached.fetchedAtMs) < XMLTV_CACHE_TTL_MS) {
            dispatchXmltvMatch(cached.byChannelLower.get(keyLower), mainHandler, callback);
            return;
        }

        XMLTV_EXECUTOR.execute(() -> {
            try {
                long now = System.currentTimeMillis();
                CachedXmltv again = XMLTV_CACHE.get(cleanUrl);
                if (again != null && (now - again.fetchedAtMs) < XMLTV_CACHE_TTL_MS) {
                    dispatchXmltvMatch(again.byChannelLower.get(keyLower), mainHandler, callback);
                    return;
                }

                long nowSec = now / 1000L;
                long windowStart = nowSec - (12L * 3600L);
                long windowEnd = nowSec + (36L * 3600L);
                Map<String, List<XtreamClient.EpgProgram>> parsed;
                try (InputStream is = openUrlStream(cleanUrl, 45000)) {
                    parsed = parseXmltv(is, windowStart, windowEnd);
                }
                XMLTV_CACHE.put(cleanUrl, new CachedXmltv(System.currentTimeMillis(), parsed));
                dispatchXmltvMatch(parsed.get(keyLower), mainHandler, callback);
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (callback != null) callback.onError(e.getMessage() != null ? LogSafe.redact(e.getMessage()) : "Erreur XMLTV");
                });
            }
        });
    }

    private static void dispatchXmltvMatch(List<XtreamClient.EpgProgram> rawList, Handler mainHandler, XtreamClient.EpgCallback callback) {
        if (rawList == null || rawList.isEmpty()) {
            mainHandler.post(() -> {
                if (callback != null) callback.onError("Aucun programme XMLTV pour cette chaîne");
            });
            return;
        }
        List<XtreamClient.EpgProgram> list = new ArrayList<>(rawList);
        Collections.sort(list, (a, b) -> Long.compare(a.startTimestamp, b.startTimestamp));
        long nowSec = System.currentTimeMillis() / 1000L;
        XtreamClient.EpgProgram current = null;
        XtreamClient.EpgProgram next = null;
        long closestDiff = Long.MAX_VALUE;
        for (int i = 0; i < list.size(); i++) {
            XtreamClient.EpgProgram p = list.get(i);
            if (nowSec >= p.startTimestamp && nowSec <= p.stopTimestamp) {
                current = p;
                if (i + 1 < list.size()) next = list.get(i + 1);
                break;
            }
            long diff = Math.abs(nowSec - p.startTimestamp);
            if (diff < closestDiff) {
                closestDiff = diff;
                current = p;
                if (i + 1 < list.size()) next = list.get(i + 1);
            }
        }
        final XtreamClient.EpgProgram fCur = current;
        final XtreamClient.EpgProgram fNext = next;
        mainHandler.post(() -> {
            if (callback != null) callback.onSuccess(list, fCur, fNext);
        });
    }

    public static Map<String, List<XtreamClient.EpgProgram>> parseXmltv(InputStream is, long windowStartSec, long windowEndSec) throws Exception {
        final Map<String, List<XtreamClient.EpgProgram>> result = new HashMap<>();
        if (is == null) return result;

        SAXParserFactory factory = SAXParserFactory.newInstance();
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        } catch (Exception ignored) {
            // ignoré volontairement : certaines implémentations Android SAX ignorent certaines features
        }

        final SimpleDateFormat outFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        SAXParser parser = factory.newSAXParser();
        parser.parse(is, new DefaultHandler() {
            String curChannelLower;
            long curStartSec;
            long curStopSec;
            boolean inTitle;
            boolean inDesc;
            final StringBuilder titleBuf = new StringBuilder();
            final StringBuilder descBuf = new StringBuilder();

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attributes) {
                String tag = (qName != null && !qName.isEmpty()) ? qName : localName;
                if ("programme".equalsIgnoreCase(tag)) {
                    String ch = attributes.getValue("channel");
                    String startStr = attributes.getValue("start");
                    String stopStr = attributes.getValue("stop");
                    curStartSec = parseXmltvTimestampSec(startStr);
                    curStopSec = parseXmltvTimestampSec(stopStr);
                    if (curStopSec <= 0 && curStartSec > 0) curStopSec = curStartSec + 3600L;
                    if (ch != null && !ch.trim().isEmpty() && curStartSec > 0
                            && curStopSec >= windowStartSec && curStartSec <= windowEndSec) {
                        curChannelLower = ch.trim().toLowerCase(Locale.ROOT);
                    } else {
                        curChannelLower = null;
                    }
                    titleBuf.setLength(0);
                    descBuf.setLength(0);
                } else if (curChannelLower != null) {
                    if ("title".equalsIgnoreCase(tag)) {
                        inTitle = true;
                    } else if ("desc".equalsIgnoreCase(tag)) {
                        inDesc = true;
                    }
                }
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (curChannelLower == null) return;
                if (inTitle) titleBuf.append(ch, start, length);
                else if (inDesc) descBuf.append(ch, start, length);
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String tag = (qName != null && !qName.isEmpty()) ? qName : localName;
                if ("title".equalsIgnoreCase(tag)) {
                    inTitle = false;
                } else if ("desc".equalsIgnoreCase(tag)) {
                    inDesc = false;
                } else if ("programme".equalsIgnoreCase(tag)) {
                    if (curChannelLower != null) {
                        String title = titleBuf.toString().trim();
                        if (!title.isEmpty()) {
                            XtreamClient.EpgProgram p = new XtreamClient.EpgProgram();
                            p.title = title;
                            p.desc = descBuf.toString().trim();
                            p.startTimestamp = curStartSec;
                            p.stopTimestamp = curStopSec;
                            p.startMs = curStartSec * 1000L;
                            p.stopMs = curStopSec * 1000L;
                            p.durationMinutes = (int) Math.max(1L, (curStopSec - curStartSec) / 60L);
                            p.start = outFmt.format(new Date(p.startMs));
                            p.stop = outFmt.format(new Date(p.stopMs));
                            List<XtreamClient.EpgProgram> list = result.get(curChannelLower);
                            if (list == null) {
                                list = new ArrayList<>();
                                result.put(curChannelLower, list);
                            }
                            if (list.size() < 64) {
                                list.add(p);
                            }
                        }
                    }
                    curChannelLower = null;
                    inTitle = false;
                    inDesc = false;
                }
            }
        });
        return result;
    }

    public static Map<String, List<XtreamClient.EpgProgram>> parseXmltvString(String xml, long windowStartSec, long windowEndSec) throws Exception {
        if (xml == null) return new HashMap<>();
        return parseXmltv(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), windowStartSec, windowEndSec);
    }

    static long parseXmltvTimestampSec(String raw) {
        if (raw == null) return 0L;
        String clean = raw.trim();
        if (clean.length() < 14) return 0L;
        try {
            int year = Integer.parseInt(clean.substring(0, 4));
            int month = Integer.parseInt(clean.substring(4, 6)) - 1;
            int day = Integer.parseInt(clean.substring(6, 8));
            int hour = Integer.parseInt(clean.substring(8, 10));
            int min = Integer.parseInt(clean.substring(10, 12));
            int sec = Integer.parseInt(clean.substring(12, 14));

            TimeZone tz = TimeZone.getTimeZone("UTC");
            String rest = clean.substring(14).trim();
            if (rest.length() >= 5 && (rest.charAt(0) == '+' || rest.charAt(0) == '-')) {
                tz = TimeZone.getTimeZone("GMT" + rest.substring(0, 5));
            }
            Calendar cal = Calendar.getInstance(tz, Locale.US);
            cal.set(Calendar.MILLISECOND, 0);
            cal.set(year, month, day, hour, min, sec);
            return cal.getTimeInMillis() / 1000L;
        } catch (Exception e) {
            return 0L;
        }
    }
}
