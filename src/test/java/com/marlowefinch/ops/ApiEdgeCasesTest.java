package com.marlowefinch.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Edge cases of the JSON API: blank and missing parameters, empty and inverted ranges,
 * limits, ordering, and cross-endpoint consistency. Invalid input is rejected with 400
 * (TODO-232); see ValidationTest for the full rule set.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class ApiEdgeCasesTest {

    private static final String TODAY = "2026-09-21";
    private static final String DEFAULT_FROM = "2026-08-22";
    private static final String NINETY_FROM = "2026-06-23";

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode getJson(String url) throws Exception {
        MvcResult result = mvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    // ---------- /api/kpis ----------

    @Test
    void kpisWithOnlyFromEndAtToday() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2026-09-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-09-01"))
                .andExpect(jsonPath("$.to").value(TODAY));
    }

    /** The default start is measured from today, not from the given end date. */
    @Test
    void kpisWithOnlyToKeepTheDefaultStartMeasuredFromToday() throws Exception {
        mvc.perform(get("/api/kpis").param("to", "2026-09-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(DEFAULT_FROM))
                .andExpect(jsonPath("$.to").value("2026-09-10"));
    }

    @Test
    void kpisTreatBlankParametersAsAbsent() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "").param("to", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(DEFAULT_FROM))
                .andExpect(jsonPath("$.to").value(TODAY));
    }

    @Test
    void kpisWithFromAfterToIsABadRequest() throws Exception {
        mvc.perform(get("/api/kpis").param("from", TODAY).param("to", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("from must be on or before to"));
    }

    @Test
    void kpisOnAnEmptyRangeHaveZeroRevenue() throws Exception {
        JsonNode kpis = getJson("/api/kpis?from=2020-01-01&to=2020-01-31");
        assertThat(kpis.get("revenue").decimalValue().compareTo(BigDecimal.ZERO)).isZero();
        assertThat(kpis.get("orders").asLong()).isZero();
    }

    @Test
    void kpisOpenTicketsAreZeroInAFutureRange() throws Exception {
        mvc.perform(get("/api/kpis").param("from", "2030-01-01").param("to", "2030-12-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openTickets").value(0));
    }

    @Test
    void kpisDeliveryCountsMatchTheSumOfTheCarrierRows() throws Exception {
        JsonNode kpis = getJson("/api/kpis");
        long delivered = 0;
        long onTime = 0;
        for (JsonNode row : getJson("/api/deliveries/on-time")) {
            delivered += row.get("delivered").asLong();
            onTime += row.get("onTime").asLong();
        }
        assertThat(kpis.get("deliveries").asLong()).isEqualTo(delivered);
        assertThat(kpis.get("onTimeDeliveries").asLong()).isEqualTo(onTime);
    }

    // ---------- /api/deliveries/on-time ----------

    @Test
    void onTimeOnAnEmptyRangeStillListsEveryCarrierWithZeroCounts() throws Exception {
        JsonNode rows = getJson("/api/deliveries/on-time?from=2020-01-01&to=2020-01-31");
        assertThat(rows).hasSize(4);
        for (JsonNode row : rows) {
            assertThat(row.get("delivered").asLong()).isZero();
            assertThat(row.get("onTime").asLong()).isZero();
        }
    }

    @Test
    void onTimeRowsAreOrderedByCarrierName() throws Exception {
        List<String> names = new ArrayList<>();
        for (JsonNode row : getJson("/api/deliveries/on-time")) {
            names.add(row.get("carrier").asText());
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(null);
        assertThat(names).isEqualTo(sorted);
    }

    @Test
    void onTimeNeverCountsMoreOnTimeDeliveriesThanDeliveries() throws Exception {
        for (JsonNode row : getJson("/api/deliveries/on-time?from=" + NINETY_FROM + "&to=" + TODAY)) {
            assertThat(row.get("onTime").asLong()).isLessThanOrEqualTo(row.get("delivered").asLong());
        }
    }

    @Test
    void onTimeRatesAreOnTimeOverDelivered() throws Exception {
        for (JsonNode row : getJson("/api/deliveries/on-time")) {
            long delivered = row.get("delivered").asLong();
            if (delivered > 0) {
                double expected = (double) row.get("onTime").asLong() / delivered;
                assertThat(row.get("rate").asDouble()).isCloseTo(expected, org.assertj.core.data.Offset.offset(0.0001));
            }
        }
    }

    // ---------- /api/deliveries/late ----------

    @Test
    void lateDefaultLimitIsTwentyRows() throws Exception {
        int total = getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY + "&limit=500").size();
        int capped = getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY).size();
        assertThat(total).isPositive();
        assertThat(capped).isEqualTo(Math.min(20, total));
    }

    @Test
    void lateWithLimitZeroIsABadRequest() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]").value("limit must be an integer between 1 and 500"));
    }

    @Test
    void lateWithLimitOneReturnsTheWorstDelivery() throws Exception {
        int worst = 0;
        for (JsonNode row : getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY + "&limit=500")) {
            worst = Math.max(worst, row.get("daysLate").asInt());
        }
        JsonNode one = getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY + "&limit=1");
        assertThat(one).hasSize(1);
        assertThat(one.get(0).get("daysLate").asInt()).isEqualTo(worst);
    }

    @Test
    void lateWithANonIntegerLimitIsABadRequest() throws Exception {
        mvc.perform(get("/api/deliveries/late").param("limit", "many"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0]").value("limit must be an integer between 1 and 500"));
    }

    @Test
    void lateRowsAreSortedWorstFirst() throws Exception {
        int previous = Integer.MAX_VALUE;
        for (JsonNode row : getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY + "&limit=500")) {
            int daysLate = row.get("daysLate").asInt();
            assertThat(daysLate).isLessThanOrEqualTo(previous);
            previous = daysLate;
        }
    }

    @Test
    void everyLateRowIsLateByAtLeastOneDay() throws Exception {
        for (JsonNode row : getJson("/api/deliveries/late?from=" + NINETY_FROM + "&to=" + TODAY + "&limit=500")) {
            assertThat(row.get("daysLate").asInt()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void lateOnAnEmptyRangeReturnsNoRows() throws Exception {
        assertThat(getJson("/api/deliveries/late?from=2020-01-01&to=2020-01-31")).hasSize(0);
    }

    // ---------- /api/tickets/by-category ----------

    @Test
    void ticketsOnAnEmptyRangeReturnNoCategories() throws Exception {
        assertThat(getJson("/api/tickets/by-category?from=2020-01-01&to=2020-01-31")).hasSize(0);
    }

    @Test
    void ticketOpenCountIsNeverMoreThanTheTotal() throws Exception {
        for (JsonNode row : getJson("/api/tickets/by-category")) {
            assertThat(row.get("open").asLong()).isLessThanOrEqualTo(row.get("total").asLong());
        }
    }

    @Test
    void openTicketsByCategoryAddUpToTheKpiTile() throws Exception {
        long open = 0;
        for (JsonNode row : getJson("/api/tickets/by-category")) {
            open += row.get("open").asLong();
        }
        assertThat(open).isEqualTo(getJson("/api/kpis").get("openTickets").asLong());
    }

    @Test
    void ticketCategoriesAreOrderedByOpenCountDescending() throws Exception {
        long previous = Long.MAX_VALUE;
        for (JsonNode row : getJson("/api/tickets/by-category")) {
            long open = row.get("open").asLong();
            assertThat(open).isLessThanOrEqualTo(previous);
            previous = open;
        }
    }

    // ---------- /api/vendors ----------

    @Test
    void vendorRowsCarryTheSeedValues() throws Exception {
        JsonNode helpSpark = getJson("/api/vendors").get(3);
        assertThat(helpSpark.get("name").asText()).isEqualTo("HelpSpark");
        assertThat(helpSpark.get("annualSpend").decimalValue().compareTo(new BigDecimal("31800"))).isZero();
        assertThat(helpSpark.get("owner").asText()).isEqualTo("Aisha Rahman");
        assertThat(helpSpark.get("noticeDays").asInt()).isEqualTo(30);
    }

    @Test
    void vendorIdsAreUnique() throws Exception {
        Set<Long> ids = new HashSet<>();
        for (JsonNode vendor : getJson("/api/vendors")) {
            ids.add(vendor.get("id").asLong());
        }
        assertThat(ids).hasSize(8);
    }

    @Test
    void daysUntilContractEndMatchTheContractDate() throws Exception {
        LocalDate today = LocalDate.parse(TODAY);
        for (JsonNode vendor : getJson("/api/vendors")) {
            long expected = ChronoUnit.DAYS.between(today, LocalDate.parse(vendor.get("contractEnd").asText()));
            assertThat(vendor.get("daysUntilContractEnd").asLong()).isEqualTo(expected);
        }
    }
}
