package fr.pastille.contacts;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Les discussions et le contact de chaque widget, gardés sur le téléphone. À utiliser sur le fil principal. */
final class Store {
    private static final String TAG = "Pastille";
    private static final String KEY_CHATS = "chats";
    private static final String WIDGET = "widget_";
    private static final int MAX_CHATS = 100;

    private Store() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("pastille", Context.MODE_PRIVATE);
    }

    /** Toutes les discussions, la plus récente d'abord. */
    static List<Chat> chats(Context context) {
        List<Chat> chats = new ArrayList<>();
        try {
            JSONObject all = new JSONObject(prefs(context).getString(KEY_CHATS, "{}"));
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String key = it.next();
                chats.add(Chat.fromJson(key, all.getJSONObject(key)));
            }
        } catch (JSONException e) {
            Log.e(TAG, "Discussions illisibles", e);
        }
        chats.sort((a, b) -> Long.compare(b.last, a.last));
        return chats;
    }

    static Chat chat(Context context, String key) {
        for (Chat chat : chats(context)) if (chat.key.equals(key)) return chat;
        return null;
    }

    static Chat create() {
        return new Chat(UUID.randomUUID().toString());
    }

    static void save(Context context, Chat changed) {
        List<Chat> chats = chats(context);
        chats.removeIf(chat -> chat.key.equals(changed.key));
        chats.add(0, changed);
        write(context, chats);
    }

    static void forget(Context context, String key) {
        List<Chat> chats = chats(context);
        chats.removeIf(chat -> chat.key.equals(key));
        write(context, chats);
        photoFile(context, key).delete();
    }

    private static void write(Context context, List<Chat> chats) {
        JSONObject all = new JSONObject();
        int kept = 0;
        try {
            for (Chat chat : chats) {
                if (kept >= MAX_CHATS && !prefs(context).getAll().containsValue(chat.key)) {
                    photoFile(context, chat.key).delete();
                    continue;
                }
                all.put(chat.key, chat.toJson());
                kept++;
            }
        } catch (JSONException e) {
            Log.e(TAG, "Discussions non enregistrées", e);
            return;
        }
        prefs(context).edit().putString(KEY_CHATS, all.toString()).apply();
    }

    static Chat ofWidget(Context context, int widgetId) {
        String key = prefs(context).getString(WIDGET + widgetId, null);
        return key == null ? null : chat(context, key);
    }

    static void setWidget(Context context, int widgetId, String key) {
        prefs(context).edit().putString(WIDGET + widgetId, key).apply();
    }

    static void removeWidget(Context context, int widgetId) {
        prefs(context).edit().remove(WIDGET + widgetId).apply();
    }

    private static File photoFile(Context context, String key) {
        return new File(context.getFilesDir(), key + ".png");
    }

    static Bitmap photo(Context context, String key) {
        return BitmapFactory.decodeFile(photoFile(context, key).getPath());
    }

    static void setPhoto(Context context, String key, Bitmap photo) {
        try (FileOutputStream out = new FileOutputStream(photoFile(context, key))) {
            photo.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            Log.w(TAG, "Photo non enregistrée", e);
        }
    }
}
