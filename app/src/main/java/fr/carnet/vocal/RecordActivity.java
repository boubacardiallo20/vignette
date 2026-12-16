package fr.carnet.vocal;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.WindowManager;
import android.widget.Chronometer;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** Enregistre dès l'ouverture. Quitter l'écran, d'une façon ou d'une autre, garde l'idée. */
public class RecordActivity extends Activity {
    static final String EXTRA_BOOK = "book";
    private static final int REQUEST_MIC = 1;
    private static final long MIN_DURATION = 700;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable levelTick = this::showLevel;
    private Store store;
    private Store.Book book;
    private MediaRecorder recorder;
    private String noteId;
    private long startedAt;
    private long startedTime;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_record);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = Ui.store(this);
        findViewById(R.id.stop).setOnClickListener(v -> {
            save();
            finish();
        });
        findViewById(R.id.cancel).setOnClickListener(v -> askToDiscard());
        begin(getIntent());
    }

    /** Un autre livre touché pendant un enregistrement : on garde le premier, puis on commence l'autre. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        save();
        begin(intent);
    }

    private void begin(Intent intent) {
        book = store.book(intent.getStringExtra(EXTRA_BOOK));
        TextView title = findViewById(R.id.record_book);
        title.setText(book.title);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start();
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_MIC || recorder != null) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            start();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.mic_title)
                .setMessage(R.string.mic_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.settings, (dialog, which) -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))))
                .setOnDismissListener(dialog -> finish())
                .show();
    }

    private void start() {
        noteId = UUID.randomUUID().toString();
        MediaRecorder next = new MediaRecorder(this);
        try {
            next.setAudioSource(MediaRecorder.AudioSource.MIC);
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            next.setAudioChannels(1);
            next.setAudioSamplingRate(44100);
            next.setAudioEncodingBitRate(96000);
            next.setOutputFile(store.audio(noteId));
            next.prepare();
            next.start();
        } catch (IOException | RuntimeException e) {
            next.release();
            store.audio(noteId).delete();
            Toast.makeText(this, R.string.mic_error, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        recorder = next;
        startedAt = SystemClock.elapsedRealtime();
        startedTime = System.currentTimeMillis();
        Chronometer timer = findViewById(R.id.timer);
        timer.setBase(startedAt);
        timer.start();
        getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        showLevel();
    }

    private void showLevel() {
        handler.removeCallbacks(levelTick);
        if (recorder == null) return;
        ProgressBar level = findViewById(R.id.level);
        level.setProgress((int) Math.min(100, Math.sqrt(recorder.getMaxAmplitude() / 32767.0) * 100));
        handler.postDelayed(levelTick, 100);
    }

    /** Arrête et garde la note. Sans effet si rien n'est en cours. */
    private void save() {
        if (recorder == null) return;
        long duration = SystemClock.elapsedRealtime() - startedAt;
        File file = store.audio(noteId);
        if (!stopRecorder() || duration < MIN_DURATION || file.length() == 0) {
            file.delete();
            Toast.makeText(this, R.string.too_short, Toast.LENGTH_SHORT).show();
            return;
        }
        store.addNote(new Store.Note(noteId, book.id, startedTime, duration, ""));
        BooksWidget.refreshAll(this);
        Toast.makeText(getApplicationContext(), getString(R.string.saved, book.title), Toast.LENGTH_SHORT).show();
    }

    private boolean stopRecorder() {
        MediaRecorder old = recorder;
        recorder = null;
        Chronometer timer = findViewById(R.id.timer);
        timer.stop();
        try {
            old.stop();
            return true;
        } catch (RuntimeException e) {
            return false; // arrêté avant le premier son
        } finally {
            old.release();
        }
    }

    private void askToDiscard() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.discard_title)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.erase, (dialog, which) -> {
                    if (recorder != null) {
                        stopRecorder();
                        store.audio(noteId).delete();
                    }
                    finish();
                })
                .show();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (recorder != null) {
            save();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(levelTick);
        super.onDestroy();
    }
}
