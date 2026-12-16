package fr.carnet.vocal;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.Map;

/** La liste des livres : un appui sur un livre lance l'enregistrement. */
public class BooksWidget extends AppWidgetProvider {
    static ComponentName component(Context context) {
        return new ComponentName(context, BooksWidget.class);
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
        Store store = Ui.store(context);
        Map<String, Integer> counts = store.counts();
        RemoteViews.RemoteCollectionItems.Builder items = new RemoteViews.RemoteCollectionItems.Builder()
                .setHasStableIds(true).setViewTypeCount(1);
        for (Store.Book book : store.books()) {
            int count = counts.getOrDefault(book.id, 0);
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_book);
            row.setTextViewText(R.id.widget_book_title, book.title);
            row.setTextViewText(R.id.widget_book_count, count == 0 ? "" : String.valueOf(count));
            row.setContentDescription(R.id.widget_row, context.getString(R.string.record_for, book.title));
            row.setOnClickFillInIntent(R.id.widget_row, new Intent().putExtra(RecordActivity.EXTRA_BOOK, book.id));
            items.addItem(book.id.hashCode(), row);
        }
        RemoteViews widget = new RemoteViews(context.getPackageName(), R.layout.widget);
        widget.setRemoteAdapter(R.id.widget_books, items.build());
        // Modifiable : chaque ligne y ajoute son livre.
        widget.setPendingIntentTemplate(R.id.widget_books, PendingIntent.getActivity(context, 0,
                new Intent(context, RecordActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
        widget.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return widget;
    }
}
