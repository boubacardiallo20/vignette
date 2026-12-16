package fr.carnet.vocal;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.Map;

/** Les livres, le widget et la sauvegarde. */
public class MainActivity extends Activity {
    private static final int REQUEST_EXPORT = 1;
    private static final int REQUEST_RESTORE = 2;

    private Store store;

    private interface Work {
        int run() throws IOException, JSONException;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        store = Ui.store(this);
        findViewById(R.id.add_book).setOnClickListener(v -> Ui.ask(this, R.string.book_name, "", false, title -> {
            if (title.isEmpty()) return;
            store.addBook(title);
            changed();
        }));
        findViewById(R.id.all_notes).setOnClickListener(v -> startActivity(new Intent(this, NotesActivity.class)));
        findViewById(R.id.pin).setOnClickListener(v -> pinWidget());
        findViewById(R.id.export).setOnClickListener(v -> pick(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, "Carnet vocal " + LocalDate.now() + ".zip"), REQUEST_EXPORT));
        // Certaines applications de fichiers ne reconnaissent pas le type ZIP : on accepte tout, puis on vérifie.
        findViewById(R.id.restore).setOnClickListener(v -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_RESTORE));
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    private void changed() {
        show();
        BooksWidget.refreshAll(this);
    }

    private void show() {
        ViewGroup list = findViewById(R.id.books);
        list.removeAllViews();
        Map<String, Integer> counts = store.counts();
        for (Store.Book book : store.books()) {
            View row = getLayoutInflater().inflate(R.layout.book_row, list, false);
            TextView title = row.findViewById(R.id.book_title);
            title.setText(book.title);
            TextView count = row.findViewById(R.id.book_count);
            int notes = counts.getOrDefault(book.id, 0);
            count.setText(notes == 0 ? getString(R.string.no_note) : Ui.count(this, R.plurals.notes, notes));
            row.setOnClickListener(v -> startActivity(new Intent(this, NotesActivity.class).putExtra(NotesActivity.EXTRA_BOOK, book.id)));
            View record = row.findViewById(R.id.book_record);
            record.setContentDescription(getString(R.string.record_for, book.title));
            record.setOnClickListener(v -> startActivity(new Intent(this, RecordActivity.class).putExtra(RecordActivity.EXTRA_BOOK, book.id)));
            View more = row.findViewById(R.id.book_more);
            more.setContentDescription(getString(R.string.more_for, book.title));
            more.setOnClickListener(v -> showMenu(book));
            list.addView(row);
        }
    }

    private void showMenu(Store.Book book) {
        boolean fixed = book.id.equals(Store.DEFAULT_BOOK);
        String[] items = fixed ? new String[]{getString(R.string.rename)} : new String[]{getString(R.string.rename), getString(R.string.remove_book)};
        new AlertDialog.Builder(this).setTitle(book.title).setItems(items, (dialog, which) -> {
            if (which == 0) {
                Ui.ask(this, R.string.book_name, book.title, false, title -> {
                    if (title.isEmpty()) return;
                    store.renameBook(book.id, title);
                    changed();
                });
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.remove_book_title, book.title))
                    .setMessage(getString(R.string.remove_book_message, store.book(Store.DEFAULT_BOOK).title))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.remove_book, (d, w) -> {
                        store.removeBook(book.id);
                        changed();
                    })
                    .show();
        }).show();
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported() || !manager.requestPinAppWidget(BooksWidget.component(this), null, null)) {
            toast(getString(R.string.add_by_hand));
        }
    }

    private void pick(Intent intent, int request) {
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            toast(getString(R.string.not_available));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == REQUEST_EXPORT) {
            inBackground(R.string.export_busy, R.plurals.exported, R.string.export_failed, () -> {
                OutputStream out = getContentResolver().openOutputStream(uri, "wt");
                if (out == null) throw new IOException("fichier indisponible");
                return store.export(out);
            });
        } else if (request == REQUEST_RESTORE) {
            inBackground(R.string.restore_busy, R.plurals.restored, R.string.restore_failed, () -> {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("fichier indisponible");
                return store.restore(in);
            });
        }
    }

    private void inBackground(int busy, int done, int failed, Work work) {
        View export = findViewById(R.id.export);
        View restore = findViewById(R.id.restore);
        export.setEnabled(false);
        restore.setEnabled(false);
        toast(getString(busy));
        new Thread(() -> {
            String message;
            try {
                message = Ui.count(this, done, work.run());
            } catch (IOException | JSONException | RuntimeException e) {
                message = getString(failed);
            }
            String text = message;
            runOnUiThread(() -> {
                export.setEnabled(true);
                restore.setEnabled(true);
                toast(text);
                changed();
            });
        }).start();
    }

    private void toast(String text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_LONG).show();
    }
}
