package fr.reveil.radio;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;

/** Pose les sonneries auprès d'Android. */
final class Alarms {
    private static final int DAILY = 1;
    private static final int ONCE = 2;

    private Alarms() {
    }

    static boolean exactAllowed(Context context) {
        return context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static PendingIntent ring(Context context, int which) {
        return PendingIntent.getBroadcast(context, which, new Intent(context, AlarmReceiver.class).setAction(AlarmReceiver.ACTION_RING),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context context, int which, long time) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent show = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        if (exactAllowed(context)) manager.setAlarmClock(new AlarmManager.AlarmClockInfo(time, show), ring(context, which));
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, ring(context, which));
    }

    /** Repose tout d'après les réglages. Sans risque à répéter. */
    static void schedule(Context context) {
        Settings settings = new Settings(context);
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        ZonedDateTime daily = nextDaily(settings);
        if (daily == null) manager.cancel(ring(context, DAILY));
        else set(context, DAILY, daily.toInstant().toEpochMilli());
        if (settings.once() > System.currentTimeMillis()) set(context, ONCE, settings.once());
        else manager.cancel(ring(context, ONCE));
    }

    static void ringOnceIn(Context context, long millis) {
        new Settings(context).setOnce(System.currentTimeMillis() + millis);
        schedule(context);
    }

    private static ZonedDateTime nextDaily(Settings settings) {
        return settings.enabled() ? Schedule.next(ZonedDateTime.now(), settings.hour(), settings.minute(), settings.days()) : null;
    }

    /** « jeudi à 08:00 », ou null si rien n'est prévu. */
    static String nextText(Context context) {
        Settings settings = new Settings(context);
        ZonedDateTime next = nextDaily(settings);
        if (settings.once() > System.currentTimeMillis()) {
            ZonedDateTime once = Instant.ofEpochMilli(settings.once()).atZone(ZoneId.systemDefault());
            if (next == null || once.isBefore(next)) next = once;
        }
        if (next == null) return null;
        return context.getString(R.string.next_short, next.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()),
                next.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)));
    }
}
