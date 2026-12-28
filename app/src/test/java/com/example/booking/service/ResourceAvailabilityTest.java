package com.example.booking.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ResourceAvailabilityTest {
    private final LocalDateTime day = LocalDateTime.of(2026, 12, 11, 0, 0);
    private final LocalDateTime midnight = day.plusDays(1);

    @Test
    void keepsGapsAroundOverlappingAndAdjacentPeriods() {
        var busy = List.of(new ResourceService.BusyPeriod(day.minusHours(1), day.plusHours(8)),
                new ResourceService.BusyPeriod(day.plusHours(10), day.plusHours(12)),
                new ResourceService.BusyPeriod(day.plusHours(11), day.plusHours(13)),
                new ResourceService.BusyPeriod(day.plusHours(13), day.plusHours(14)));
        assertEquals(List.of(slot(day.plusHours(8), day.plusHours(10)), slot(day.plusHours(14), midnight)),
                ResourceService.freeTimes(day, midnight, busy));
    }

    @Test
    void stopsAtOpenEndedRestrictionAndRoundsInward() {
        var busy = List.of(new ResourceService.BusyPeriod(day.plusHours(12).plusSeconds(20), null));
        assertEquals(List.of(slot(day.plusHours(9).plusMinutes(1), day.plusHours(12))),
                ResourceService.freeTimes(day.plusHours(9).plusSeconds(10), midnight, busy));
    }

    @Test
    void handlesFreeAndFullyBlockedDays() {
        assertEquals(List.of(slot(day, midnight)), ResourceService.freeTimes(day, midnight, List.of()));
        assertEquals(List.of(), ResourceService.freeTimes(day, midnight,
                List.of(new ResourceService.BusyPeriod(day.minusDays(1), midnight.plusDays(1)))));
    }

    private ResourceService.TimeSlot slot(LocalDateTime start, LocalDateTime end) {
        var offset = ZoneOffset.ofHours(9);
        return new ResourceService.TimeSlot(start.atOffset(offset), end.atOffset(offset));
    }
}
