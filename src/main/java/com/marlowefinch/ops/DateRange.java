package com.marlowefinch.ops;

import java.time.Clock;
import java.time.LocalDate;

/**
 * A closed date range for the query endpoints.
 *
 * Both bounds default to "the last 30 days ending today". This class does not validate;
 * callers go through {@link RequestValidator#validate}, which checks the input first (TODO-232).
 */
public record DateRange(LocalDate from, LocalDate to) {

    public static final int DEFAULT_DAYS = 30;

    public static DateRange resolve(String from, String to, Clock clock) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to == null || to.isBlank() ? today : LocalDate.parse(to);
        LocalDate start = from == null || from.isBlank() ? today.minusDays(DEFAULT_DAYS) : LocalDate.parse(from);
        return new DateRange(start, end);
    }
}
