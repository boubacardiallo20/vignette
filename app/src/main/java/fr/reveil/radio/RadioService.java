package fr.reveil.radio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;

/** Joue la radio. Au réveil, si elle ne répond pas, joue la sonnerie du téléphone. */
public class RadioService extends Service {
    static final String ACTION_ALARM = "fr.reveil.radio.ALARM";
    static final String ACTION_TOGGLE = "fr.reveil.radio.TOGGLE";
    static final String ACTION_STOP = "fr.reveil.radio.STOP";
    static final String ACTION_SNOOZE = "fr.reveil.radio.SNOOZE";

    enum State {IDLE, CONNECTING, PLAYING, WAITING, FALLBACK, FAILED}

    private static final String TAG = "ReveilRadio";
    private static final String CHANNEL_ALARM = "alarm";
    private static final String CHANNEL_LISTEN = "listen";
    private static final int NOTIFICATION = 1;
    private static final long CONNECT_TIMEOUT = 12_000;
    private static final long STALL_TIMEOUT = 20_000;
    private static final int MAX_TRIES = 4;
    private static final long FADE = 30_000;
    private static final long SNOOZE = 10 * 60_000;
    private static final long FALLBACK_MAX = 10 * 60_000;

    static State state = State.IDLE;
    /** Prévenu à chaque changement, sur le fil principal. */
    static Runnable listener;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::retry;
    private final Runnable autoStop = this::stopAll;
    private final Runnable fade = this::fadeStep;
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!alarm) stopAll(); // écouteurs débranchés : ne pas passer sur le haut-parleur
        }
    };
    private AudioManager audio;
    private AudioFocusRequest focus;
    private PowerManager.WakeLock wakeLock;
    private MediaPlayer player;
    private ToneGenerator tone;
    private Station station;
    private boolean alarm;
    private int tries;
    private long fadeStart;
    private long playingSince;

    static Intent intent(Context context, String action) {
        return new Intent(context, RadioService.class).setAction(action);
    }

    private static PendingIntent pending(Context context, String action) {
        return PendingIntent.getForegroundService(context, 0, intent(context, action), PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent togglePending(Context context) {
        return pending(context, ACTION_TOGGLE);
    }

    static boolean active() {
        return state != State.IDLE && state != State.FAILED;
    }

    /** Ce qui se passe, ou null au repos. */
    static String stateText(Context context) {
        String title = new Settings(context).station().title;
        switch (state) {
            case CONNECTING:
                return context.getString(R.string.connecting, title);
            case PLAYING:
                return context.getString(R.string.playing, title);
            case WAITING:
                return context.getString(R.string.waiting, title);
            case FALLBACK:
                return context.getString(R.string.fallback);
            case FAILED:
                return context.getString(R.string.failed, title);
            default:
                return null;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        NotificationManager notifications = getSystemService(NotificationManager.class);
        NotificationChannel loud = new NotificationChannel(CHANNEL_ALARM, getString(R.string.channel_alarm), NotificationManager.IMPORTANCE_HIGH);
        loud.setSound(null, null); // le son, c'est la radio
        loud.enableVibration(false);
        loud.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notifications.createNotificationChannel(loud);
        NotificationChannel quiet = new NotificationChannel(CHANNEL_LISTEN, getString(R.string.channel_listen), NotificationManager.IMPORTANCE_LOW);
        quiet.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notifications.createNotificationChannel(quiet);
        registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_STOP : intent.getAction();
        if (ACTION_ALARM.equals(action)) alarm = true;
        else if (ACTION_TOGGLE.equals(action) && !active()) alarm = false;
        if (station == null) station = new Settings(this).station();
        // Android exige une notification tout de suite, même pour s'arrêter.
        startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);

        if (ACTION_ALARM.equals(action) || (ACTION_TOGGLE.equals(action) && !active())) {
            begin();
        } else {
            if (ACTION_SNOOZE.equals(action)) Alarms.ringOnceIn(this, SNOOZE);
            stopAll();
        }
        return START_NOT_STICKY;
    }

    private void begin() {
        releasePlayer();
        handler.removeCallbacksAndMessages(null);
        station = new Settings(this).station();
        tries = 0;
        fadeStart = 0;
        playingSince = 0;
        long length = new Settings(this).minutes() * 60_000L;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "reveil:radio");
        wakeLock.acquire(length + 5 * 60_000);
        handler.postDelayed(autoStop, length);

        if (focus != null) audio.abandonAudioFocusRequest(focus);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes())
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(this::focusChanged, handler)
                .build();
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) setState(State.WAITING);
        else connect();
    }

    private void focusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (state == State.WAITING) {
                tries = 0;
                connect();
            }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            stopAll();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            releasePlayer();
            handler.removeCallbacks(timeout);
            setState(State.WAITING);
        }
    }

    /** Au réveil, le volume du réveil : il s'entend même en silencieux. */
    private AudioAttributes attributes() {
        return new AudioAttributes.Builder()
                .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
    }

    private void connect() {
        releasePlayer();
        setState(State.CONNECTING);
        String url = station.urls[tries % station.urls.length];
        MediaPlayer next = new MediaPlayer();
        player = next;
        next.setAudioAttributes(attributes());
        next.setOnPreparedListener(ready -> {
            if (ready != player) return;
            handler.removeCallbacks(timeout);
            if (alarm) {
                if (fadeStart == 0) fadeStart = SystemClock.elapsedRealtime();
                fadeStep();
            }
            ready.start();
            playingSince = SystemClock.elapsedRealtime();
            setState(State.PLAYING);
        });
        next.setOnErrorListener((failed, what, extra) -> {
            Log.w(TAG, "Erreur " + what + "/" + extra + " sur " + url);
            if (failed == player) retrySoon();
            return true;
        });
        // Un direct n'a pas de fin : s'arrêter, c'est une coupure.
        next.setOnCompletionListener(ended -> {
            if (ended == player) retrySoon();
        });
        next.setOnInfoListener((source, what, extra) -> {
            if (source != player) return false;
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                handler.removeCallbacks(timeout);
                handler.postDelayed(timeout, STALL_TIMEOUT);
            } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_AUDIO_RENDERING_START) {
                handler.removeCallbacks(timeout);
            }
            return false;
        });
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, CONNECT_TIMEOUT);
        try {
            next.setDataSource(url);
            next.prepareAsync();
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Flux refusé " + url, e);
            retrySoon();
        }
    }

    private void retrySoon() {
        releasePlayer();
        setState(State.CONNECTING);
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 2000);
    }

    private void retry() {
        // Une coupure après une vraie écoute redonne tous les essais. Un flux qui retombe aussitôt, non.
        if (playingSince > 0 && SystemClock.elapsedRealtime() - playingSince > 60_000) tries = 0;
        playingSince = 0;
        tries++;
        if (tries < MAX_TRIES) {
            connect();
        } else if (alarm) {
            ringFallback();
        } else {
            release();
            setState(State.FAILED);
            stopSelf();
        }
    }

    private void ringFallback() {
        releasePlayer();
        setState(State.FALLBACK);
        handler.removeCallbacks(autoStop);
        handler.postDelayed(autoStop, FALLBACK_MAX);
        Uri sound = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
        if (sound == null) sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        MediaPlayer next = new MediaPlayer();
        player = next;
        try {
            next.setAudioAttributes(attributes());
            next.setDataSource(this, sound);
            next.setLooping(true);
            next.prepare();
            next.start();
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Sonnerie illisible", e);
            releasePlayer();
            tone = new ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME);
            tone.startTone(ToneGenerator.TONE_SUP_RINGTONE);
        }
    }

    private void fadeStep() {
        handler.removeCallbacks(fade);
        if (player == null || state == State.FALLBACK) return;
        float done = Math.min(1f, (SystemClock.elapsedRealtime() - fadeStart) / (float) FADE);
        float volume = 0.08f + 0.92f * done * done;
        player.setVolume(volume, volume);
        if (done < 1f) handler.postDelayed(fade, 250);
    }

    private void setState(State next) {
        state = next;
        if (active()) getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
        RadioWidget.refreshAll(this);
        if (listener != null) listener.run();
    }

    private Notification notification() {
        String text = stateText(this);
        Notification.Builder builder = new Notification.Builder(this, alarm ? CHANNEL_ALARM : CHANNEL_LISTEN)
                .setSmallIcon(R.drawable.ic_radio)
                .setContentTitle(text == null || state == State.FAILED ? station.title : text)
                .setCategory(alarm ? Notification.CATEGORY_ALARM : Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(action(R.drawable.ic_stop, R.string.stop, ACTION_STOP));
        if (alarm) builder.addAction(action(R.drawable.ic_radio, R.string.snooze, ACTION_SNOOZE));
        return builder.build();
    }

    private Notification.Action action(int icon, int title, String action) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), getString(title), pending(this, action)).build();
    }

    private void releasePlayer() {
        handler.removeCallbacks(fade);
        MediaPlayer old = player;
        player = null;
        if (old != null) old.release();
        if (tone != null) tone.release();
        tone = null;
    }

    private void release() {
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        if (focus != null) audio.abandonAudioFocusRequest(focus);
        focus = null;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    private void stopAll() {
        release();
        setState(State.IDLE);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(unplugged);
        release();
        if (active()) setState(State.IDLE);
        super.onDestroy();
    }
}
