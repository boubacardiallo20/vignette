package fr.pastille.contacts;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;

/** Une discussion et l'heure de ses messages non lus. Le texte des messages n'est jamais gardé. */
final class Chat {
    private static final int MAX_TIMES = 500;

    final String key;
    String name = "";
    /** L'identifiant donné par WhatsApp, vide tant qu'aucun message n'est arrivé. */
    String whatsappId = "";
    /** Le numéro international, en chiffres seulement, ou vide. */
    String number = "";
    String app = Listener.WHATSAPP;
    long readAt;
    long last;
    /** La notification a été balayée : les messages restent non lus. */
    boolean dismissed;
    /** La photo a été choisie à la main : celle de WhatsApp ne la remplace pas. */
    boolean ownPhoto;
    /** Pour chaque heure, combien de messages. */
    private final TreeMap<Long, Integer> unread = new TreeMap<>();

    Chat(String key) {
        this.key = key;
    }

    int count() {
        int sum = 0;
        for (int n : unread.values()) sum += n;
        return sum;
    }

    /** Ajoute les messages d'une notification. Les mêmes messages, affichés à nouveau, ne comptent qu'une fois. */
    void add(Map<Long, Integer> times) {
        for (Map.Entry<Long, Integer> entry : times.entrySet()) {
            if (entry.getKey() > readAt) unread.merge(entry.getKey(), entry.getValue(), Math::max);
            last = Math.max(last, entry.getKey());
        }
        while (unread.size() > MAX_TIMES) unread.pollFirstEntry();
    }

    /** Tout ce qui est arrivé jusqu'à time est lu. */
    void readUntil(long time) {
        readAt = Math.max(readAt, time);
        unread.headMap(readAt, true).clear();
    }

    void readAll() {
        readUntil(last);
        dismissed = false;
    }

    JSONObject toJson() throws JSONException {
        JSONObject times = new JSONObject();
        for (Map.Entry<Long, Integer> entry : unread.entrySet()) times.put(String.valueOf(entry.getKey()), entry.getValue());
        return new JSONObject().put("name", name).put("whatsappId", whatsappId).put("number", number).put("app", app)
                .put("readAt", readAt).put("last", last).put("dismissed", dismissed).put("ownPhoto", ownPhoto).put("unread", times);
    }

    static Chat fromJson(String key, JSONObject json) throws JSONException {
        Chat chat = new Chat(key);
        chat.name = json.getString("name");
        chat.whatsappId = json.getString("whatsappId");
        chat.number = json.getString("number");
        chat.app = json.getString("app");
        chat.readAt = json.getLong("readAt");
        chat.last = json.getLong("last");
        chat.dismissed = json.getBoolean("dismissed");
        chat.ownPhoto = json.getBoolean("ownPhoto");
        JSONObject times = json.getJSONObject("unread");
        for (Iterator<String> it = times.keys(); it.hasNext(); ) {
            String time = it.next();
            chat.unread.put(Long.parseLong(time), times.getInt(time));
        }
        return chat;
    }
}
