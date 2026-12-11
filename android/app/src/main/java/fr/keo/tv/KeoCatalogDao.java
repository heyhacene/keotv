package fr.keo.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DAO chargé de la gestion des bouquets (catégories), des chaînes et des insertions en masse.
 */
final class KeoCatalogDao {

    private final KeoDatabase dbHelper;

    KeoCatalogDao(KeoDatabase dbHelper) {
        this.dbHelper = dbHelper;
    }

    // Categories queries
    List<KeoDatabase.CategoryItem> getCategories(String type, boolean includeFavs, String playlistFilterId) {
        List<KeoDatabase.CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();

        // Add virtual favorites bouquet for live channels if requested
        if (includeFavs && ("live".equals(type) || type == null)) {
            int favCount = dbHelper.getFavoriteCount(null, playlistFilterId);
            if (favCount > 0) {
                KeoDatabase.CategoryItem fav = new KeoDatabase.CategoryItem("grp_favs", "⭐ Favoris", "live", favCount, -100);
                list.add(fav);
            }
        }

        boolean isParentalLocked = "true".equals(dbHelper.getSetting("parental_locked", "false"));
        StringBuilder sql = new StringBuilder("SELECT id, name, type, count, custom_order, is_hidden, is_adult, playlist_id FROM categories WHERE is_hidden = 0");
        if (isParentalLocked) {
            sql.append(" AND is_adult = 0");
        }
        List<String> argList = new ArrayList<>();
        if (type != null && !type.isEmpty()) {
            sql.append(" AND type = ?");
            argList.add(type);
        }
        KeoPlaylistDao.appendPlaylistFilter(sql, argList, "", playlistFilterId);
        sql.append(" ORDER BY custom_order ASC");

        String[] args = argList.isEmpty() ? null : argList.toArray(new String[0]);
        Cursor c = db.rawQuery(sql.toString(), args);
        while (c.moveToNext()) {
            KeoDatabase.CategoryItem item = new KeoDatabase.CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.isHidden = c.getInt(5) == 1;
            item.isAdult = c.getInt(6) == 1;
            item.playlistId = c.getColumnCount() > 7 ? c.getString(7) : null;
            list.add(item);
        }
        c.close();
        return list;
    }

    List<KeoDatabase.CategoryItem> getAllCategoriesForManager(String type) {
        List<KeoDatabase.CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT id, name, type, count, custom_order, is_hidden, is_adult, playlist_id FROM categories";
        String[] args = null;
        if (type != null && !type.isEmpty()) {
            sql += " WHERE type = ?";
            args = new String[]{type};
        }
        sql += " ORDER BY custom_order ASC, name ASC";
        Cursor c = db.rawQuery(sql, args);
        while (c != null && c.moveToNext()) {
            KeoDatabase.CategoryItem item = new KeoDatabase.CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.isHidden = c.getInt(5) == 1;
            item.isAdult = c.getInt(6) == 1;
            item.playlistId = c.getColumnCount() > 7 ? c.getString(7) : null;
            list.add(item);
        }
        if (c != null) c.close();
        return list;
    }

