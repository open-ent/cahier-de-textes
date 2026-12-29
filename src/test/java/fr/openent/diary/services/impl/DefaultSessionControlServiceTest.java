package fr.openent.diary.services.impl;

import fr.openent.diary.models.SessionControlRequest;
import io.vertx.core.json.JsonArray;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class DefaultSessionControlServiceTest {

    @Test
    public void enseignantsDemandesEtAutorises() {
        Set<String> own = Collections.singleton("T1");
        Assert.assertNull(DefaultSessionControlService.teacherScope(Collections.emptyList(), null));
        Assert.assertEquals(own, DefaultSessionControlService.teacherScope(Collections.emptyList(), own));
        Assert.assertEquals(new HashSet<>(Collections.singletonList("T2")), DefaultSessionControlService.teacherScope(Collections.singletonList("T2"), null));
        Assert.assertTrue(DefaultSessionControlService.teacherScope(Collections.singletonList("T2"), own).isEmpty());
    }

    @Test
    public void requeteParametree() {
        SessionControlRequest request = new SessionControlRequest("S", "2026-11-02", "2026-11-08", Collections.emptyList(), Collections.emptyList());
        JsonArray values = new JsonArray();
        String query = DefaultSessionControlService.sessionsQuery(request, Arrays.asList("T1", "T2"), values);
        Assert.assertEquals(new JsonArray(Arrays.asList("S", "S", "2026-11-02", "2026-11-08", "T1", "T2", "2026-10-02", "2026-12-09")), values);
        Assert.assertEquals(values.size(), query.chars().filter(c -> c == '?').count());
    }
}
