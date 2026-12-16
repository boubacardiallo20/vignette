package fr.ciel.meteo;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Les villes, leurs dernières prévisions et la ville de chaque widget. */
final class Store {
    private static final Object LOCK = new Object();
    private final SharedPreferences prefs;

    Store(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("ciel", Context.MODE_PRIVATE);
    }

    List<Place> places() {
        List<Place> places = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("places", "[]"));
            for (int i = 0; i < array.length(); i++) places.add(Place.fromJson(array.getJSONObject(i)));
        } catch (JSONException e) {
            places.clear();
        }
        return places;
    }

    private void write(List<Place> places) {
        JSONArray array = new JSONArray();
        try {
            for (Place place : places) array.put(place.toJson());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.edit().putString("places", array.toString()).apply();
    }

    /** Ajoute la ville, ou la remplace si elle est déjà là, et la choisit. */
    void put(Place place) {
        synchronized (LOCK) {
            List<Place> places = places();
            int index = -1;
            for (int i = 0; i < places.size(); i++) if (places.get(i).id.equals(place.id)) index = i;
            if (index < 0) {
                places.add(place);
            } else {
                Place old = places.set(index, place);
                if (old.latitude != place.latitude || old.longitude != place.longitude) clearForecast(place.id);
            }
            write(places);
        }
    }

    void remove(String id) {
        synchronized (LOCK) {
            List<Place> places = places();
            places.removeIf(place -> place.id.equals(id));
            write(places);
            clearForecast(id);
        }
    }

    private void clearForecast(String id) {
        prefs.edit().remove("forecast_" + id).remove("time_" + id).apply();
    }

    /** N'enregistre rien si la ville a été retirée ou déplacée pendant le téléchargement. */
    void setForecast(Place place, String json, long time) {
        synchronized (LOCK) {
            for (Place known : places()) {
                if (known.id.equals(place.id) && known.latitude == place.latitude && known.longitude == place.longitude) {
                    prefs.edit().putString("forecast_" + place.id, json).putLong("time_" + place.id, time).apply();
                }
            }
        }
    }

    long fetchedAt(String id) {
        return prefs.getLong("time_" + id, 0);
    }

    Forecast forecast(String id) {
        String json = prefs.getString("forecast_" + id, null);
        if (json == null) return null;
        try {
            return new Forecast(json, fetchedAt(id));
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    String shown() {
        return prefs.getString("shown", "");
    }

    void setShown(String id) {
        prefs.edit().putString("shown", id).apply();
    }

    /** La ville du widget, ou la première s'il n'en a pas. */
    Place widgetPlace(int widget) {
        List<Place> places = places();
        String id = prefs.getString("widget_" + widget, "");
        for (Place place : places) if (place.id.equals(id)) return place;
        return places.isEmpty() ? null : places.get(0);
    }

    void setWidgetPlace(int widget, String id) {
        prefs.edit().putString("widget_" + widget, id).apply();
    }

    void removeWidget(int widget) {
        prefs.edit().remove("widget_" + widget).apply();
    }

    /** Vrai une seule fois : le widget n'est proposé de lui-même qu'au premier lancement. */
    boolean firstOffer() {
        boolean first = !prefs.getBoolean("offered", false);
        prefs.edit().putBoolean("offered", true).apply();
        return first;
    }
}
