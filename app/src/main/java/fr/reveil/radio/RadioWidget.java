package fr.reveil.radio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** La station, la prochaine écoute et un bouton lecture/arrêt. */
public class RadioWidget extends AppWidgetProvider {
    static ComponentName component(Context context) {
        return new ComponentName(context, RadioWidget.class);
    }

    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(component(context));
        if (ids.length > 0) manager.updateAppWidget(ids, build(context));
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        manager.updateAppWidget(ids, build(context));
    }

    private static RemoteViews build(Context context) {
        boolean active = RadioService.active();
        String now = RadioService.stateText(context);
        String next = Alarms.nextText(context);
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.widget);
        view.setTextViewText(R.id.widget_station, new Settings(context).station().title);
        view.setTextViewText(R.id.widget_status, now != null ? now : next != null ? next : context.getString(R.string.off));
        view.setImageViewResource(R.id.widget_button, active ? R.drawable.ic_stop : R.drawable.ic_play);
        view.setContentDescription(R.id.widget_button, context.getString(active ? R.string.stop : R.string.listen));
        view.setOnClickPendingIntent(R.id.widget_button, RadioService.togglePending(context));
        view.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return view;
    }
}
