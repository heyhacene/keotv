package fr.keo.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DAO chargé de l'indexation en mémoire du catalogue VOD/Live, des recherches et des métadonnées films/acteurs.
 */
final class KeoVodSearchDao {

    private final KeoDatabase dbHelper;

    private final Object catalogCacheLock = new Object();
    private volatile List<KeoDatabase.VodCatalogEntry> vodCatalogCache = null;
    private volatile List<KeoDatabase.VodCatalogEntry> liveCatalogCache = null;
    private volatile Map<String, KeoDatabase.VodCatalogEntry> vodCatalogById = null;
    private volatile Map<String, List<KeoDatabase.VodCatalogEntry>> vodByNormTitle = null;
    private volatile Map<String, List<KeoDatabase.VodCatalogEntry>> vodByFirstWord = null;
    private volatile boolean warmUpStarted = false;

    KeoVodSearchDao(KeoDatabase dbHelper) {
        this.dbHelper = dbHelper;
    }

    void invalidateVodCatalogCache() {
        synchronized (catalogCacheLock) {
            vodCatalogCache = null;
            liveCatalogCache = null;
            vodCatalogById = null;
            vodByNormTitle = null;
            vodByFirstWord = null;
            warmUpStarted = false;
        }
    }

    void warmUpSearchIndexAsync() {
        if (vodCatalogCache != null || warmUpStarted) return;
        warmUpStarted = true;
        Thread t = new Thread(() -> {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                ensureVodCatalogIndex();
            } catch (Throwable ex) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec préchauffage index de recherche", ex);
            }
        }, "KeoSearchIndexWarmup");
        t.setDaemon(true);
        t.start();
    }

    private static void addEntryToMultiMap(Map<String, List<KeoDatabase.VodCatalogEntry>> map, String key, KeoDatabase.VodCatalogEntry entry) {
        if (key == null || key.isEmpty()) return;
        List<KeoDatabase.VodCatalogEntry> list = map.get(key);
        if (list == null) {
            list = new ArrayList<>(2);
            map.put(key, list);
        }
        list.add(entry);
    }

    private static String extractFirstWord(String norm) {
        if (norm == null || norm.isEmpty()) return "";
        int sp = norm.indexOf(' ');
        return sp > 0 ? norm.substring(0, sp) : norm;
    }

    private static void indexVodEntryInMaps(KeoDatabase.VodCatalogEntry entry,
                                            Map<String, List<KeoDatabase.VodCatalogEntry>> byNormTitle,
                                            Map<String, List<KeoDatabase.VodCatalogEntry>> byFirstWord) {
        addEntryToMultiMap(byNormTitle, entry.normFull, entry);
        if (!entry.normNoArt.isEmpty() && !entry.normNoArt.equals(entry.normFull)) {
            addEntryToMultiMap(byNormTitle, entry.normNoArt, entry);
        }
        if (entry.normBase.length() >= 4 && !entry.normBase.equals(entry.normFull)) {
            addEntryToMultiMap(byNormTitle, entry.normBase, entry);
        }
        if (entry.normBaseNoArt.length() >= 6 && !entry.normBaseNoArt.equals(entry.normBase) && !entry.normBaseNoArt.equals(entry.normNoArt)) {
            addEntryToMultiMap(byNormTitle, entry.normBaseNoArt, entry);
        }
        String fw1 = extractFirstWord(entry.normFull);
        if (fw1.length() >= 3) {
            addEntryToMultiMap(byFirstWord, fw1, entry);
        }
        String fw2 = extractFirstWord(entry.normNoArt);
        if (fw2.length() >= 3 && !fw2.equals(fw1)) {
            addEntryToMultiMap(byFirstWord, fw2, entry);
        }
    }

    private List<KeoDatabase.VodCatalogEntry> ensureVodCatalogIndex() {
        List<KeoDatabase.VodCatalogEntry> current = vodCatalogCache;
        if (current != null) return current;
        synchronized (catalogCacheLock) {
            if (vodCatalogCache != null) return vodCatalogCache;
            List<KeoDatabase.VodCatalogEntry> builtVod = new ArrayList<>(40000);
            List<KeoDatabase.VodCatalogEntry> builtLive = new ArrayList<>(15000);
            Map<String, KeoDatabase.VodCatalogEntry> byId = new HashMap<>(60000);
            Map<String, List<KeoDatabase.VodCatalogEntry>> byNormTitle = new HashMap<>(45000);
            Map<String, List<KeoDatabase.VodCatalogEntry>> byFirstWord = new HashMap<>(25000);
            SQLiteDatabase db = dbHelper.getReadableDatabase();
            Cursor c = null;
            try {
                c = db.rawQuery(
                        "SELECT id, stream_type, name, movie_cast, director, release_date, playlist_id FROM channels "
                                + "WHERE is_separator = 0 AND (playlist_id IS NULL OR playlist_id = '' OR playlist_id NOT IN (SELECT id FROM playlists WHERE is_enabled = 0))",
                        null
                );
                while (c != null && c.moveToNext()) {
                    String id = c.getString(0);
                    String st = c.getString(1);
                    String name = c.getString(2);
                    String cast = c.getString(3);
                    String dir = c.getString(4);
                    String rel = c.getString(5);
                    String plId = c.getColumnCount() > 6 ? c.getString(6) : "active_xtream";
                    if (id == null || name == null) continue;
                    KeoDatabase.VodCatalogEntry entry = new KeoDatabase.VodCatalogEntry(id, plId, st, name, cast, dir, rel);
                    if (!entry.normFull.isEmpty()) {
                        if ("live".equalsIgnoreCase(st)) {
                            builtLive.add(entry);
                        } else {
                            builtVod.add(entry);
                            byId.put(id, entry);
                            indexVodEntryInMaps(entry, byNormTitle, byFirstWord);
                        }
                    }
                }
            } catch (Throwable t) {
                LogSafe.w("KeoDatabase", "ensureVodCatalogIndex primary failed", t);
                if (c != null) { try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                } c = null; }
                try {
                    c = db.rawQuery(
                            "SELECT id, stream_type, name FROM channels WHERE is_separator = 0",
                            null
                    );
                    while (c != null && c.moveToNext()) {
                        String id = c.getString(0);
                        String st = c.getString(1);
                        String name = c.getString(2);
                        if (id == null || name == null) continue;
                        KeoDatabase.VodCatalogEntry entry = new KeoDatabase.VodCatalogEntry(id, st, name, "", "", "");
                        if (!entry.normFull.isEmpty()) {
                            if ("live".equalsIgnoreCase(st)) {
                                builtLive.add(entry);
                            } else {
                                builtVod.add(entry);
                                byId.put(id, entry);
                                indexVodEntryInMaps(entry, byNormTitle, byFirstWord);
                            }
                        }
                    }
                } catch (Throwable fallbackEx) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec repli indexation catalogue VOD", fallbackEx);
                }
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
            vodCatalogById = byId;
            vodByNormTitle = byNormTitle;
            vodByFirstWord = byFirstWord;
            liveCatalogCache = builtLive;
            vodCatalogCache = builtVod;
            return builtVod;
        }
    }

    private List<KeoDatabase.ChannelItem> fetchChannelsByIdsOrdered(List<String> orderedIds) {
        List<KeoDatabase.ChannelItem> result = new ArrayList<>(orderedIds.size());
        if (orderedIds.isEmpty()) return result;
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Map<String, KeoDatabase.ChannelItem> map = new HashMap<>(orderedIds.size() * 2);

        int batchSize = 350;
        for (int start = 0; start < orderedIds.size(); start += batchSize) {
            int end = Math.min(orderedIds.size(), start + batchSize);
            List<String> sub = orderedIds.subList(start, end);
            StringBuilder sb = new StringBuilder();
            sb.append("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS).append(" FROM channels WHERE id IN (");
            for (int i = 0; i < sub.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('?');
            }
            sb.append(')');
            Cursor c = null;
            try {
                c = db.rawQuery(sb.toString(), sub.toArray(new String[0]));
                while (c != null && c.moveToNext()) {
                    KeoDatabase.ChannelItem item = dbHelper.cursorToChannel(c);
                    if (item != null && item.id != null) {
                        map.put(item.id, item);
                    }
                }
            } catch (Throwable t) {
                if (c != null) { try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                } c = null; }
                try {
                    StringBuilder sb2 = new StringBuilder();
                    sb2.append("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE id IN (");
                    for (int i = 0; i < sub.size(); i++) {
                        if (i > 0) sb2.append(',');
                        sb2.append('?');
                    }
                    sb2.append(')');
                    c = db.rawQuery(sb2.toString(), sub.toArray(new String[0]));
                    while (c != null && c.moveToNext()) {
                        KeoDatabase.ChannelItem item = dbHelper.cursorToChannel(c);
                        if (item != null && item.id != null) {
                            map.put(item.id, item);
                        }
                    }
                } catch (Throwable fallbackEx) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec repli chargement chaînes par ID", fallbackEx);
                }
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }

        for (String id : orderedIds) {
            KeoDatabase.ChannelItem item = map.get(id);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    List<KeoDatabase.ChannelItem> searchChannels(String query, String streamType, String playlistFilterId) {
        List<KeoDatabase.ChannelItem> res = searchChannelsRaw(query, streamType, playlistFilterId);
        try {
            Set<String> hidden = dbHelper.getHiddenChannelIds();
            if (res != null && !hidden.isEmpty()) {
                List<KeoDatabase.ChannelItem> filtered = new ArrayList<>(res.size());
                for (KeoDatabase.ChannelItem ch : res) {
                    if (ch == null || ch.id == null || !hidden.contains(ch.id)) filtered.add(ch);
                }
                return filtered;
            }
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec filtrage chaînes masquées en recherche", t);
        }
        return res;
    }

    private List<KeoDatabase.ChannelItem> searchChannelsRaw(String query, String streamType, String playlistFilterId) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        if (query == null) return list;
        String trimmed = query.replace('\u00A0', ' ').trim();
        if (trimmed.length() < 2) return list;

        final String qNorm = KeoTitleNormalizer.normalizeTitleForMatch(trimmed);
        final String qNormPrefix = qNorm + " ";
        final String qUnaccLower = KeoTitleNormalizer.stripAccentsLowerFast(trimmed).trim();
        final String[] qWords = qNorm.isEmpty() ? qUnaccLower.split("\\s+") : qNorm.split("\\s+");

        final boolean includeVodSeries = (streamType == null || streamType.isEmpty() || "all".equalsIgnoreCase(streamType)
                || "vod".equalsIgnoreCase(streamType) || "series".equalsIgnoreCase(streamType));
        final boolean includeLive = (streamType == null || streamType.isEmpty() || "all".equalsIgnoreCase(streamType)
                || "live".equalsIgnoreCase(streamType));
        final boolean filterVodByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));

        final boolean filterByPlaylist = (playlistFilterId != null && !playlistFilterId.isEmpty());

        ensureVodCatalogIndex();

        // 1. Scan in-memory VOD & Series catalog (100% coverage, zero SQL LIMIT truncation)
        final Map<String, Integer> matchedVodTier = new HashMap<>();
        final List<KeoDatabase.VodCatalogEntry> matchedVodEntries = new ArrayList<>();

        if (includeVodSeries && !qNorm.isEmpty()) {
            List<KeoDatabase.VodCatalogEntry> catalog = vodCatalogCache;
            if (catalog != null) {
                for (KeoDatabase.VodCatalogEntry e : catalog) {
                    if (filterVodByType && !streamType.equalsIgnoreCase(e.streamType)) continue;
                    if (filterByPlaylist && !playlistFilterId.equals(e.playlistId)) continue;
                    int tier = 99;
                    if (e.normFull.equals(qNorm) || e.normNoArt.equals(qNorm)
                            || (!e.normBase.isEmpty() && (e.normBase.equals(qNorm) || e.normBaseNoArt.equals(qNorm)))) {
                        tier = 1; // Exact title or base title match
                    } else if (e.normFull.startsWith(qNormPrefix) || e.normNoArt.startsWith(qNormPrefix)) {
                        tier = 2; // Title starts with query (e.g. "Rambo 2", "Rocky 4")
                    } else if (e.normFull.contains(qNorm)) {
                        if (KeoTitleNormalizer.containsWholeWordOrPrefix(e.normFull, qNorm, qNorm.length() < 4)) {
                            tier = 3; // Whole word/phrase in title (e.g. "John Rambo")
                        } else if (qNorm.length() >= 4) {
                            tier = 5; // Substring in title
                        }
                    } else if (qWords.length > 1 && KeoTitleNormalizer.containsAllWordsInMetadata(e.normFull, qWords)) {
                        tier = 4; // All query words present in title
                    }

                    if (tier == 99 && qUnaccLower.length() >= 3) {
                        if ((!e.castNorm.isEmpty() && KeoTitleNormalizer.containsAllWordsInMetadata(e.castNorm, qWords))
                                || (!e.directorNorm.isEmpty() && KeoTitleNormalizer.containsAllWordsInMetadata(e.directorNorm, qWords))) {
                            tier = 6; // Actor / Director match
                        }
                    }

                    if (tier < 99) {
                        matchedVodTier.put(e.id, tier);
                        matchedVodEntries.add(e);
                    }
                }

                Collections.sort(matchedVodEntries, (a, b) -> {
                    int ta = matchedVodTier.get(a.id);
                    int tb = matchedVodTier.get(b.id);
                    if (ta != tb) return Integer.compare(ta, tb);
                    int cNorm = a.normFull.compareTo(b.normFull);
                    if (cNorm != 0) return cNorm;
                    if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
                    return a.rawName.compareToIgnoreCase(b.rawName);
                });

                List<String> orderedVodIds = new ArrayList<>(Math.min(matchedVodEntries.size(), 500));
                for (int i = 0; i < Math.min(matchedVodEntries.size(), 500); i++) {
                    orderedVodIds.add(matchedVodEntries.get(i).id);
                }
                list.addAll(fetchChannelsByIdsOrdered(orderedVodIds));
            }
        }

        // 2. Include Live channels from in-memory liveCatalogCache (zero disk scan!)
        if (includeLive && !qNorm.isEmpty()) {
            List<KeoDatabase.VodCatalogEntry> liveCat = liveCatalogCache;
            if (liveCat != null && !liveCat.isEmpty()) {
                List<KeoDatabase.VodCatalogEntry> matchedLive = new ArrayList<>();
                for (KeoDatabase.VodCatalogEntry e : liveCat) {
                    if (filterByPlaylist && !playlistFilterId.equals(e.playlistId)) continue;
                    if (e.normFull.contains(qNorm) || (qWords.length > 1 && KeoTitleNormalizer.containsAllWordsInMetadata(e.normFull, qWords))) {
                        matchedLive.add(e);
                    }
                }
                Collections.sort(matchedLive, (a, b) -> {
                    if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
                    return a.rawName.compareToIgnoreCase(b.rawName);
                });
                List<String> liveIds = new ArrayList<>(Math.min(matchedLive.size(), 150));
                for (int i = 0; i < Math.min(matchedLive.size(), 150); i++) {
                    liveIds.add(matchedLive.get(i).id);
                }
                list.addAll(fetchChannelsByIdsOrdered(liveIds));
            }
        }

        return list;
    }

    List<KeoDatabase.ChannelItem> searchChannelsByPersonName(String fullPersonName, String streamType) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        if (fullPersonName == null || fullPersonName.trim().isEmpty()) return list;
        String cleanPerson = KeoTitleNormalizer.stripAccentsLowerFast(fullPersonName).trim();
        String[] nameTokens = cleanPerson.split("\\s+");
        if (nameTokens.length == 0 || nameTokens[0].isEmpty()) return list;

        List<KeoDatabase.VodCatalogEntry> catalog = ensureVodCatalogIndex();
        List<KeoDatabase.VodCatalogEntry> matched = new ArrayList<>();
        boolean filterByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));
        String firstToken = nameTokens[0];

        for (KeoDatabase.VodCatalogEntry e : catalog) {
            if (filterByType && !streamType.equalsIgnoreCase(e.streamType)) continue;
            boolean isMatch = false;
            if (!e.castNorm.isEmpty() && e.castNorm.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.castNorm, nameTokens)) {
                isMatch = true;
            } else if (!e.directorNorm.isEmpty() && e.directorNorm.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.directorNorm, nameTokens)) {
                isMatch = true;
            } else if (e.normFull.contains(firstToken) && KeoTitleNormalizer.containsAllWholeWords(e.normFull, nameTokens)) {
                isMatch = true;
            }
            if (isMatch) {
                matched.add(e);
            }
        }

        Collections.sort(matched, (a, b) -> {
            int cNorm = a.normFull.compareTo(b.normFull);
            if (cNorm != 0) return cNorm;
            if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
            return a.rawName.compareToIgnoreCase(b.rawName);
        });

        List<String> ids = new ArrayList<>(matched.size());
        for (KeoDatabase.VodCatalogEntry e : matched) ids.add(e.id);
        return fetchChannelsByIdsOrdered(ids);
    }

    private static boolean isEntryYearCompatible(KeoDatabase.VodCatalogEntry e, String matchedKey, Map<String, Set<Integer>> normTitleYears) {
        if (e == null || e.year <= 0 || normTitleYears == null || normTitleYears.isEmpty()) {
            return true;
        }
        Set<Integer> allowed = null;
        if (matchedKey != null) {
            allowed = normTitleYears.get(matchedKey);
        }
        if ((allowed == null || allowed.isEmpty()) && !e.normFull.isEmpty()) {
            allowed = normTitleYears.get(e.normFull);
        }
        if ((allowed == null || allowed.isEmpty()) && !e.normBase.isEmpty()) {
            allowed = normTitleYears.get(e.normBase);
        }
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        boolean isSeries = "series".equalsIgnoreCase(e.streamType);
        for (int y : allowed) {
            if (y <= 0) return true;
            if (isSeries) {
                if (e.year >= y - 1) return true;
            } else {
                if (Math.abs(e.year - y) <= 2) return true;
            }
        }
        return false;
    }

    List<KeoDatabase.ChannelItem> searchChannelsByTitles(List<String> titles, Map<String, Set<Integer>> normTitleYears, String streamType) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        if (titles == null || titles.isEmpty()) return list;

        Set<String> exactTargets = new HashSet<>(titles.size() * 3);
        Set<String> franchiseRoots = new HashSet<>();
        Map<String, Integer> rootCounts = new HashMap<>();

        for (String t : titles) {
            if (t == null) continue;
            String cleaned = KeoTitleNormalizer.extractCleanTitle(t);
            if (cleaned.length() < 2 || KeoTitleNormalizer.isAllDigits(cleaned)) continue;

            String normFull = KeoTitleNormalizer.normalizeCleanedTitle(cleaned);
            if (normFull.length() < 2 || KeoTitleNormalizer.isAllDigits(normFull)) continue;

            Set<String> seenRoots = new HashSet<>(4);
            exactTargets.add(normFull);
            exactTargets.add(normFull + " 1");

            String noArt = KeoTitleNormalizer.stripLeadingArticle(normFull);
            if (noArt.length() >= 6 && !noArt.equals(normFull)) {
                exactTargets.add(noArt);
                exactTargets.add(noArt + " 1");
            }

            KeoTitleNormalizer.incrementRootCount(rootCounts, normFull, seenRoots);
            if (noArt.length() >= 6 && !noArt.equals(normFull)) {
                KeoTitleNormalizer.incrementRootCount(rootCounts, noArt, seenRoots);
            }

            // Subtitle separated ONLY by ':' or whitespace-surrounded dash (' - ', ' – ', ' — ')
            String[] parts = KeoTitleNormalizer.splitSubtitleFast(cleaned);
            if (parts != null) {
                String normBase = KeoTitleNormalizer.normalizeCleanedTitle(parts[0]);
                String normSub = KeoTitleNormalizer.normalizeCleanedTitle(parts[1]);
                if (normBase.length() >= 4 && !KeoTitleNormalizer.isAllDigits(normBase)) {
                    exactTargets.add(normBase);
                    exactTargets.add(normBase + " 1");
                    String baseNoArt = KeoTitleNormalizer.stripLeadingArticle(normBase);
                    if (baseNoArt.length() >= 6 && !baseNoArt.equals(normBase)) {
                        exactTargets.add(baseNoArt);
                        exactTargets.add(baseNoArt + " 1");
                    }
                    KeoTitleNormalizer.incrementRootCount(rootCounts, normBase, seenRoots);
                    if (baseNoArt.length() >= 6 && !baseNoArt.equals(normBase)) {
                        KeoTitleNormalizer.incrementRootCount(rootCounts, baseNoArt, seenRoots);
                    }
                    if (normSub.length() >= 4) {
                        String baseRoot = KeoTitleNormalizer.stripTrailingSingleDigit(normBase);
                        if (baseRoot.length() >= 4) {
                            exactTargets.add(baseRoot + " " + normSub);
                        }
                    }
                }
            }
        }

        // Only promote a root to franchiseRoots if it appears in >= 3 variants of this person OR has explicit sequel 2/3
        for (Map.Entry<String, Integer> entry : rootCounts.entrySet()) {
            String root = entry.getKey();
            int count = entry.getValue();
            if (count >= 3 || exactTargets.contains(root + " 2") || exactTargets.contains(root + " 3")) {
                franchiseRoots.add(root);
                exactTargets.add(root);
                for (int n = 1; n <= 9; n++) {
                    exactTargets.add(root + " " + n);
                }
            }
        }

        if (exactTargets.isEmpty()) return list;

        // Ensure in-memory multi-index is built
        ensureVodCatalogIndex();
        Map<String, List<KeoDatabase.VodCatalogEntry>> byNormTitle = vodByNormTitle;
        Map<String, List<KeoDatabase.VodCatalogEntry>> byFirstWord = vodByFirstWord;
        if (byNormTitle == null) return list;

        // Collect candidate entries in O(1) via hash index instead of scanning 150,000 catalog items!
        Set<KeoDatabase.VodCatalogEntry> candidateEntries = new HashSet<>(256);
        for (String target : exactTargets) {
            List<KeoDatabase.VodCatalogEntry> hits = byNormTitle.get(target);
            if (hits != null) {
                candidateEntries.addAll(hits);
            }
        }
        if (!franchiseRoots.isEmpty() && byFirstWord != null) {
            for (String root : franchiseRoots) {
                String fw = extractFirstWord(root);
                List<KeoDatabase.VodCatalogEntry> wordHits = byFirstWord.get(fw);
                if (wordHits != null) {
                    candidateEntries.addAll(wordHits);
                }
            }
        }

        if (candidateEntries.isEmpty()) return list;

        List<KeoDatabase.VodCatalogEntry> matchedEntries = new ArrayList<>(candidateEntries.size());
        boolean filterByType = (streamType != null && !streamType.isEmpty() && !"all".equalsIgnoreCase(streamType));

        for (KeoDatabase.VodCatalogEntry e : candidateEntries) {
            if (filterByType && !streamType.equalsIgnoreCase(e.streamType)) continue;

            String matchedKey = null;
            if (exactTargets.contains(e.normFull)) {
                matchedKey = e.normFull;
            } else if (exactTargets.contains(e.normNoArt)) {
                matchedKey = e.normNoArt;
            }

            // Check base title before ':' or ' - ' (e.g. "|FR| Rambo 1 : First Blood", "|FR| Rambo 4 : John Rambo", "|FR| Rocky 6 : Rocky Balboa")
            if (matchedKey == null && e.normBase.length() >= 4) {
                if (exactTargets.contains(e.normBase) || exactTargets.contains(e.normBaseNoArt)) {
                    String baseRoot = KeoTitleNormalizer.stripTrailingSingleDigit(e.normBase);
                    String baseNoArtRoot = KeoTitleNormalizer.stripTrailingSingleDigit(e.normBaseNoArt);
                    if (franchiseRoots.contains(baseRoot)
                            || franchiseRoots.contains(baseNoArtRoot)
                            || (!e.normSub.isEmpty() && exactTargets.contains(e.normSub))) {
                        matchedKey = exactTargets.contains(e.normBase) ? e.normBase : e.normBaseNoArt;
                    }
                }
            }

            // Check franchise prefix + sequel number or known subtitle when IPTV title omits ':' / '-' (e.g. "|FR| Rambo 1 First Blood")
            if (matchedKey == null && e.normFull.length() >= 6 && !franchiseRoots.isEmpty()) {
                for (String root : franchiseRoots) {
                    int rLen = root.length();
                    String candidate = null;
                    if (e.normFull.length() > rLen + 1 && e.normFull.charAt(rLen) == ' ' && e.normFull.startsWith(root)) {
                        candidate = e.normFull.substring(rLen + 1).trim();
                    } else if (e.normNoArt.length() > rLen + 1 && e.normNoArt.charAt(rLen) == ' ' && e.normNoArt.startsWith(root)) {
                        candidate = e.normNoArt.substring(rLen + 1).trim();
                    }
                    if (candidate != null && !candidate.isEmpty()) {
                        char firstCh = candidate.charAt(0);
                        boolean startsWithSeqDigit = (firstCh >= '1' && firstCh <= '9')
                                && (candidate.length() == 1 || !Character.isLetterOrDigit(candidate.charAt(1)));
                        if (startsWithSeqDigit
                                || exactTargets.contains(candidate)
                                || exactTargets.contains(KeoTitleNormalizer.stripLeadingArticle(candidate))) {
                            matchedKey = root;
                            break;
                        }
                    }
                }
            }

            if (matchedKey != null && isEntryYearCompatible(e, matchedKey, normTitleYears)) {
                matchedEntries.add(e);
            }
        }

        Collections.sort(matchedEntries, (a, b) -> {
            int cNorm = a.normFull.compareTo(b.normFull);
            if (cNorm != 0) return cNorm;
            if (a.langPriority != b.langPriority) return Integer.compare(a.langPriority, b.langPriority);
            return a.rawName.compareToIgnoreCase(b.rawName);
        });

        List<String> orderedIds = new ArrayList<>(matchedEntries.size());
        for (KeoDatabase.VodCatalogEntry e : matchedEntries) {
            orderedIds.add(e.id);
        }
        return fetchChannelsByIdsOrdered(orderedIds);
    }

    void indexPersonForChannels(List<KeoDatabase.ChannelItem> items, String personName, boolean asDirector, boolean asActor) {
        if (items == null || items.isEmpty() || personName == null || personName.trim().isEmpty()) return;
        String cleanPerson = personName.trim();
        String cleanPersonNorm = KeoTitleNormalizer.stripAccentsLowerFast(cleanPerson);
        Map<String, KeoDatabase.VodCatalogEntry> byId = vodCatalogById;
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            SQLiteStatement insActor = db.compileStatement("INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type) VALUES (?, ?, ?)");
            for (KeoDatabase.ChannelItem item : items) {
                if (item == null || item.id == null || item.id.isEmpty()) continue;
                ContentValues cv = new ContentValues();
                KeoDatabase.VodCatalogEntry cachedEntry = (byId != null) ? byId.get(item.id) : null;
                if (asActor) {
                    boolean alreadyInCache = (cachedEntry != null && cachedEntry.castNorm != null && cachedEntry.castNorm.contains(cleanPersonNorm));
                    String existingCast = item.cast != null ? item.cast : "";
                    if (!alreadyInCache && !KeoTitleNormalizer.stripAccentsLowerFast(existingCast).contains(cleanPersonNorm)) {
                        String updatedCast = existingCast.isEmpty() ? cleanPerson : (existingCast + ", " + cleanPerson);
                        cv.put("movie_cast", updatedCast);
                        item.cast = updatedCast;
                        if (cachedEntry != null) {
                            cachedEntry.castNorm = KeoTitleNormalizer.stripAccentsLowerFast(updatedCast);
                        }
                        insActor.bindString(1, item.id);
                        insActor.bindString(2, cleanPerson);
                        insActor.bindString(3, item.streamType != null ? item.streamType : "vod");
                        insActor.executeInsert();
                    }
                }
                if (asDirector) {
                    boolean alreadyInCache = (cachedEntry != null && cachedEntry.directorNorm != null && cachedEntry.directorNorm.contains(cleanPersonNorm));
                    String existingDir = item.director != null ? item.director : "";
                    if (!alreadyInCache && !KeoTitleNormalizer.stripAccentsLowerFast(existingDir).contains(cleanPersonNorm)) {
                        String updatedDir = existingDir.isEmpty() ? cleanPerson : (existingDir + ", " + cleanPerson);
                        cv.put("director", updatedDir);
                        item.director = updatedDir;
                        if (cachedEntry != null) {
                            cachedEntry.directorNorm = cachedEntry.directorNorm.isEmpty() ? cleanPersonNorm : (cachedEntry.directorNorm + ", " + cleanPersonNorm);
                        }
                    }
                }
                if (cv.size() > 0) {
                    db.update("channels", cv, "id = ?", new String[]{item.id});
                }
            }
            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "indexPersonForChannels error", e);
        } finally {
            db.endTransaction();
        }
    }

    void saveActorsForChannel(SQLiteDatabase db, String channelId, String cast, String streamType) {
        if (channelId == null || cast == null || cast.trim().isEmpty()) return;
        try {
            SQLiteStatement del = db.compileStatement("DELETE FROM movie_actors WHERE channel_id = ?");
            del.bindString(1, channelId);
            del.executeUpdateDelete();

            SQLiteStatement ins = db.compileStatement("INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type) VALUES (?, ?, ?)");
            String[] actors = cast.split("[,;/]");
            for (String a : actors) {
                String actorName = a.trim();
                if (actorName.length() > 1) {
                    ins.bindString(1, channelId);
                    ins.bindString(2, actorName);
                    ins.bindString(3, streamType != null ? streamType : "vod");
                    ins.executeInsert();
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoDatabase", "saveActorsForChannel error", e);
        }
    }

    void updateChannelMetadataInMemoryOnly(String id, String cast, String director) {
        if (id == null || id.isEmpty()) return;
        Map<String, KeoDatabase.VodCatalogEntry> byId = vodCatalogById;
        if (byId == null) return;
        KeoDatabase.VodCatalogEntry mainEntry = byId.get(id);
        if (mainEntry == null) return;
        String castNormNew = (cast != null && !cast.isEmpty()) ? KeoTitleNormalizer.stripAccentsLowerFast(cast) : null;
        String dirNormNew = (director != null && !director.isEmpty()) ? KeoTitleNormalizer.stripAccentsLowerFast(director) : null;
        if (castNormNew != null) mainEntry.castNorm = castNormNew;
        if (dirNormNew != null) mainEntry.directorNorm = dirNormNew;
        Map<String, List<KeoDatabase.VodCatalogEntry>> byNormTitle = vodByNormTitle;
        if (byNormTitle != null && !mainEntry.normFull.isEmpty()) {
            List<KeoDatabase.VodCatalogEntry> siblings = byNormTitle.get(mainEntry.normFull);
            if (siblings != null) {
                for (KeoDatabase.VodCatalogEntry sib : siblings) {
                    if (sib == null || sib.id.equals(id)) continue;
                    if (!mainEntry.streamType.equalsIgnoreCase(sib.streamType)) continue;
                    if (!sib.normFull.equals(mainEntry.normFull)) continue;
                    if (mainEntry.year > 0 && sib.year > 0 && Math.abs(mainEntry.year - sib.year) > 1) continue;
                    if (castNormNew != null) sib.castNorm = castNormNew;
                    if (dirNormNew != null) sib.directorNorm = dirNormNew;
                }
            }
        }
    }

    void updateChannelMetadata(String id, String cast, String director, String plot, String genre, String releaseDate, String rating) {
        if (id == null || id.isEmpty()) return;
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            if (cast != null) cv.put("movie_cast", cast);
            if (director != null) cv.put("director", director);
            if (plot != null) cv.put("plot", plot);
            if (genre != null) cv.put("genre", genre);
            if (releaseDate != null) cv.put("release_date", releaseDate);
            if (rating != null) cv.put("rating", rating);

            db.update("channels", cv, "id = ?", new String[]{id});

            Map<String, KeoDatabase.VodCatalogEntry> byId = vodCatalogById;
            KeoDatabase.VodCatalogEntry mainEntry = (byId != null) ? byId.get(id) : null;
            String castNormNew = (cast != null) ? KeoTitleNormalizer.stripAccentsLowerFast(cast) : null;
            String dirNormNew = (director != null) ? KeoTitleNormalizer.stripAccentsLowerFast(director) : null;
            if (mainEntry != null) {
                if (castNormNew != null) mainEntry.castNorm = castNormNew;
                if (dirNormNew != null) mainEntry.directorNorm = dirNormNew;
            }

            String st = (mainEntry != null) ? mainEntry.streamType : "vod";
            if (cast != null && !cast.trim().isEmpty()) {
                saveActorsForChannel(db, id, cast, st);
            }

            // O(1) in-memory sibling propagation via vodByNormTitle (zero SQLite full-table LIKE scan!)
            Map<String, List<KeoDatabase.VodCatalogEntry>> byNormTitle = vodByNormTitle;
            if (mainEntry != null && byNormTitle != null && !mainEntry.normFull.isEmpty()) {
                List<KeoDatabase.VodCatalogEntry> siblings = byNormTitle.get(mainEntry.normFull);
                if (siblings != null) {
                    for (KeoDatabase.VodCatalogEntry sib : siblings) {
                        if (sib == null || sib.id.equals(id)) continue;
                        if (!st.equalsIgnoreCase(sib.streamType)) continue;
                        if (!sib.normFull.equals(mainEntry.normFull)) continue;
                        if (mainEntry.year > 0 && sib.year > 0 && Math.abs(mainEntry.year - sib.year) > 1) continue;
                        db.update("channels", cv, "id = ?", new String[]{sib.id});
                        if (cast != null && !cast.trim().isEmpty()) {
                            saveActorsForChannel(db, sib.id, cast, st);
                        }
                        if (castNormNew != null) sib.castNorm = castNormNew;
                        if (dirNormNew != null) sib.directorNorm = dirNormNew;
                    }
                }
            }

            db.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "updateChannelMetadata failed", e);
        } finally {
            db.endTransaction();
        }
    }
}
