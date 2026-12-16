package fr.carnet.vocal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Les notes d'un livre, ou toutes, rangées par jour. */
public class NotesActivity extends Activity {
    static final String EXTRA_BOOK = "book";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progressTick = this::showProgress;
    /** Un LocalDate pour un titre de jour, une Note pour une note. */
    private final List<Object> rows = new ArrayList<>();
    private final Map<String, String> titles = new HashMap<>();
    private final RowAdapter adapter = new RowAdapter();
    private Store store;
    private String bookId;
    private MediaPlayer player;
    private String playing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_notes);
        store = Ui.store(this);
        bookId = getIntent().getStringExtra(EXTRA_BOOK);
        setTitle(bookId == null ? getString(R.string.all_notes) : store.book(bookId).title);
        ListView list = findViewById(R.id.notes);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.empty));
        View record = findViewById(R.id.record);
        if (bookId == null) record.setVisibility(View.GONE);
        record.setOnClickListener(v -> startActivity(new Intent(this, RecordActivity.class).putExtra(RecordActivity.EXTRA_BOOK, bookId)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopPlayer();
    }

    private static ZonedDateTime date(Store.Note note) {
        return Instant.ofEpochMilli(note.time).atZone(ZoneId.systemDefault());
    }

    private void reload() {
        rows.clear();
        titles.clear();
        for (Store.Book book : store.books()) titles.put(book.id, book.title);
        LocalDate day = null;
        for (Store.Note note : store.notes(bookId)) {
            LocalDate noteDay = date(note).toLocalDate();
            if (!noteDay.equals(day)) rows.add(noteDay);
            day = noteDay;
            rows.add(note);
        }
        adapter.notifyDataSetChanged();
    }

    private void changed() {
        reload();
        BooksWidget.refreshAll(this);
    }

    private String dayTitle(LocalDate day) {
        LocalDate today = LocalDate.now();
        if (day.equals(today)) return getString(R.string.today);
        if (day.equals(today.minusDays(1))) return getString(R.string.yesterday);
        String text = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL));
        return text.substring(0, 1).toUpperCase() + text.substring(1);
    }

    private void toggle(Store.Note note) {
        if (player != null && note.id.equals(playing)) {
            if (player.isPlaying()) player.pause();
            else player.start();
            showProgress();
            return;
        }
        stopPlayer();
        MediaPlayer next = new MediaPlayer();
        try {
            next.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            next.setDataSource(store.audio(note.id).getPath());
            next.prepare();
        } catch (IOException | RuntimeException e) {
            next.release();
            Toast.makeText(this, R.string.unreadable, Toast.LENGTH_LONG).show();
            return;
        }
        next.setOnCompletionListener(ended -> stopPlayer());
        player = next;
        playing = note.id;
        next.start();
        showProgress();
    }

    private void stopPlayer() {
        if (player != null) player.release();
        player = null;
        playing = null;
        showProgress();
    }

    private void showProgress() {
        handler.removeCallbacks(progressTick);
        adapter.notifyDataSetChanged();
        if (player != null && player.isPlaying()) handler.postDelayed(progressTick, 500);
    }

    private void showMenu(Store.Note note) {
        String[] items = {getString(R.string.write_text), getString(R.string.move), getString(R.string.delete)};
        new AlertDialog.Builder(this).setItems(items, (dialog, which) -> {
            if (which == 0) {
                Ui.ask(this, R.string.write_text, note.text, true, text -> {
                    store.setText(note.id, text);
                    reload();
                });
            } else if (which == 1) {
                chooseBook(note);
            } else {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.delete_title)
                        .setMessage(R.string.delete_message)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.erase, (d, w) -> {
                            if (note.id.equals(playing)) stopPlayer();
                            store.delete(note.id);
                            changed();
                        })
                        .show();
            }
        }).show();
    }

    private void chooseBook(Store.Note note) {
        List<Store.Book> books = store.books();
        String[] titles = new String[books.size()];
        for (int i = 0; i < titles.length; i++) titles[i] = books.get(i).title;
        new AlertDialog.Builder(this).setTitle(R.string.move).setItems(titles, (dialog, which) -> {
            store.move(note.id, books.get(which).id);
            changed();
        }).show();
    }

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position) instanceof Store.Note ? 1 : 0;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        /** Les lignes ne réagissent pas elles-mêmes : leurs boutons, oui. */
        @Override
        public boolean isEnabled(int position) {
            return false;
        }

        @Override
        public View getView(int position, View old, ViewGroup parent) {
            Object row = rows.get(position);
            if (row instanceof LocalDate) {
                TextView title = (TextView) (old != null ? old : getLayoutInflater().inflate(R.layout.date_row, parent, false));
                title.setText(dayTitle((LocalDate) row));
                return title;
            }
            Store.Note note = (Store.Note) row;
            View view = old != null ? old : getLayoutInflater().inflate(R.layout.note_row, parent, false);
            boolean current = player != null && note.id.equals(playing);
            boolean sounding = current && player.isPlaying();
            TextView text = view.findViewById(R.id.note_text);
            text.setText(note.text.isEmpty() ? getString(R.string.voice_note) : note.text);
            TextView meta = view.findViewById(R.id.note_meta);
            String time = date(note).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT));
            String length = (current ? Ui.duration(player.getCurrentPosition()) + " / " : "") + Ui.duration(note.duration);
            meta.setText(time + " · " + length + (bookId == null ? " · " + titles.get(note.book) : ""));
            ImageButton play = view.findViewById(R.id.note_play);
            play.setImageResource(sounding ? R.drawable.ic_pause : R.drawable.ic_play);
            play.setContentDescription(getString(sounding ? R.string.pause : R.string.play));
            play.setOnClickListener(v -> toggle(note));
            view.findViewById(R.id.note_more).setOnClickListener(v -> showMenu(note));
            return view;
        }
    }
}
