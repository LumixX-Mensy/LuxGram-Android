/*
 * AyuGram features ported to Telegram for Android 13.4.6.
 * Based on AyuGram4A (c) Radolyn, 2023. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

/** Previous versions of edited messages. Written only when an edit arrives. */
public final class AyuHistory extends SQLiteOpenHelper {

    public static final class Revision {
        /** when this text was replaced, unix time */
        public int date;
        public String text;
        /** name of the replaced file, null when only the text changed */
        public String media;
    }

    private static volatile AyuHistory instance;

    public static AyuHistory getInstance() {
        if (instance == null) {
            synchronized (AyuHistory.class) {
                if (instance == null) {
                    instance = new AyuHistory();
                }
            }
        }
        return instance;
    }

    private AyuHistory() {
        super(ApplicationLoader.applicationContext, "ayu_history.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE edits(id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER, dialog_id INTEGER, mid INTEGER, date INTEGER, text TEXT, media TEXT)");
        db.execSQL("CREATE INDEX edits_idx ON edits(user_id, dialog_id, mid)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}

    /** Called on the storage queue, right before the old version of a message is overwritten. */
    public void onMessageEdited(int account, long dialogId, TLRPC.Message oldMessage, TLRPC.Message newMessage, boolean sameMedia) {
        if (!AyuConfig.saveMessagesHistory) {
            return;
        }
        try {
            final boolean hadMedia = MessageObject.getPhoto(oldMessage) != null || MessageObject.getDocument(oldMessage) != null;
            final boolean mediaChanged = hadMedia && !sameMedia;
            final String oldText = oldMessage.message == null ? "" : oldMessage.message;
            final String newText = newMessage.message == null ? "" : newMessage.message;
            if (!mediaChanged && (oldText.equals(newText) || TextUtils.isEmpty(oldText))) {
                return;
            }
            final ContentValues values = new ContentValues();
            values.put("user_id", UserConfig.getInstance(account).getClientUserId());
            values.put("dialog_id", dialogId);
            values.put("mid", oldMessage.id);
            values.put("date", newMessage.edit_date != 0 ? newMessage.edit_date : (int) (System.currentTimeMillis() / 1000));
            values.put("text", oldText);
            if (mediaChanged) {
                final TLRPC.Document document = MessageObject.getDocument(oldMessage);
                final String name = document == null ? null : FileLoader.getDocumentFileName(document);
                values.put("media", TextUtils.isEmpty(name) ? AyuStrings.get(AyuStrings.MEDIA) : name);
            }
            getWritableDatabase().insert("edits", null, values);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public ArrayList<Revision> getRevisions(int account, long dialogId, int messageId) {
        final ArrayList<Revision> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
            "SELECT date, text, media FROM edits WHERE user_id = ? AND dialog_id = ? AND mid = ? ORDER BY id",
            new String[] {String.valueOf(UserConfig.getInstance(account).getClientUserId()), String.valueOf(dialogId), String.valueOf(messageId)}
        )) {
            while (cursor.moveToNext()) {
                final Revision revision = new Revision();
                revision.date = cursor.getInt(0);
                revision.text = cursor.getString(1);
                revision.media = cursor.isNull(2) ? null : cursor.getString(2);
                result.add(revision);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return result;
    }

    public void clear() {
        try {
            getWritableDatabase().delete("edits", null, null);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}
