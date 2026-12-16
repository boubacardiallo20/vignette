package fr.ciel.meteo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Les deux adresses d'Open-Meteo. Jamais sur le fil principal. */
final class Net {
    private static final int TIMEOUT = 12_000;

    private Net() {
    }

    /** Une ville trouvée, et de quoi la distinguer d'une autre du même nom. */
    static final class Found {
        final Place place;
        final String label;

        Found(Place place, String label) {
            this.place = place;
            this.label = label;
        }
    }

    static String forecast(Place place) throws IOException {
        return get(String.format(Locale.ROOT, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f", place.latitude, place.longitude)
                + "&current=temperature_2m,apparent_temperature,is_day,weather_code,wind_speed_10m"
                + "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,is_day"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&timezone=auto"
                + "&forecast_days=7");
    }

    static List<Found> search(String name) throws IOException, JSONException {
        String json = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=fr&name=" + URLEncoder.encode(name, StandardCharsets.UTF_8.name()));
        List<Found> found = new ArrayList<>();
        JSONArray results = new JSONObject(json).optJSONArray("results");
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject result = results.getJSONObject(i);
            String title = result.getString("name");
            String region = result.optString("admin1");
            String country = result.optString("country");
            Place place = new Place("p" + result.optLong("id", i) , title, result.getDouble("latitude"), result.getDouble("longitude"));
            found.add(new Found(place, title + (region.isEmpty() ? "" : ", " + region) + (country.isEmpty() ? "" : ", " + country)));
        }
        return found;
    }

    private static String get(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("réponse " + status);
            try (InputStream in = connection.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
