package fr.pastille.contacts;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

/** Un contact, sa photo et le nombre de ses messages non lus. */
public class BadgeWidget extends AppWidgetProvider {
    static final String ACTION_PINNED = "fr.pastille.contacts.PINNED";
    static final String EXTRA_CHAT = "chat";

    static ComponentName component(Context context) {
        return new ComponentName(context, BadgeWidget.class);
    }

    static boolean hasAccess(Context context) {
        return context.getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(context, Listener.class));
    }

    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : manager.getAppWidgetIds(component(context))) refresh(context, manager, id);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_PINNED.equals(intent.getAction())) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            String chat = intent.getStringExtra(EXTRA_CHAT);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID || chat == null) return;
            Store.setWidget(context, id, chat);
            refresh(context, AppWidgetManager.getInstance(context), id);
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) refresh(context, manager, id);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        for (int id : ids) Store.removeWidget(context, id);
    }

    /** Ce que dit TalkBack pour une discussion. */
    static String describe(Context context, Chat chat) {
        if (!hasAccess(context)) return context.getString(R.string.no_access, chat.name);
        int count = chat.count();
        return count == 0 ? context.getString(R.string.none_unread, chat.name)
                : context.getResources().getQuantityString(R.plurals.unread, count, count, chat.name);
    }

    private static void refresh(Context context, AppWidgetManager manager, int id) {
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.widget);
        Chat chat = Store.ofWidget(context, id);
        boolean access = hasAccess(context);
        Intent open;
        if (chat == null) {
            view.setImageViewResource(R.id.avatar, R.mipmap.ic_launcher);
            view.setTextViewText(R.id.name, context.getString(R.string.choose_short));
            view.setContentDescription(android.R.id.background, context.getString(R.string.status_choose));
            open = new Intent(context, MainActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        } else {
            int count = chat.count();
            String badge = !access ? "!" : count == 0 ? null : count > 99 ? "99+" : String.valueOf(count);
            view.setImageViewBitmap(R.id.avatar, Avatar.draw(Store.photo(context, chat.key), chat.name, badge, !access));
            view.setTextViewText(R.id.name, chat.name);
            view.setContentDescription(android.R.id.background, describe(context, chat));
            open = access ? new Intent(context, OpenActivity.class).putExtra(EXTRA_CHAT, chat.key)
                    : new Intent(context, MainActivity.class);
        }
        open.setData(Uri.parse("pastille://widget/" + id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        view.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(id, view);
    }
}
