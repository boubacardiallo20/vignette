package fr.vignette.photos;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.DisplayMetrics;
import android.util.Log;
import android.widget.RemoteViews;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Cinq photos en fondu, renouvelées toutes les 30 minutes environ ou d'un appui. */
public class PhotoWidget extends AppWidgetProvider {
    static final String ACTION_SHUFFLE = "fr.vignette.photos.SHUFFLE";
    private static final String TAG = "Vignette";
    private static final int PHOTOS = 5;
    private static final int MAX_TRIES = 15;
    private static final double MAX_PIXELS = 720 * 540;
    // Une mise à jour à la fois : une ancienne ne doit pas remettre des photos retirées entre-temps.
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    /** Demande de nouvelles photos à tous les widgets posés. */
    static void refreshAll(Context context) {
        context.sendBroadcast(shuffleIntent(context));
    }

    private static Intent shuffleIntent(Context context) {
        return new Intent(context, PhotoWidget.class).setAction(ACTION_SHUFFLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_SHUFFLE.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            onUpdate(context, manager, manager.getAppWidgetIds(new ComponentName(context, PhotoWidget.class)));
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        if (ids.length == 0) return;
        BroadcastReceiver.PendingResult result = goAsync();
        WORKER.execute(() -> {
            try {
                manager.updateAppWidget(ids, build(context));
            } catch (RuntimeException e) {
                Log.e(TAG, "Mise à jour impossible", e);
            } finally {
                if (result != null) result.finish();
            }
        });
    }

    private static RemoteViews build(Context context) {
        if (PhotoStore.folders(context).isEmpty()) return message(context, R.string.widget_choose);

        // Android limite la mémoire des images d'un widget à 1,5 fois l'écran : on reste à 1,2 pour toutes.
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        double pixels = Math.min(MAX_PIXELS, 1.2 * screen.widthPixels * screen.heightPixels / PHOTOS);

        RemoteViews widget = new RemoteViews(context.getPackageName(), R.layout.widget);
        widget.removeAllViews(R.id.flipper);
        List<PhotoStore.Photo> photos = PhotoStore.shuffled(context);
        int shown = 0;
        for (int i = 0; i < photos.size() && i < MAX_TRIES && shown < PHOTOS; i++) {
            PhotoStore.Photo photo = photos.get(i);
            try {
                Bitmap bitmap = PhotoStore.load(context, photo.uri, pixels);
                widget.addView(R.id.flipper, page(context, photo, bitmap));
                shown++;
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Photo ignorée", e);
            }
        }
        if (shown == 0) return message(context, R.string.widget_no_photo);

        widget.setOnClickPendingIntent(R.id.shuffle, PendingIntent.getBroadcast(context, 0, shuffleIntent(context),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return widget;
    }

    private static RemoteViews page(Context context, PhotoStore.Photo photo, Bitmap bitmap) {
        String caption = PhotoStore.caption(context, photo);
        RemoteViews page = new RemoteViews(context.getPackageName(), R.layout.widget_photo);
        page.setImageViewBitmap(R.id.photo, bitmap);
        page.setContentDescription(R.id.photo, context.getString(R.string.photo));
        page.setTextViewText(R.id.caption, caption);
        Intent open = new Intent(context, ViewerActivity.class).setData(photo.uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        page.setOnClickPendingIntent(R.id.photo_root, PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return page;
    }

    private static RemoteViews message(Context context, int text) {
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.widget_empty);
        view.setTextViewText(R.id.message, context.getString(text));
        view.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return view;
    }
}
