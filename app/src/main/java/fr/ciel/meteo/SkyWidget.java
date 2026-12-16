package fr.ciel.meteo;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.SizeF;
import android.widget.RemoteViews;

import java.time.Instant;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Le temps, la prochaine pluie et, s'il y a la place, les 4 jours qui suivent. */
public class SkyWidget extends AppWidgetProvider {
    private static final String ACTION_NEXT = "fr.ciel.meteo.NEXT";
    private static final int[] GROUNDS = {R.drawable.widget_day, R.drawable.widget_night, R.drawable.widget_grey};
    private static final int DAYS = 4;

    static ComponentName component(Context context) {
        return new ComponentName(context, SkyWidget.class);
    }

    static boolean exists(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(component(context)).length > 0;
    }

    static void renderAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : manager.getAppWidgetIds(component(context))) render(context, manager, id);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_NEXT.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        Store store = new Store(context);
        Place now = store.widgetPlace(id);
        List<Place> places = store.places();
        if (now == null) return;
        for (int i = 0; i < places.size(); i++) {
            if (places.get(i).id.equals(now.id)) store.setWidgetPlace(id, places.get((i + 1) % places.size()).id);
        }
        render(context, AppWidgetManager.getInstance(context), id);
        UpdateJob.enqueueIfStale(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) render(context, manager, id);
        UpdateJob.enqueueIfStale(context);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        for (int id : ids) new Store(context).removeWidget(id);
    }

    private static void render(Context context, AppWidgetManager manager, int id) {
        Store store = new Store(context);
        Place place = store.widgetPlace(id);
        Forecast forecast = place == null ? null : store.forecast(place.id);
        boolean several = store.places().size() > 1;
        Map<SizeF, RemoteViews> sizes = new HashMap<>();
        sizes.put(new SizeF(50, 40), build(context, R.layout.widget_small, id, place, forecast, several));
        sizes.put(new SizeF(220, 40), build(context, R.layout.widget_strip, id, place, forecast, several));
        sizes.put(new SizeF(220, 140), build(context, R.layout.widget_wide, id, place, forecast, several));
        manager.updateAppWidget(id, new RemoteViews(sizes));
    }

    private static RemoteViews build(Context context, int layout, int id, Place place, Forecast forecast, boolean several) {
        Instant now = Instant.now();
        RemoteViews view = new RemoteViews(context.getPackageName(), layout);
        boolean wide = layout == R.layout.widget_wide;
        if (wide) view.removeAllViews(R.id.days);
        view.setTextViewText(R.id.place, place == null ? context.getString(R.string.app_name) : place.name);
        if (forecast == null || forecast.over(now)) {
            view.setTextViewText(R.id.temp, "");
            view.setTextViewText(R.id.phrase, context.getString(place == null ? R.string.tap_to_choose : R.string.loading));
        } else {
            view.setInt(android.R.id.background, "setBackgroundResource", GROUNDS[Texts.mood(forecast, now)]);
            view.setImageViewResource(R.id.icon, Texts.icon(forecast.skyNow(now), forecast.lightNow(now)));
            view.setTextViewText(R.id.temp, Texts.degrees(context, forecast.tempNow(now)));
            view.setTextViewText(R.id.phrase, Texts.phrase(context, forecast, now));
            int today = forecast.day(now);
            for (int i = today; wide && i < today + DAYS && i < forecast.days.length; i++) {
                view.addView(R.id.days, day(context, forecast, i));
            }
        }
        Intent open = new Intent(context, MainActivity.class).setData(Uri.parse("ciel://widget/" + id));
        if (place != null) open.putExtra(MainActivity.EXTRA_PLACE, place.id);
        view.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (several) {
            Intent next = new Intent(context, SkyWidget.class).setAction(ACTION_NEXT).setData(Uri.parse("ciel://next/" + id))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            view.setOnClickPendingIntent(R.id.place, PendingIntent.getBroadcast(context, 0, next,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            view.setContentDescription(R.id.place, context.getString(R.string.next_place, place.name));
        }
        return view;
    }

    private static RemoteViews day(Context context, Forecast forecast, int i) {
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.widget_day);
        Forecast.Sky sky = Forecast.sky(forecast.dayCode[i]);
        view.setTextViewText(R.id.day_name, Texts.day(forecast.days[i], TextStyle.SHORT));
        view.setImageViewResource(R.id.day_icon, Texts.icon(sky, true));
        view.setTextViewText(R.id.day_temps, Texts.maxMin(context, forecast, i));
        view.setContentDescription(R.id.day_root, context.getString(R.string.day_spoken, Texts.day(forecast.days[i], TextStyle.FULL),
                Texts.sky(context, sky), Math.round(forecast.dayMax[i]), Math.round(forecast.dayMin[i])));
        return view;
    }
}
