package fr.keo.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

/**
 * Accès à la table {@code settings} (clé/valeur persistante de {@link KeoDatabase}).
 */
final class KeoSettingsDao {

    private final KeoDatabase db;

    KeoSettingsDao(KeoDatabase db) {
        this.db = db;
    }

    String getSetting(String key, String defValue) {
        SQLiteDatabase sqlite = db.getReadableDatabase();
        Cursor c = sqlite.rawQuery("SELECT value FROM settings WHERE key = ?", new String[]{key});
        String val = defValue;
        if (c.moveToFirst()) val = c.getString(0);
        c.close();
        return val;
    }

    void setSetting(String key, String value) {
        SQLiteDatabase sqlite = db.getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("key", key);
        cv.put("value", value);
        sqlite.insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }
}
