package fr.reveil.radio;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/** Le calcul de la prochaine sonnerie. */
final class Schedule {
    static final int EVERY_DAY = 0b1111111;

    private Schedule() {
    }

    /** Le bit 0 est le lundi, le bit 6 le dimanche. */
    static boolean has(int days, DayOfWeek day) {
        return (days & 1 << (day.getValue() - 1)) != 0;
    }

    /** La première heure choisie strictement après now, ou null sans aucun jour. */
    static ZonedDateTime next(ZonedDateTime now, int hour, int minute, int days) {
        for (int i = 0; i <= 8; i++) {
            ZonedDateTime at = now.toLocalDate().plusDays(i).atTime(LocalTime.of(hour, minute)).atZone(now.getZone());
            if (has(days, at.getDayOfWeek()) && at.isAfter(now)) return at;
        }
        return null;
    }
}
