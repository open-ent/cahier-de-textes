package fr.openent.diary.control;

import fr.openent.diary.models.SessionControlRequest;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;

public class SessionControlRequestTest {

    private static String error(String start, String end) {
        try {
            new SessionControlRequest("S", start, end, Collections.emptyList(), Collections.emptyList());
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    @Test
    public void datesManquantesOuIncorrectes() {
        Assert.assertEquals("diary.control.error.dates", error(null, "2026-09-30"));
        Assert.assertEquals("diary.control.error.dates", error("2026-09-01", ""));
        Assert.assertEquals("diary.control.error.dates", error("01/09/2026", "2026-09-30"));
        Assert.assertEquals("diary.control.error.dates", error("2026-02-30", "2026-03-30"));
    }

    @Test
    public void bornesEtDuree() {
        Assert.assertNull(error("2026-09-01", "2026-09-01"));
        Assert.assertEquals("diary.control.error.order", error("2026-09-02", "2026-09-01"));
        Assert.assertNull(error("2026-09-01", "2026-12-02"));
        Assert.assertEquals("diary.control.error.duration", error("2026-09-01", "2026-12-03"));
    }
}
