package com.marlowefinch.ops;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks the query parameters of the /api endpoints (TODO-232).
 *
 * Missing or blank parameters take their defaults (last 30 days ending today, limit 20).
 * Every problem in a request is collected and reported together, then thrown as one
 * {@link InvalidRequestException}, which {@link ValidationErrorAdvice} turns into a 400.
 */
public final class RequestValidator {

    static final int MAX_SPAN_DAYS = 366;
    static final int MIN_LIMIT = 1;
    static final int MAX_LIMIT = 500;

    private RequestValidator() {
    }

    /** The validated date window and row limit. The limit is the default when none was given. */
    public record Params(DateRange range, int limit) {
    }

    /**
     * Validates {@code from}, {@code to} and, when non-null, {@code limit}.
     * Pass {@code null} for {@code limit} on endpoints that do not take one.
     */
    public static Params validate(String from, String to, String limit, Clock clock) {
        List<String> errors = new ArrayList<>();

        boolean datesWellFormed = true;
        if (!isBlank(from) && !isIsoDate(from)) {
            errors.add("from must be an ISO date (YYYY-MM-DD)");
            datesWellFormed = false;
        }
        if (!isBlank(to) && !isIsoDate(to)) {
            errors.add("to must be an ISO date (YYYY-MM-DD)");
            datesWellFormed = false;
        }

        DateRange range = null;
        if (datesWellFormed) {
            range = DateRange.resolve(from, to, clock);
            if (range.from().isAfter(range.to())) {
                errors.add("from must be on or before to");
            } else if (ChronoUnit.DAYS.between(range.from(), range.to()) > MAX_SPAN_DAYS) {
                errors.add("the date range may span at most 366 days");
            }
        }

        int effectiveLimit = DeliveryController.DEFAULT_LIMIT;
        if (limit != null && !isBlank(limit)) {
            Integer parsed = parseIntOrNull(limit);
            if (parsed == null || parsed < MIN_LIMIT || parsed > MAX_LIMIT) {
                errors.add("limit must be an integer between 1 and 500");
            } else {
                effectiveLimit = parsed;
            }
        }

        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        return new Params(range, effectiveLimit);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean isIsoDate(String value) {
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static Integer parseIntOrNull(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Thrown when one or more query parameters are invalid. Carries every problem found. */
    public static final class InvalidRequestException extends RuntimeException {

        private final List<String> errors;

        public InvalidRequestException(List<String> errors) {
            super(String.join("; ", errors));
            this.errors = List.copyOf(errors);
        }

        public List<String> errors() {
            return errors;
        }
    }
}
