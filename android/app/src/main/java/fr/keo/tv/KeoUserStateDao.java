package fr.keo.tv;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * État utilisateur persistant dans {@link KeoDatabase} :
 * favoris transverses, chaînes/bouquets masqués, synchronisation Cloud en attente et historique « Pour vous ».
 */
final class KeoUserStateDao {

    private final KeoDatabase db;

    KeoUserStateDao(KeoDatabase db) {
        this.db = db;
    }

    int getForYouVodCount(String playlistFilterId) {
        return Math.min(50, db.getChannelCount("vod", playlistFilterId));
    }

    int getForYouSeriesCount(String playlistFilterId) {
        return Math.min(50, db.getChannelCount("series", playlistFilterId));
    }

    List<KeoDatabase.ChannelItem> getForYouVod(Context context, int limit, String playlistFilterId) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. In-progress movies from KEY_POSITIONS_JSON (Continue Watching)
        try {
            if (context != null) {
                SharedPreferences prefs = context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject root = new org.json.JSONObject(jsonStr);
                java.util.Iterator<String> keys = root.keys();
                List<org.json.JSONObject> inProgress = new ArrayList<>();
                while (keys.hasNext()) {
                    String key = keys.next();
                    org.json.JSONObject obj = root.optJSONObject(key);
                    if (obj != null && !obj.optBoolean("completed", false)) {
                        long pos = obj.optLong("positionMs", 0L);
                        long dur = obj.optLong("durationMs", 0L);
                        if (pos > 15000L && (dur == 0 || pos < dur - 45000L)) {
                            inProgress.add(obj);
                        }
                    }
                }
                Collections.sort(inProgress, (a, b) -> Long.compare(b.optLong("updatedAt", 0L), a.optLong("updatedAt", 0L)));
                SQLiteDatabase sqlite = db.getReadableDatabase();
                for (org.json.JSONObject obj : inProgress) {
                    String url = obj.optString("url", "");
                    String title = obj.optString("title", "");
                    StringBuilder q1 = new StringBuilder("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS)
                            .append(" FROM channels WHERE stream_type = 'vod' AND (stream_url = ? OR name = ?)");
                    List<String> args1 = new ArrayList<>();
                    args1.add(url);
                    args1.add(title);
                    db.appendPlaylistFilter(q1, args1, "", playlistFilterId);
                    q1.append(" LIMIT 1");
                    Cursor c = sqlite.rawQuery(q1.toString(), args1.toArray(new String[0]));
                    if (c != null && c.moveToNext()) {
                        KeoDatabase.ChannelItem item = db.cursorToChannel(c);
                        if (seenIds.add(item.id)) {
                            list.add(item);
                        }
                    }
                    if (c != null) c.close();
                    if (list.size() >= 15) break;
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture historique VOD Pour vous", e);
        }

        // 2. High-rated and recent movies from SQLite
        try {
            SQLiteDatabase sqlite = db.getReadableDatabase();
            StringBuilder q2 = new StringBuilder("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE stream_type = 'vod' AND is_separator = 0");
            List<String> args2 = new ArrayList<>();
            db.appendPlaylistFilter(q2, args2, "", playlistFilterId);
            q2.append(" ORDER BY rating DESC, id DESC LIMIT ").append(limit * 2);
            Cursor c = sqlite.rawQuery(q2.toString(), args2.isEmpty() ? null : args2.toArray(new String[0]));
            while (c != null && c.moveToNext() && list.size() < limit) {
                KeoDatabase.ChannelItem item = db.cursorToChannel(c);
                if (seenIds.add(item.id)) {
                    list.add(item);
                }
            }
            if (c != null) c.close();
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec requête films recommandés", e);
        }

        return list;
    }

    List<KeoDatabase.ChannelItem> getForYouSeries(Context context, int limit, String playlistFilterId) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. In-progress series from KEY_POSITIONS_JSON
        try {
            if (context != null) {
                SharedPreferences prefs = context.getSharedPreferences(PlayerActivity.PREFS_POSITIONS, Context.MODE_PRIVATE);
                String jsonStr = prefs.getString(PlayerActivity.KEY_POSITIONS_JSON, "{}");
                org.json.JSONObject root = new org.json.JSONObject(jsonStr);
                java.util.Iterator<String> keys = root.keys();
                List<org.json.JSONObject> inProgress = new ArrayList<>();
                while (keys.hasNext()) {
                    String key = keys.next();
                    org.json.JSONObject obj = root.optJSONObject(key);
                    if (obj != null && !obj.optBoolean("completed", false)) {
                        String sId = obj.optString("seriesId", "");
                        if (!sId.isEmpty()) {
                            inProgress.add(obj);
                        }
                    }
                }
                Collections.sort(inProgress, (a, b) -> Long.compare(b.optLong("updatedAt", 0L), a.optLong("updatedAt", 0L)));
                SQLiteDatabase sqlite = db.getReadableDatabase();
                for (org.json.JSONObject obj : inProgress) {
                    String sId = obj.optString("seriesId", "");
                    StringBuilder q1 = new StringBuilder("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS)
                            .append(" FROM channels WHERE stream_type = 'series' AND (stream_id = ? OR id = ?)");
                    List<String> args1 = new ArrayList<>();
                    args1.add(sId);
                    args1.add("xtream_series_" + sId);
                    db.appendPlaylistFilter(q1, args1, "", playlistFilterId);
                    q1.append(" LIMIT 1");
                    Cursor c = sqlite.rawQuery(q1.toString(), args1.toArray(new String[0]));
                    if (c != null && c.moveToNext()) {
                        KeoDatabase.ChannelItem item = db.cursorToChannel(c);
                        if (seenIds.add(item.id)) {
                            list.add(item);
                        }
                    }
                    if (c != null) c.close();
                    if (list.size() >= 15) break;
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture séries en cours Pour vous", e);
        }

        // 2. High-rated and popular series from SQLite
        try {
            SQLiteDatabase sqlite = db.getReadableDatabase();
            StringBuilder q2 = new StringBuilder("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE stream_type = 'series' AND is_separator = 0");
            List<String> args2 = new ArrayList<>();
            db.appendPlaylistFilter(q2, args2, "", playlistFilterId);
            q2.append(" ORDER BY rating DESC, id DESC LIMIT ").append(limit * 2);
            Cursor c = sqlite.rawQuery(q2.toString(), args2.isEmpty() ? null : args2.toArray(new String[0]));
            while (c != null && c.moveToNext() && list.size() < limit) {
                KeoDatabase.ChannelItem item = db.cursorToChannel(c);
                if (seenIds.add(item.id)) {
                    list.add(item);
                }
            }
            if (c != null) c.close();
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec requête séries recommandées", e);
        }

        return list;
    }

    List<KeoDatabase.ChannelItem> getFavoriteChannels(String typeFilter, String playlistFilterId) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            StringBuilder sql = new StringBuilder("SELECT ").append(KeoDatabase.CHANNEL_COLUMNS)
                    .append(" FROM channels WHERE is_fav = 1 AND is_separator = 0").append(KeoDatabase.NOT_HIDDEN);
            List<String> args = new ArrayList<>();
            if (typeFilter != null && !typeFilter.isEmpty()) {
                sql.append(" AND stream_type = ?");
                args.add(typeFilter);
            }
            db.appendPlaylistFilter(sql, args, "", playlistFilterId);
            sql.append(" ORDER BY name ASC");
            c = sqlite.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
            while (c != null && c.moveToNext()) {
                list.add(db.cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getFavoriteChannels primary failed", t);
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
                c = null;
            }
            try {
                String sql2 = "SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE is_fav = 1 AND is_separator = 0";
                String[] args2 = null;
                if (typeFilter != null && !typeFilter.isEmpty()) {
                    sql2 += " AND stream_type = ?";
                    args2 = new String[]{typeFilter};
                }
                sql2 += " ORDER BY name ASC";
                c = sqlite.rawQuery(sql2, args2);
                while (c != null && c.moveToNext()) {
                    list.add(db.cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getFavoriteChannels fallback failed", t2);
            }
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }
        return list;
    }

    int getFavoriteCount(String typeFilter, String playlistFilterId) {
        SQLiteDatabase sqlite = db.getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM channels WHERE is_fav = 1 AND is_separator = 0").append(KeoDatabase.NOT_HIDDEN);
        List<String> args = new ArrayList<>();
        if (typeFilter != null && !typeFilter.isEmpty()) {
            sql.append(" AND stream_type = ?");
            args.add(typeFilter);
        }
        db.appendPlaylistFilter(sql, args, "", playlistFilterId);
        Cursor c = sqlite.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }

    List<String> getFavoriteChannelIds() {
        List<String> list = new ArrayList<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT id FROM channels WHERE is_fav = 1 AND is_separator = 0", null);
            while (c != null && c.moveToNext()) {
                list.add(c.getString(0));
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "getFavoriteChannelIds error", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return list;
    }

    void toggleFavorite(String channelId) {
        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.execSQL("UPDATE channels SET is_fav = CASE WHEN is_fav = 1 THEN 0 ELSE 1 END WHERE id = ?", new String[]{channelId});
    }

    void toggleFavorite(String channelId, boolean isFav) {
        SQLiteDatabase sqlite = db.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_fav", isFav ? 1 : 0);
        sqlite.update("channels", cv, "id = ?", new String[]{channelId});
    }

    int restoreFavorites(List<String> favIds) {
        if (favIds == null || favIds.isEmpty()) return 0;
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String id : favIds) {
                if (id != null && !id.isEmpty()) arr.put(id);
            }
            db.setSetting("cloud_pending_favorites", arr.toString());
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec sauvegarde favoris Cloud en attente", e);
        }

        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.beginTransaction();
        int count = 0;
        try {
            SQLiteStatement stmt = sqlite.compileStatement("UPDATE channels SET is_fav = 1 WHERE id = ?");
            for (String id : favIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                count += stmt.executeUpdateDelete();
            }
            sqlite.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreFavorites error", e);
        } finally {
            sqlite.endTransaction();
        }
        return count;
    }

    List<String> getPendingFavoriteIds() {
        List<String> list = new ArrayList<>();
        try {
            String raw = db.getSetting("cloud_pending_favorites", "");
            if (raw != null && !raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) list.add(id);
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture favoris Cloud en attente", e);
        }
        return list;
    }

    List<String> getHiddenCategoryIds() {
        List<String> list = new ArrayList<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT id FROM categories WHERE is_hidden = 1", null);
            while (c != null && c.moveToNext()) {
                String id = c.getString(0);
                if (id != null && !id.isEmpty()) list.add(id);
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "getHiddenCategoryIds error", e);
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            }
        }
        return list;
    }

    List<String> getPendingHiddenCategoryIds() {
        List<String> list = new ArrayList<>();
        try {
            String raw = db.getSetting("cloud_pending_hidden_groups", "");
            if (raw != null && !raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) list.add(id);
                }
            }
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture bouquets masqués Cloud en attente", e);
        }
        return list;
    }

