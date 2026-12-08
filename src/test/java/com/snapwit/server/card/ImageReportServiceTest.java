package com.snapwit.server.card;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ImageReportServiceTest {
    @Test
    void notFoundAndForbiddenCountAsBroken() {
        assertTrue(ImageReportService.isBrokenStatus(404));
        assertTrue(ImageReportService.isBrokenStatus(410));
        assertTrue(ImageReportService.isBrokenStatus(403));
    }

    @Test
    void successAndTemporaryErrorsAreNotBroken() {
        assertFalse(ImageReportService.isBrokenStatus(200));
        assertFalse(ImageReportService.isBrokenStatus(429));
        assertFalse(ImageReportService.isBrokenStatus(503));
    }

    @Test
    void sameIpGivesSameKey() {
        assertEquals(ImageReportService.reporterKey("1.2.3.4"), ImageReportService.reporterKey("1.2.3.4"));
        assertNotEquals(ImageReportService.reporterKey("1.2.3.4"), ImageReportService.reporterKey("1.2.3.5"));
    }
}
