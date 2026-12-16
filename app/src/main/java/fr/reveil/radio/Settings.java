package fr.reveil.radio;

import android.content.Context;
import android.content.SharedPreferences;

/** Les réglages. Au départ : France Inter, 8 h, tous les jours, pendant 1 heure. */
final class Settings {
    static final int[] DURATIONS = {30, 60, 120};

    private final SharedPreferences prefs;

    Settings(Context context) {
        prefs = context.getSharedPreferences("reveil", Context.MODE_PRIVATE);
    }

    boolean enabled() {
        return prefs.getBoolean("enabled", true);
    }

    void setEnabled(boolean enabled) {
        prefs.edit().putBoolean("enabled", enabled).apply();
    }

    int hour() {
        return prefs.getInt("hour", 8);
    }

    int minute() {
        return prefs.getInt("minute", 0);
    }

    void setTime(int hour, int minute) {
        prefs.edit().putInt("hour", hour).putInt("minute", minute).apply();
    }

    int days() {
        return prefs.getInt("days", Schedule.EVERY_DAY);
    }

    void setDays(int days) {
        prefs.edit().putInt("days", days).apply();
    }

    Station station() {
        String name = prefs.getString("station", Station.INTER.name());
        for (Station station : Station.values()) if (station.name().equals(name)) return station;
        return Station.INTER;
    }

    void setStation(Station station) {
        prefs.edit().putString("station", station.name()).apply();
    }

    int minutes() {
        return prefs.getInt("minutes", 60);
    }

    void setMinutes(int minutes) {
        prefs.edit().putInt("minutes", minutes).apply();
    }

    /** L'heure d'une sonnerie unique (essai ou « dans 10 min »), ou 0. */
    long once() {
        return prefs.getLong("once", 0);
    }

    void setOnce(long time) {
        prefs.edit().putLong("once", time).apply();
    }
}
