package de.friseur.friseur.service;

import java.time.LocalDateTime;
import java.time.ZoneId;

/** Slot timestamps are local salon times, independent of the server's timezone. */
public final class SalonTime {
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private SalonTime() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }
}
