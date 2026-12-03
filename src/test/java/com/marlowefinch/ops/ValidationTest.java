package com.marlowefinch.ops;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * TODO-232: server-side validation of from, to and limit. Every rule answers 400 with
 * {@code {"errors": [...]}}, and valid input (including the defaults) still answers 200.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class ValidationTest {

    private static final String BAD_FROM = "from must be an ISO date (YYYY-MM-DD)";
    private static final String BAD_TO = "to must be an ISO date (YYYY-MM-DD)";
    private static final String FROM_AFTER_TO = "from must be on or before to";
    private static final String TOO_LONG = "the date range may span at most 366 days";
    private static final String BAD_LIMIT = "limit must be an integer between 1 and 500";

    /** 2026-09-21 minus 367 days is 2025-09-19; minus 366 days is 2025-09-20. */
    private static final String FROM_367_DAYS = "2025-09-19";
    private static final String FROM_366_DAYS = "2025-09-20";
    private static final String TODAY = "2026-09-21";

    @Autowired
    private MockMvc mvc;

    // ---- AC-1: from and to must be ISO dates ----

    @Test
    void malformedFromIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "next-tuesday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_FROM)));
    }

    @Test
    void malformedToIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("to", "2026-13-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_TO)));
    }

    @Test
    void aDateWithoutTheIsoShapeIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "21/09/2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_FROM)));
    }

    // ---- AC-2: ordering and span ----

    @Test
    void fromAfterToIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", TODAY).param("to", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_AFTER_TO)));
    }

    @Test
    void aRangeOf367DaysIsRejected() throws Exception {
        mvc.perform(get("/api/kpis").param("from", FROM_367_DAYS).param("to", TODAY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(TOO_LONG)));
    }

    @Test
    void aRangeOf366DaysIsAccepted() throws Exception {
        mvc.perform(get("/api/kpis").param("from", FROM_366_DAYS).param("to", TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(FROM_366_DAYS))
                .andExpect(jsonPath("$.to").value(TODAY));
    }

    @Test
    void aSameDayRangeIsAccepted() throws Exception {
        mvc.perform(get("/api/kpis").param("from", TODAY).param("to", TODAY))
                .andExpect(status().isOk());
    }

    // ---- AC-3: limit is an integer from 1 to 500 ----

    @Test
    void limitZeroIsRejected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    @Test
    void limit501IsRejected() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "501"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_LIMIT)));
    }

    @Test
    void limitOneIsAccepted() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void limit500IsAccepted() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "500"))
                .andExpect(status().isOk());
    }

    // ---- AC-4: every endpoint that takes the parameters applies the rules ----

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/kpis",
            "/api/deliveries/on-time",
            "/api/deliveries/late",
            "/api/tickets/by-category"
    })
    void everyDateEndpointRejectsAMalformedFrom(String path) throws Exception {
        mvc.perform(get(path).param("from", "next-tuesday"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(BAD_FROM)));
    }

    @Test
    void severalProblemsInOneRequestGiveSeveralEntries() throws Exception {
        mvc.perform(get("/api/deliveries/late")
                        .param("from", "next-tuesday")
                        .param("to", "someday")
                        .param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(3)))
                .andExpect(jsonPath("$.errors", contains(BAD_FROM, BAD_TO, BAD_LIMIT)));
    }

    @Test
    void fromAfterToAndABadLimitGiveTwoEntries() throws Exception {
        mvc.perform(get("/api/deliveries/late")
                        .param("from", TODAY)
                        .param("to", "2026-09-01")
                        .param("limit", "501"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(FROM_AFTER_TO, BAD_LIMIT)));
    }

    // ---- Valid requests and defaults still work ----

    @Test
    void aValidRequestStillReturns200() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-01").param("to", TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-09-01"))
                .andExpect(jsonPath("$.to").value(TODAY));
    }

    @Test
    void noParametersUseTheDefaultThirtyDayRange() throws Exception {
        mvc.perform(get("/api/kpis"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-08-22"))
                .andExpect(jsonPath("$.to").value(TODAY));
    }

    @Test
    void noParametersOnTheLateEndpointUseTheDefaultLimitOfTwenty() throws Exception {
        mvc.perform(get("/api/deliveries/late"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(lessThanOrEqualTo(20))));
    }
}
