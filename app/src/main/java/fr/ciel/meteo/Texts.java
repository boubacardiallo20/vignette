package fr.ciel.meteo;

import android.content.Context;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;

/** Les mots et les images des prévisions. */
final class Texts {
    private Texts() {
    }

    static int icon(Forecast.Sky sky, boolean light) {
        switch (sky) {
            case CLEAR:
                return light ? R.drawable.sky_sun : R.drawable.sky_moon;
            case PARTLY:
                return light ? R.drawable.sky_partly_day : R.drawable.sky_partly_night;
            case FOG:
                return R.drawable.sky_fog;
            case RAIN:
                return R.drawable.sky_rain;
            case SNOW:
                return R.drawable.sky_snow;
            case STORM:
                return R.drawable.sky_storm;
            default:
                return R.drawable.sky_cloud;
        }
    }

    static String sky(Context context, Forecast.Sky sky) {
        switch (sky) {
            case CLEAR:
                return context.getString(R.string.clear);
            case PARTLY:
                return context.getString(R.string.partly);
            case FOG:
                return context.getString(R.string.fog);
            case RAIN:
                return context.getString(R.string.rain);
            case SNOW:
                return context.getString(R.string.snow);
            case STORM:
                return context.getString(R.string.storm);
            default:
                return context.getString(R.string.cloudy);
        }
    }

    static String degrees(Context context, double value) {
        return Double.isNaN(value) ? "" : context.getString(R.string.degrees, Math.round(value));
    }

    static String maxMin(Context context, Forecast forecast, int day) {
        if (Double.isNaN(forecast.dayMax[day]) || Double.isNaN(forecast.dayMin[day])) return "";
        return context.getString(R.string.max_min, Math.round(forecast.dayMax[day]), Math.round(forecast.dayMin[day]));
    }

    /** Le risque de pluie, à partir de 20 %. */
    static String chance(Context context, double percent) {
        return percent >= 20 ? context.getString(R.string.percent, Math.round(percent)) : "";
    }

    static String hour(Context context, LocalDateTime time) {
        return time.getHour() == 0 ? context.getString(R.string.midnight) : context.getString(R.string.hour, time.getHour());
    }

    static String day(LocalDate date, TextStyle style) {
        String name = date.getDayOfWeek().getDisplayName(style, Locale.getDefault());
        return style == TextStyle.FULL ? name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1) : name;
    }

    /** Ce qu'il faut savoir : quand il pleuvra, ou quand cela s'arrêtera. */
    static String rain(Context context, Forecast forecast, Instant now) {
        Forecast.Rain rain = forecast.rain(now);
        if (rain.when == Forecast.When.NONE) return context.getString(R.string.none);
        String kind = sky(context, rain.kind);
        if (!rain.likely) kind = context.getString(R.string.possible, kind);
        switch (rain.when) {
            case SOON:
                return context.getString(R.string.soon, kind);
            case LONG:
                return context.getString(R.string.long_lasting, kind);
            case UNTIL:
                return context.getString(R.string.until, kind, hour(context, rain.time));
            default:
                LocalDateTime local = forecast.local(now);
                String hour = hour(context, rain.time);
                if (rain.time.toLocalDate().equals(local.toLocalDate())) return context.getString(R.string.at, kind, hour);
                return context.getString(rain.time.getHour() < 6 ? R.string.tonight : R.string.tomorrow, kind, hour);
        }
    }

    /** La pluie à venir. Si les prévisions ont plus de 6 heures, leur âge d'abord. */
    static String phrase(Context context, Forecast forecast, Instant now) {
        if (now.toEpochMilli() - forecast.fetchedAt > 6 * 3600_000L) {
            LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(forecast.fetchedAt), ZoneId.systemDefault());
            boolean today = at.toLocalDate().equals(LocalDate.now());
            return context.getString(R.string.old_data, at.format(today ? DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                    : DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)));
        }
        return rain(context, forecast, now);
    }

    /** 0 le jour, 1 la nuit, 2 sous la pluie, les nuages ou le brouillard. */
    static int mood(Forecast forecast, Instant now) {
        if (!forecast.lightNow(now)) return 1;
        Forecast.Sky sky = forecast.skyNow(now);
        return sky == Forecast.Sky.CLEAR || sky == Forecast.Sky.PARTLY ? 0 : 2;
    }
}
