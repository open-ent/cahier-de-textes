package fr.openent.diary.helper;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.junit.Assert;
import org.junit.Test;

public class SessionControlCsvTest {

    private static String key(String key) {
        return key.replace("diary.control.", "");
    }

    @Test
    public void detailDesCours() {
        JsonObject line = new JsonObject().put("date", "2026-11-02").put("startTime", "08:00").put("endTime", "09:00")
                .put("subject", "Sortie ; musée").put("audience", new JsonObject().put("name", "401"))
                .put("teachers", new JsonArray().add(new JsonObject().put("name", "DUPONT Anne")).add(new JsonObject().put("name", "")))
                .put("status", "MISSING");
        String csv = SessionControlCsv.render(new JsonObject().put("courses", new JsonArray().add(line)), "courses", SessionControlCsvTest::key);
        Assert.assertEquals("\uFEFFdate;start;end;teacher;audience;subject;status;published;homework\r\n" +
                "02/11/2026;08:00;09:00;DUPONT Anne, unknown;401;\"Sortie ; musée\";status.MISSING;;\r\n", csv);
    }

    @Test
    public void syntheseParEnseignant() {
        JsonObject line = new JsonObject().put("name", "DUPONT Anne").put("expected", 3).put("filled", 2).put("empty", 0).put("missing", 1).put("rate", 66.6);
        String csv = SessionControlCsv.render(new JsonObject().put("teachers", new JsonArray().add(line)), "teachers", SessionControlCsvTest::key);
        Assert.assertEquals("\uFEFFteacher;expected;filled;empty;missing;rate\r\nDUPONT Anne;3;2;0;1;66,6\r\n", csv);
    }

    @Test
    public void celluleNonExecutable() {
        Assert.assertEquals("'=1+1", SessionControlCsv.cell("=1+1"));
        Assert.assertEquals("\"dit \"\"non\"\"\"", SessionControlCsv.cell("dit \"non\""));
        Assert.assertEquals("", SessionControlCsv.cell(null));
    }
}
