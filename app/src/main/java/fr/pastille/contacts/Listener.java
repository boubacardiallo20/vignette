package fr.pastille.contacts;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Compte les messages des notifications de WhatsApp. Toutes les autres applications sont ignorées. */
public class Listener extends NotificationListenerService {
    static final String WHATSAPP = "com.whatsapp";
    private static final String WHATSAPP_BUSINESS = "com.whatsapp.w4b";
    private static final String TAG = "Pastille";
    // WhatsApp peut retirer une notification puis la remettre aussitôt : on attend avant de conclure à une lecture.
    private static final long READ_DELAY = 2000;

    /** Pour chaque discussion, de quoi l'ouvrir tant que sa notification est là. */
    private static final Map<String, PendingIntent> OPENERS = new HashMap<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Runnable> pendingReads = new HashMap<>();
    /** Clé de notification vers clé de discussion. */
    private final Map<String, String> active = new HashMap<>();

    static PendingIntent opener(String chatKey) {
        return OPENERS.get(chatKey);
    }

    @Override
    public void onListenerConnected() {
        active.clear();
        OPENERS.clear();
        StatusBarNotification[] shown = getActiveNotifications();
        if (shown != null) for (StatusBarNotification sbn : shown) read(sbn);
        // Lues pendant que l'application n'écoutait pas.
        Set<String> present = new HashSet<>(active.values());
        for (Chat chat : Store.chats(this)) {
            if (chat.count() > 0 && !chat.dismissed && !present.contains(chat.key)) {
                chat.readAll();
                Store.save(this, chat);
            }
        }
        BadgeWidget.refreshAll(this);
    }

    @Override
    public void onListenerDisconnected() {
        BadgeWidget.refreshAll(this);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (read(sbn)) BadgeWidget.refreshAll(this);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap ranking, int reason) {
        String key = active.remove(sbn.getKey());
        if (key == null) return;
        OPENERS.remove(key);
        if (reason == REASON_APP_CANCEL || reason == REASON_APP_CANCEL_ALL || reason == REASON_CLICK) {
            Runnable markRead = () -> {
                pendingReads.remove(key);
                Chat chat = Store.chat(this, key);
                if (chat == null) return;
                chat.readAll();
                Store.save(this, chat);
                BadgeWidget.refreshAll(this);
            };
            Runnable old = pendingReads.put(key, markRead);
            if (old != null) handler.removeCallbacks(old);
            handler.postDelayed(markRead, READ_DELAY);
        } else {
            Chat chat = Store.chat(this, key);
            if (chat == null) return;
            chat.dismissed = true;
            Store.save(this, chat);
        }
    }

    /** Vrai si la notification est celle d'une discussion WhatsApp. */
    private boolean read(StatusBarNotification sbn) {
        String app = sbn.getPackageName();
        if (!WHATSAPP.equals(app) && !WHATSAPP_BUSINESS.equals(app)) return false;
        Notification notification = sbn.getNotification();
        if ((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        Bundle extras = notification.extras;
        Parcelable[] bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (bundles == null || bundles.length == 0) return false;
        List<Notification.MessagingStyle.Message> messages = Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles);

        Person me = extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
        String myName = me == null || me.getName() == null ? null : me.getName().toString();
        Map<Long, Integer> times = new TreeMap<>();
        long answeredAt = 0;
        Icon senderIcon = null;
        for (Notification.MessagingStyle.Message message : messages) {
            Person sender = message.getSenderPerson();
            boolean mine = sender == null || sender.getName() == null || sender.getName().toString().equals(myName);
            if (mine) {
                answeredAt = Math.max(answeredAt, message.getTimestamp());
            } else {
                times.merge(message.getTimestamp(), 1, Integer::sum);
                senderIcon = sender.getIcon();
            }
        }

        boolean group = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION);
        CharSequence title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        if (title == null || title.length() == 0) title = extras.getCharSequence(Notification.EXTRA_TITLE);
        String name = title == null ? "" : clean(title.toString());
        String id = notification.getShortcutId() != null ? notification.getShortcutId() : name;
        if (id.isEmpty()) return false;

        Chat chat = find(app, id, name, group);
        chat.whatsappId = id;
        chat.app = app;
        if (!name.isEmpty()) chat.name = name;
        if (!number(id).isEmpty()) chat.number = number(id);
        chat.add(times);
        if (answeredAt > 0) chat.readUntil(answeredAt);
        chat.dismissed = false;

        Runnable markRead = pendingReads.remove(chat.key);
        if (markRead != null) handler.removeCallbacks(markRead);
        active.put(sbn.getKey(), chat.key);
        if (notification.contentIntent != null) OPENERS.put(chat.key, notification.contentIntent);
        Store.save(this, chat);

        if (!chat.ownPhoto) {
            Icon icon = notification.getLargeIcon() != null ? notification.getLargeIcon() : group ? null : senderIcon;
            savePhoto(chat, icon);
        }
        return true;
    }

    private void savePhoto(Chat chat, Icon icon) {
        if (icon == null) return;
        try {
            Drawable drawable = icon.loadDrawable(this);
            if (drawable != null) Store.setPhoto(this, chat.key, Avatar.square(drawable));
        } catch (RuntimeException e) {
            Log.w(TAG, "Photo illisible", e);
        }
    }

    /** La discussion connue, ou le contact ajouté à la main qui lui correspond, ou une nouvelle. */
    private Chat find(String app, String id, String name, boolean group) {
        List<Chat> chats = Store.chats(this);
        for (Chat chat : chats) if (chat.app.equals(app) && chat.whatsappId.equals(id)) return chat;
        if (!group) {
            for (Chat chat : chats) {
                if (chat.whatsappId.isEmpty() && (sameNumber(chat.number, number(id)) || chat.name.equalsIgnoreCase(name))) return chat;
            }
        }
        return Store.create();
    }

    /** « Famille (3 messages) » devient « Famille ». */
    static String clean(String title) {
        return title.replaceFirst("\\s*\\(\\d+\\s[^()]*\\)\\s*:?\\s*$", "").trim();
    }

    /** Le numéro contenu dans « 221771234567@s.whatsapp.net », sinon vide. */
    static String number(String id) {
        return id.matches("\\d{8,15}@s\\.whatsapp\\.net") ? id.substring(0, id.indexOf('@')) : "";
    }

    /** Compare les 9 derniers chiffres, sans l'indicatif du pays. */
    static boolean sameNumber(String a, String b) {
        return a.length() >= 9 && b.length() >= 9 && a.substring(a.length() - 9).equals(b.substring(b.length() - 9));
    }
}
