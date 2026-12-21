package com.petlifecycle.reservation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ReservationEventsTest {

    @Test
    void keepsOneConnectionPerOpenScreenAndPublishesWithoutListeners() {
        var events = new ReservationEvents();
        try {
            assertDoesNotThrow(() -> events.publish("0000000700", "requested"), "열린 화면이 없어도 괜찮다");
            events.subscribe("0000000700");
            events.subscribe("0000000700");
            events.subscribe("0000000701");
            assertEquals(2, events.connections("0000000700"));
            assertEquals(1, events.connections("0000000701"));
            assertDoesNotThrow(() -> events.publish("0000000700", "canceled"));
        } finally {
            events.close();
        }
    }
}
