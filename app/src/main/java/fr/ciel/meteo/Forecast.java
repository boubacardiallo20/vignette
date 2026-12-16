package fr.ciel.meteo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Les prévisions d'une ville, dans l'heure de cette ville. */
final class Forecast {
    enum Sky {CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM}

    enum When {NONE, SOON, AT, UNTIL, LONG}

    /** La prochaine pluie, neige ou orage, ou la fin de celle en cours. */
    static final class Rain {
        final When when;
        final Sky kind;
        final LocalDateTime time;
        final boolean likely;

        Rain(When when, Sky kind, LocalDateTime time, boolean likely) {
            this.when = when;
            this.kind = kind;
            this.time = time;
            this.likely = likely;
        }
    }

    private static final int SURE = 70;

    final long fetchedAt;
    final ZoneOffset zone;
    final LocalDateTime[] hours;
    final double[] hourTemp;
    final double[] hourChance;
    private final double[] hourMm;
    final int[] hourCode;
    final boolean[] hourDay;
    final LocalDate[] days;
    final int[] dayCode;
    final double[] dayMax;
    final double[] dayMin;
    final double[] dayChance;
    private final double temp;
    private final double feels;
    private final double wind;
    private final int code;
    private final boolean light;

    Forecast(String text, long fetchedAt) throws JSONException {
        this.fetchedAt = fetchedAt;
        JSONObject json = new JSONObject(text);
        zone = ZoneOffset.ofTotalSeconds((int) json.getLong("utc_offset_seconds"));

        JSONObject current = json.getJSONObject("current");
        temp = current.getDouble("temperature_2m");
        feels = current.getDouble("apparent_temperature");
        wind = current.getDouble("wind_speed_10m");
        code = (int) current.getDouble("weather_code");
        light = current.getDouble("is_day") == 1;

        JSONObject hourly = json.getJSONObject("hourly");
        JSONArray times = hourly.getJSONArray("time");
        hours = new LocalDateTime[times.length()];
        hourDay = new boolean[hours.length];
        double[] lights = numbers(hourly, "is_day", hours.length, 1);
        for (int i = 0; i < hours.length; i++) {
            hours[i] = LocalDateTime.parse(times.getString(i));
            hourDay[i] = lights[i] == 1;
        }
        hourTemp = numbers(hourly, "temperature_2m", hours.length, Double.NaN);
        hourChance = numbers(hourly, "precipitation_probability", hours.length, Double.NaN);
        hourMm = numbers(hourly, "precipitation", hours.length, 0);
        hourCode = codes(numbers(hourly, "weather_code", hours.length, 3));

        JSONObject daily = json.getJSONObject("daily");
        JSONArray dates = daily.getJSONArray("time");
        days = new LocalDate[dates.length()];
        for (int i = 0; i < days.length; i++) days[i] = LocalDate.parse(dates.getString(i));
        dayCode = codes(numbers(daily, "weather_code", days.length, 3));
        dayMax = numbers(daily, "temperature_2m_max", days.length, Double.NaN);
        dayMin = numbers(daily, "temperature_2m_min", days.length, Double.NaN);
        dayChance = numbers(daily, "precipitation_probability_max", days.length, Double.NaN);
        if (hours.length == 0 || days.length == 0) throw new JSONException("prévisions vides");
    }

    private static double[] numbers(JSONObject from, String name, int length, double missing) throws JSONException {
        JSONArray array = from.getJSONArray(name);
        double[] numbers = new double[length];
        for (int i = 0; i < length; i++) numbers[i] = array.optDouble(i, missing);
        return numbers;
    }

    private static int[] codes(double[] numbers) {
        int[] codes = new int[numbers.length];
        for (int i = 0; i < codes.length; i++) codes[i] = (int) numbers[i];
        return codes;
    }

    /** Les codes météo de l'OMM. */
    static Sky sky(int code) {
        if (code <= 1) return Sky.CLEAR;
        if (code == 2) return Sky.PARTLY;
        if (code == 3) return Sky.CLOUDY;
        if (code == 45 || code == 48) return Sky.FOG;
        if (code >= 95) return Sky.STORM;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return Sky.SNOW;
        return code >= 51 ? Sky.RAIN : Sky.CLOUDY;
    }

    static boolean wet(Sky sky) {
        return sky == Sky.RAIN || sky == Sky.SNOW || sky == Sky.STORM;
    }

    LocalDateTime local(Instant instant) {
        return LocalDateTime.ofInstant(instant, zone);
    }

    /** L'heure en cours. */
    int hour(Instant now) {
        LocalDateTime time = local(now);
        int index = 0;
        while (index + 1 < hours.length && !hours[index + 1].isAfter(time)) index++;
        return index;
    }

    /** Le jour en cours. */
    int day(Instant now) {
        LocalDate date = local(now).toLocalDate();
        int index = 0;
        while (index + 1 < days.length && !days[index + 1].isAfter(date)) index++;
        return index;
    }

    /** Le relevé actuel vaut un peu plus d'une heure. Ensuite, la prévision de l'heure prend le relais. */
    boolean fresh(Instant now) {
        return Duration.between(Instant.ofEpochMilli(fetchedAt), now).toMinutes() < 75;
    }

    /** Plus aucune prévision pour maintenant. */
    boolean over(Instant now) {
        return local(now).isAfter(hours[hours.length - 1]);
    }

    double tempNow(Instant now) {
        return fresh(now) ? temp : hourTemp[hour(now)];
    }

    Sky skyNow(Instant now) {
        return sky(fresh(now) ? code : hourCode[hour(now)]);
    }

    boolean lightNow(Instant now) {
        return fresh(now) ? light : hourDay[hour(now)];
    }

    double feels() {
        return feels;
    }

    double wind() {
        return wind;
    }

    /** Vrai s'il doit pleuvoir pendant l'heure qui précède hours[i] : c'est ainsi que le service compte. */
    private boolean wetBefore(int i) {
        if (i >= hours.length) return false;
        return hourMm[i] >= 0.1 && !(hourChance[i] < 40);
    }

    private Sky kind(int i) {
        Sky sky = sky(hourCode[Math.min(i, hours.length - 1)]);
        return wet(sky) ? sky : Sky.RAIN;
    }

    Rain rain(Instant now) {
        int h = hour(now);
        Sky current = skyNow(now);
        boolean raining = fresh(now) ? wet(current) : wetBefore(h + 1);
        if (raining) {
            Sky kind = wet(current) ? current : kind(h + 1);
            for (int i = h + 2; i <= h + 12 && i < hours.length; i++) {
                if (!wetBefore(i)) return new Rain(When.UNTIL, kind, hours[i - 1], true);
            }
            return new Rain(When.LONG, kind, null, true);
        }
        for (int i = h + 1; i <= h + 24 && i < hours.length; i++) {
            if (!wetBefore(i)) continue;
            boolean likely = !(hourChance[i] < SURE);
            return i == h + 1 ? new Rain(When.SOON, kind(i), null, likely) : new Rain(When.AT, kind(i), hours[i - 1], likely);
        }
        return new Rain(When.NONE, Sky.RAIN, null, true);
    }
}
