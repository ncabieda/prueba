package com.marlowefinch.ops;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SummaryController {

    private final DashboardRepository repository;
    private final Clock clock;

    public SummaryController(DashboardRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @GetMapping("/api/summary")
    public Summary summary(@RequestParam(required = false) String from,
                           @RequestParam(required = false) String to) {
        DateRange range = DateRange.resolve(from, to, clock);
        Kpis kpis = repository.kpis(range);

        String worstCarrier = repository.onTimeByCarrier(range).stream()
                .filter(carrier -> carrier.rate() != null)
                .min(Comparator.comparing(CarrierOnTime::rate))
                .map(CarrierOnTime::carrier)
                .orElse(null);

        String busiestCategory = busiestCategory(repository.ticketsByCategory(range));

        return new Summary(kpis.from(), kpis.to(), kpis.onTimeRate(), kpis.openTickets(),
                kpis.revenue(), kpis.orders(), worstCarrier, busiestCategory);
    }

    /** The category with the most tickets opened in the range; ties go to the name that sorts first. */
    private static String busiestCategory(List<TicketCategoryCount> counts) {
        return counts.stream()
                .max(Comparator.comparingLong(TicketCategoryCount::total)
                        .thenComparing(TicketCategoryCount::category, Comparator.reverseOrder()))
                .map(TicketCategoryCount::category)
                .orElse(null);
    }
}