    void updateCategoryOrder(String catId, int order) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("custom_order", order);
        db.update("categories", cv, "id = ?", new String[]{catId});
    }

    void swapCategoryOrder(String catId1, int order1, String catId2, int order2) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv1 = new ContentValues();
            cv1.put("custom_order", order2);
            db.update("categories", cv1, "id = ?", new String[]{catId1});

            ContentValues cv2 = new ContentValues();
            cv2.put("custom_order", order1);
            db.update("categories", cv2, "id = ?", new String[]{catId2});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void toggleCategoryHidden(String catId, boolean hidden) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("is_hidden", hidden ? 1 : 0);
        db.update("categories", cv, "id = ?", new String[]{catId});
    }

    void resetCategoryOrder(String type) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.execSQL("UPDATE categories SET custom_order = (SELECT count(*) FROM categories c2 WHERE c2.type = categories.type AND c2.name < categories.name) WHERE type = ?", new String[]{type});
    }

    void swapChannelOrder(String chId1, int num1, String chId2, int num2) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv1 = new ContentValues();
            cv1.put("num", num2);
            db.update("channels", cv1, "id = ?", new String[]{chId1});

            ContentValues cv2 = new ContentValues();
            cv2.put("num", num1);
            db.update("channels", cv2, "id = ?", new String[]{chId2});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    List<KeoDatabase.CategoryItem> getReplayCategories(String playlistFilterId) {
        List<KeoDatabase.CategoryItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT c.id, c.name, c.type, count(ch.id) as cnt, c.custom_order, c.playlist_id "
                + "FROM categories c JOIN channels ch ON c.id = ch.group_id "
                + "WHERE ch.tv_archive = 1 AND ch.is_separator = 0");
        List<String> argList = new ArrayList<>();
        KeoPlaylistDao.appendPlaylistFilter(sql, argList, "c.", playlistFilterId);
        sql.append(" GROUP BY c.id ORDER BY c.custom_order ASC, c.name ASC");
        Cursor c = db.rawQuery(sql.toString(), argList.isEmpty() ? null : argList.toArray(new String[0]));
        while (c.moveToNext()) {
            KeoDatabase.CategoryItem item = new KeoDatabase.CategoryItem(
                    c.getString(0),
                    c.getString(1),
                    c.getString(2),
                    c.getInt(3),
                    c.getInt(4)
            );
            item.playlistId = c.getColumnCount() > 5 ? c.getString(5) : null;
            list.add(item);
        }
        c.close();
        // Fallback: if provider does not tag tv_archive=1, display all live bouquets for Replay
        if (list.isEmpty()) {
            return getCategories("live", true, playlistFilterId);
        }
        return list;
    }

    List<KeoDatabase.ChannelItem> getReplayChannelsByGroup(String groupId) {
        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = null;
        try {
            c = db.rawQuery("SELECT " + KeoDatabase.CHANNEL_COLUMNS
                    + " FROM channels WHERE group_id = ? AND tv_archive = 1 AND is_separator = 0" + KeoDatabase.NOT_HIDDEN + " ORDER BY num ASC, name ASC", new String[]{groupId});
            while (c != null && c.moveToNext()) {
                list.add(dbHelper.cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getReplayChannelsByGroup primary query failed", t);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                c = db.rawQuery("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE group_id = ? AND tv_archive = 1 AND is_separator = 0 ORDER BY num ASC, name ASC", new String[]{groupId});
                while (c != null && c.moveToNext()) {
                    list.add(dbHelper.cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getReplayChannelsByGroup fallback failed", t2);
            }
        } finally {
            if (c != null) {
                try { c.close(); } catch (Exception ignored) {
                    // ignoré volontairement : fermeture du curseur SQLite
                }
            }
        }
        // Fallback: if provider does not tag tv_archive=1, display all bouquet channels for Replay
        if (list.isEmpty()) {
            return getChannelsByGroup(groupId);
        }
        return list;
    }

    List<KeoDatabase.ChannelItem> getChannelsByGroup(String groupId) {
        return getChannelsByGroupInternal(groupId, false);
    }

    List<KeoDatabase.ChannelItem> getChannelsByGroupIncludeHidden(String groupId) {
        return getChannelsByGroupInternal(groupId, true);
    }

    private List<KeoDatabase.ChannelItem> getChannelsByGroupInternal(String groupId, boolean includeHidden) {
        if ("grp_favs".equals(groupId)) {
            return dbHelper.getFavoriteChannels();
        }

        List<KeoDatabase.ChannelItem> list = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        Cursor c = null;
        String hiddenClause = includeHidden ? "" : KeoDatabase.NOT_HIDDEN;
        try {
            c = db.rawQuery("SELECT " + KeoDatabase.CHANNEL_COLUMNS
                    + " FROM channels WHERE group_id = ? AND is_separator = 0" + hiddenClause + " ORDER BY num ASC, name ASC", new String[]{groupId});
            while (c != null && c.moveToNext()) {
                list.add(dbHelper.cursorToChannel(c));
            }
        } catch (Throwable t) {
            LogSafe.w("KeoDatabase", "getChannelsByGroup primary query failed", t);
            if (c != null) { try { c.close(); } catch (Exception ignored) {
                // ignoré volontairement : fermeture du curseur SQLite
            } c = null; }
            try {
                c = db.rawQuery("SELECT id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id FROM channels WHERE group_id = ? AND is_separator = 0 ORDER BY num ASC, name ASC", new String[]{groupId});
                while (c != null && c.moveToNext()) {
                    list.add(dbHelper.cursorToChannel(c));
                }
            } catch (Throwable t2) {
                LogSafe.e("KeoDatabase", "getChannelsByGroup fallback failed", t2);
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

    // High performance bulk inserts in atomic transaction with auto-schema repair
    void bulkInsertCategories(List<KeoDatabase.CategoryItem> categories, String typeToClear, String playlistId) {
        String targetPlId = (playlistId != null && !playlistId.isEmpty()) ? playlistId : "active_xtream";
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        dbHelper.ensureColumnsExist(db);
        try {
            doBulkInsertCategories(db, categories, typeToClear, targetPlId);
        } catch (android.database.sqlite.SQLiteException e) {
            LogSafe.e("KeoDatabase", "bulkInsertCategories failed, repairing schema", e);
            try {
                db.execSQL("DROP TABLE IF EXISTS categories");
                dbHelper.onCreate(db);
                doBulkInsertCategories(db, categories, typeToClear, targetPlId);
            } catch (Exception retryEx) {
                LogSafe.e("KeoDatabase", "Retry bulkInsertCategories failed", retryEx);
            }
        }
    }

    private void doBulkInsertCategories(SQLiteDatabase db, List<KeoDatabase.CategoryItem> categories, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            // Read existing user customization (custom_order & is_hidden) before clearing/replacing
            Map<String, int[]> customPrefs = new HashMap<>();
            Cursor c = null;
            try {
                c = db.rawQuery("SELECT id, custom_order, is_hidden FROM categories WHERE playlist_id = ?", new String[]{playlistId});
                while (c != null && c.moveToNext()) {
                    customPrefs.put(c.getString(0), new int[]{c.getInt(1), c.getInt(2)});
                }
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec lecture préférences de tri des bouquets", e);
            } finally {
                if (c != null) c.close();
            }

            if (typeToClear != null && !typeToClear.isEmpty()) {
                db.execSQL("DELETE FROM categories WHERE type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO categories (id, name, type, count, custom_order, icon, is_hidden, is_adult, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)");

            for (KeoDatabase.CategoryItem cat : categories) {
                int order = cat.customOrder;
                boolean hidden = cat.isHidden;
                if (customPrefs.containsKey(cat.id)) {
                    int[] p = customPrefs.get(cat.id);
                    if (p != null) {
                        order = p[0];
                        hidden = p[1] == 1;
                    }
                }
                String catPlId = (cat.playlistId != null && !cat.playlistId.isEmpty()) ? cat.playlistId : playlistId;
                stmt.bindString(1, cat.id);
                stmt.bindString(2, cat.name != null ? cat.name : "");
                stmt.bindString(3, cat.type != null ? cat.type : "live");
                stmt.bindLong(4, cat.count);
                stmt.bindLong(5, order);
                stmt.bindString(6, "Tv");
                stmt.bindLong(7, hidden ? 1 : 0);
                stmt.bindLong(8, cat.isAdult ? 1 : 0);
                stmt.bindString(9, catPlId);
                stmt.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void bulkInsertChannels(List<KeoDatabase.ChannelItem> channels, String typeToClear, String playlistId) {
        String targetPlId = (playlistId != null && !playlistId.isEmpty()) ? playlistId : "active_xtream";
        dbHelper.invalidateVodCatalogCache();
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        dbHelper.ensureColumnsExist(db);
        try {
            doBulkInsertChannels(db, channels, typeToClear, targetPlId);
        } catch (Throwable e) {
            LogSafe.e("KeoDatabase", "bulkInsertChannels failed", e);
            try {
                doBaseBulkInsertChannels(db, channels, typeToClear, targetPlId);
            } catch (Throwable retryEx) {
                LogSafe.e("KeoDatabase", "Fallback base bulkInsertChannels failed", retryEx);
            }
        }
        dbHelper.invalidateVodCatalogCache();
    }

    private void doBaseBulkInsertChannels(SQLiteDatabase db, List<KeoDatabase.ChannelItem> channels, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            java.util.Set<String> existingFavIds = new java.util.HashSet<>();
            if (typeToClear != null && !typeToClear.isEmpty()) {
                Cursor fc = null;
                try {
                    fc = db.rawQuery("SELECT id FROM channels WHERE is_fav = 1 AND stream_type = ? AND playlist_id = ?", new String[]{typeToClear, playlistId});
                    while (fc != null && fc.moveToNext()) {
                        existingFavIds.add(fc.getString(0));
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec préservation des favoris existants", e);
                } finally {
                    if (fc != null) try { fc.close(); } catch (Exception ignored) {
                        // ignoré volontairement : fermeture du curseur SQLite
                    }
                }
                db.execSQL("DELETE FROM channels WHERE stream_type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO channels (id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            for (KeoDatabase.ChannelItem ch : channels) {
                boolean isFav = ch.isFav || existingFavIds.contains(ch.id);
                String chPlId = (ch.playlistId != null && !ch.playlistId.isEmpty()) ? ch.playlistId : playlistId;
                stmt.bindString(1, ch.id != null ? ch.id : "");
                stmt.bindString(2, ch.name != null ? ch.name : "");
                stmt.bindLong(3, ch.num);
                stmt.bindString(4, ch.groupId != null ? ch.groupId : "");
                stmt.bindString(5, ch.groupName != null ? ch.groupName : "");
                stmt.bindString(6, ch.streamUrl != null ? ch.streamUrl : "");
                stmt.bindString(7, ch.streamType != null ? ch.streamType : "live");
                stmt.bindString(8, ch.logo != null ? ch.logo : "");
                stmt.bindLong(9, isFav ? 1 : 0);
                stmt.bindString(10, ch.resolution != null ? ch.resolution : "HD");
                stmt.bindLong(11, ch.isSeparator ? 1 : 0);
                stmt.bindString(12, ch.streamId != null ? ch.streamId : "");
                stmt.bindLong(13, ch.tvArchive);
                stmt.bindLong(14, ch.tvArchiveDuration);
                stmt.bindString(15, ch.epgChannelId != null ? ch.epgChannelId : "");
                stmt.bindString(16, chPlId);
                stmt.executeInsert();
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void doBulkInsertChannels(SQLiteDatabase db, List<KeoDatabase.ChannelItem> channels, String typeToClear, String playlistId) {
        db.beginTransaction();
        try {
            java.util.Map<String, String[]> cachedMeta = new java.util.HashMap<>();
            if (typeToClear != null && !typeToClear.isEmpty()) {
                Cursor mc = null;
                try {
                    mc = db.rawQuery("SELECT id, is_fav, movie_cast, director, plot, genre, release_date, rating FROM channels WHERE stream_type = ? AND playlist_id = ?", new String[]{typeToClear, playlistId});
                    while (mc != null && mc.moveToNext()) {
                        String id = mc.getString(0);
                        int isFav = mc.getInt(1);
                        String cast = mc.getString(2);
                        String director = mc.getString(3);
                        String plot = mc.getString(4);
                        String genre = mc.getString(5);
                        String releaseDate = mc.getString(6);
                        String rating = mc.getString(7);
                        if (isFav == 1 || (cast != null && !cast.isEmpty()) || (director != null && !director.isEmpty())) {
                            cachedMeta.put(id, new String[]{String.valueOf(isFav), cast, director, plot, genre, releaseDate, rating});
                        }
                    }
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec préservation métadonnées chaînes/VOD", e);
                } finally {
                    if (mc != null) try { mc.close(); } catch (Exception ignored) {
                        // ignoré volontairement : fermeture du curseur SQLite
                    }
                }

                db.execSQL("DELETE FROM channels WHERE stream_type = ? AND playlist_id = ?",
                        new String[]{typeToClear, playlistId});
                try {
                    db.execSQL("DELETE FROM movie_actors WHERE stream_type = ? AND playlist_id = ?",
                            new String[]{typeToClear, playlistId});
                } catch (Exception e) {
                    LogSafe.w("KeoTV/KeoDatabase", "Échec nettoyage table movie_actors", e);
                }
            }
            SQLiteStatement stmt = db.compileStatement(
                    "INSERT OR REPLACE INTO channels (id, name, num, group_id, group_name, stream_url, stream_type, logo, is_fav, resolution, is_separator, stream_id, tv_archive, tv_archive_duration, epg_channel_id, movie_cast, director, plot, genre, release_date, rating, playlist_id) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            SQLiteStatement actorStmt = null;
            try {
                actorStmt = db.compileStatement(
                        "INSERT OR IGNORE INTO movie_actors (channel_id, actor_name, stream_type, playlist_id) VALUES (?, ?, ?, ?)");
            } catch (Exception e) {
                LogSafe.w("KeoTV/KeoDatabase", "Échec préparation insertion movie_actors", e);
            }

            for (KeoDatabase.ChannelItem ch : channels) {
                String[] cached = cachedMeta.get(ch.id);
                boolean isFav = ch.isFav || (cached != null && "1".equals(cached[0]));
                String cast = (ch.cast != null && !ch.cast.isEmpty()) ? ch.cast : (cached != null && cached[1] != null ? cached[1] : "");
                String director = (ch.director != null && !ch.director.isEmpty()) ? ch.director : (cached != null && cached[2] != null ? cached[2] : "");
                String plot = (ch.plot != null && !ch.plot.isEmpty()) ? ch.plot : (cached != null && cached[3] != null ? cached[3] : "");
                String genre = (ch.genre != null && !ch.genre.isEmpty()) ? ch.genre : (cached != null && cached[4] != null ? cached[4] : "");
                String releaseDate = (ch.releaseDate != null && !ch.releaseDate.isEmpty()) ? ch.releaseDate : (cached != null && cached[5] != null ? cached[5] : "");
                String rating = (ch.rating != null && !ch.rating.isEmpty()) ? ch.rating : (cached != null && cached[6] != null ? cached[6] : "");
                String chPlId = (ch.playlistId != null && !ch.playlistId.isEmpty()) ? ch.playlistId : playlistId;

                stmt.bindString(1, ch.id != null ? ch.id : "");
                stmt.bindString(2, ch.name != null ? ch.name : "");
                stmt.bindLong(3, ch.num);
                stmt.bindString(4, ch.groupId != null ? ch.groupId : "");
                stmt.bindString(5, ch.groupName != null ? ch.groupName : "");
                stmt.bindString(6, ch.streamUrl != null ? ch.streamUrl : "");
                stmt.bindString(7, ch.streamType != null ? ch.streamType : "live");
                stmt.bindString(8, ch.logo != null ? ch.logo : "");
                stmt.bindLong(9, isFav ? 1 : 0);
                stmt.bindString(10, ch.resolution != null ? ch.resolution : "HD");
                stmt.bindLong(11, ch.isSeparator ? 1 : 0);
                stmt.bindString(12, ch.streamId != null ? ch.streamId : "");
                stmt.bindLong(13, ch.tvArchive);
                stmt.bindLong(14, ch.tvArchiveDuration);
                stmt.bindString(15, ch.epgChannelId != null ? ch.epgChannelId : "");
                stmt.bindString(16, cast);
                stmt.bindString(17, director);
                stmt.bindString(18, plot);
                stmt.bindString(19, genre);
                stmt.bindString(20, releaseDate);
                stmt.bindString(21, rating);
                stmt.bindString(22, chPlId);
                stmt.executeInsert();

                if (actorStmt != null && !cast.trim().isEmpty()) {
                    try {
                        String[] actors = cast.split("[,;/]");
                        for (String a : actors) {
                            String actorName = a.trim();
                            if (actorName.length() > 1) {
                                actorStmt.bindString(1, ch.id != null ? ch.id : "");
                                actorStmt.bindString(2, actorName);
                                actorStmt.bindString(3, ch.streamType != null ? ch.streamType : "vod");
                                actorStmt.bindString(4, chPlId);
                                actorStmt.executeInsert();
                            }
                        }
                    } catch (Exception e) {
                        LogSafe.w("KeoTV/KeoDatabase", "Échec insertion acteurs VOD", e);
                    }
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    // Category count update
    void updateCategoryCounts() {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        try {
            db.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0 AND channels.id NOT IN (SELECT channel_id FROM hidden_channels))");
        } catch (Throwable t) {
            db.execSQL("UPDATE categories SET count = (SELECT COUNT(*) FROM channels WHERE channels.group_id = categories.id AND channels.is_separator = 0)");
        }
    }

    int getChannelCount(String streamType, String playlistFilterId) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM channels WHERE is_separator = 0");
        List<String> args = new ArrayList<>();
        if (streamType != null) {
            sql.append(" AND stream_type = ?");
            args.add(streamType);
        }
        KeoPlaylistDao.appendPlaylistFilter(sql, args, "", playlistFilterId);
        Cursor c = db.rawQuery(sql.toString(), args.isEmpty() ? null : args.toArray(new String[0]));
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }

    int getCategoryCount(String type) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql = "SELECT COUNT(*) FROM categories";
        String[] args = null;
        if (type != null) {
            sql += " WHERE type = ?";
            args = new String[]{type};
        }
        Cursor c = db.rawQuery(sql, args);
        int cnt = 0;
        if (c.moveToFirst()) cnt = c.getInt(0);
        c.close();
        return cnt;
    }
}