    void restoreHiddenCategories(List<String> catIds) {
        if (catIds == null || catIds.isEmpty()) return;
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String id : catIds) {
                if (id != null && !id.isEmpty()) arr.put(id);
            }
            db.setSetting("cloud_pending_hidden_groups", arr.toString());
        } catch (Exception e) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec sauvegarde bouquets masqués Cloud en attente", e);
        }

        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.beginTransaction();
        try {
            SQLiteStatement stmt = sqlite.compileStatement("UPDATE categories SET is_hidden = 1 WHERE id = ?");
            for (String id : catIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                stmt.executeUpdateDelete();
            }
            sqlite.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreHiddenCategories error", e);
        } finally {
            sqlite.endTransaction();
        }
    }

    void restoreHiddenChannels(List<String> chIds) {
        if (chIds == null || chIds.isEmpty()) return;
        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.beginTransaction();
        long now = System.currentTimeMillis();
        try {
            SQLiteStatement stmt = sqlite.compileStatement("INSERT OR IGNORE INTO hidden_channels (channel_id, hidden_at) VALUES (?, ?)");
            for (String id : chIds) {
                if (id == null || id.isEmpty()) continue;
                stmt.bindString(1, id);
                stmt.bindLong(2, now);
                stmt.executeInsert();
            }
            sqlite.setTransactionSuccessful();
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "restoreHiddenChannels error", e);
        } finally {
            sqlite.endTransaction();
        }
    }

    void applyPendingCloudState() {
        try {
            String pendingFavRaw = db.getSetting("cloud_pending_favorites", "");
            if (pendingFavRaw != null && !pendingFavRaw.isEmpty() && db.getChannelCount(null) > 0) {
                List<String> favIds = getPendingFavoriteIds();
                if (!favIds.isEmpty()) {
                    SQLiteDatabase sqlite = db.getWritableDatabase();
                    sqlite.beginTransaction();
                    try {
                        SQLiteStatement stmt = sqlite.compileStatement("UPDATE channels SET is_fav = 1 WHERE id = ?");
                        for (String id : favIds) {
                            if (id == null || id.isEmpty()) continue;
                            stmt.bindString(1, id);
                            stmt.executeUpdateDelete();
                        }
                        sqlite.setTransactionSuccessful();
                    } finally {
                        sqlite.endTransaction();
                    }
                }
                db.setSetting("cloud_pending_favorites", "");
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "applyPendingCloudState favs error", e);
        }

        try {
            String pendingCatRaw = db.getSetting("cloud_pending_hidden_groups", "");
            if (pendingCatRaw != null && !pendingCatRaw.isEmpty() && db.getCategoryCount(null) > 0) {
                List<String> catIds = getPendingHiddenCategoryIds();
                if (!catIds.isEmpty()) {
                    SQLiteDatabase sqlite = db.getWritableDatabase();
                    sqlite.beginTransaction();
                    try {
                        SQLiteStatement stmt = sqlite.compileStatement("UPDATE categories SET is_hidden = 1 WHERE id = ?");
                        for (String id : catIds) {
                            if (id == null || id.isEmpty()) continue;
                            stmt.bindString(1, id);
                            stmt.executeUpdateDelete();
                        }
                        sqlite.setTransactionSuccessful();
                    } finally {
                        sqlite.endTransaction();
                    }
                }
                db.setSetting("cloud_pending_hidden_groups", "");
            }
        } catch (Exception e) {
            LogSafe.e("KeoDatabase", "applyPendingCloudState cats error", e);
        }
    }

    private void refreshCategoryCount(SQLiteDatabase sqlite, String groupId) {
        if (groupId == null) return;
        sqlite.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0 AND channels.id NOT IN (SELECT channel_id FROM hidden_channels)) WHERE id = ?", new Object[]{groupId});
    }

    void hideChannel(String channelId, String groupId) {
        if (channelId == null) return;
        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.execSQL("INSERT OR REPLACE INTO hidden_channels (channel_id, hidden_at) VALUES (?, ?)", new Object[]{channelId, System.currentTimeMillis()});
        refreshCategoryCount(sqlite, groupId);
    }

    void unhideChannel(String channelId) {
        if (channelId == null) return;
        SQLiteDatabase sqlite = db.getWritableDatabase();
        String groupId = null;
        Cursor gc = null;
        try {
            gc = sqlite.rawQuery("SELECT group_id FROM channels WHERE id = ?", new String[]{channelId});
            if (gc.moveToFirst()) groupId = gc.getString(0);
        } finally {
            if (gc != null) gc.close();
        }
        sqlite.execSQL("DELETE FROM hidden_channels WHERE channel_id = ?", new Object[]{channelId});
        refreshCategoryCount(sqlite, groupId);
    }

    void unhideAllChannels() {
        SQLiteDatabase sqlite = db.getWritableDatabase();
        sqlite.execSQL("DELETE FROM hidden_channels");
        db.updateCategoryCounts();
    }

    int getHiddenChannelCount() {
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT COUNT(*) FROM hidden_channels", null);
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Throwable t) {
            return 0;
        } finally {
            if (c != null) c.close();
        }
    }

    Set<String> getHiddenChannelIds() {
        Set<String> ids = new HashSet<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT channel_id FROM hidden_channels", null);
            while (c.moveToNext()) ids.add(c.getString(0));
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture des identifiants de chaînes masquées", t);
        } finally {
            if (c != null) c.close();
        }
        return ids;
    }

    List<String[]> getHiddenChannels() {
        List<String[]> out = new ArrayList<>();
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = null;
        try {
            c = sqlite.rawQuery("SELECT h.channel_id, c.name, c.group_name FROM hidden_channels h LEFT JOIN channels c ON c.id = h.channel_id ORDER BY c.name COLLATE NOCASE ASC", null);
            while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
        } catch (Throwable t) {
            LogSafe.w("KeoTV/KeoDatabase", "Échec lecture liste des chaînes masquées", t);
        } finally {
            if (c != null) c.close();
        }
        return out;
    }
}
