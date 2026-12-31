package fr.openent.diary.control;

import fr.openent.diary.models.SessionControl;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.junit.Assert;
import org.junit.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Rapprochement des cours de l'emploi du temps et des séances, taux de saisie. */
public class SessionControlTest {

    private static final String DAY = "2026-11-02";
    private static final LocalDateTime NOW = LocalDateTime.parse("2026-11-02T18:00:00");

    private final SessionControl.Directory directory = new SessionControl.Directory(new JsonArray()
            .add(new JsonObject().put("id", "a401").put("name", "401").put("type", "CLASS"))
            .add(new JsonObject().put("id", "a402").put("name", "402").put("type", "CLASS"))
            .add(new JsonObject().put("id", "g1").put("name", "401 LATIN").put("type", "GROUP")));

    private static JsonObject course(String id, String from, String to, String teacher, String... classes) {
        return new JsonObject().put("_id", id).put("startDate", DAY + " " + from + ":00").put("endDate", DAY + " " + to + ":00")
                .put("teacherIds", new JsonArray().add(teacher)).put("classes", new JsonArray(Arrays.asList(classes)))
                .put("groups", new JsonArray()).put("subject", new JsonObject().put("name", "MATHS"));
    }

    private static JsonObject session(long id, String courseId, String teacher, String audience, String from, String to, boolean content) {
        return new JsonObject().put("id", id).put("course_id", courseId).put("teacher_id", teacher).put("audience_id", audience)
                .put("date", DAY).put("start_time", from + ":00").put("end_time", to + ":00").put("has_content", content)
                .put("is_published", true).put("with_homework", false);
    }

    private JsonObject control(JsonArray courses, JsonArray sessions) {
        return control(courses, sessions, Collections.emptyList(), null);
    }

    private JsonObject control(JsonArray courses, JsonArray sessions, Collection<String> audiences, Set<String> visible) {
        Map<String, String> names = new HashMap<>();
        names.put("T1", "DUPONT Anne");
        names.put("T2", "MARTIN Paul");
        return SessionControl.compute(courses, sessions, directory, audiences, NOW).toJson(names, visible, true);
    }

    private static JsonArray list(JsonObject... items) {
        return new JsonArray(Arrays.asList(items));
    }

    private static String status(JsonObject result, int i) {
        return result.getJsonArray("courses").getJsonObject(i).getString("status");
    }

    private static void assertCount(JsonObject line, int expected, int filled, int empty, int missing, Double rate) {
        Assert.assertEquals(Integer.valueOf(expected), line.getInteger("expected"));
        Assert.assertEquals(Integer.valueOf(filled), line.getInteger("filled"));
        Assert.assertEquals(Integer.valueOf(empty), line.getInteger("empty"));
        Assert.assertEquals(Integer.valueOf(missing), line.getInteger("missing"));
        Assert.assertEquals(rate, line.getDouble("rate"));
    }

    @Test
    public void seanceRattacheeAuCours() {
        // Horaire différent (cours déplacé) : le rattachement prime.
        JsonObject result = control(list(course("c1", "08:00", "09:00", "T1", "401")), list(session(1, "c1", "T1", "a401", "14:00", "15:00", true)));
        Assert.assertEquals("FILLED", status(result, 0));
        Assert.assertEquals(Long.valueOf(1), result.getJsonArray("courses").getJsonObject(0).getLong("sessionId"));
    }

    @Test
    public void sansRattachementRapprocheeParEnseignantClasseEtHoraire() {
        JsonArray courses = list(course("c1", "08:00", "09:00", "T1", "401"));
        Assert.assertEquals("FILLED", status(control(courses, list(session(1, null, "T1", "a401", "08:00", "09:00", true))), 0));
        Assert.assertEquals("MISSING", status(control(courses, list(session(1, null, "T2", "a401", "08:00", "09:00", true))), 0));
        Assert.assertEquals("MISSING", status(control(courses, list(session(1, null, "T1", "a402", "08:00", "09:00", true))), 0));
        JsonObject autreJour = session(1, null, "T1", "a401", "08:00", "09:00", true).put("date", "2026-11-03");
        Assert.assertEquals("MISSING", status(control(courses, list(autreJour)), 0));
    }

    @Test
    public void rattachementAUnCoursDisparu() {
        JsonObject result = control(list(course("nouveau", "08:00", "09:00", "T1", "401")), list(session(1, "ancien", "T1", "a401", "08:00", "09:00", true)));
        Assert.assertEquals("FILLED", status(result, 0));
    }

    @Test
    public void rattacheeAUnAutreCoursNeSertPasDeuxFois() {
        JsonArray courses = list(course("c1", "08:00", "09:00", "T1", "401"), course("c2", "09:00", "10:00", "T1", "401"));
        JsonObject result = control(courses, list(session(1, "c1", "T1", "a401", "08:00", "10:00", true)));
        Assert.assertEquals("FILLED", status(result, 0));
        Assert.assertEquals("MISSING", status(result, 1));
    }

    @Test
    public void chevauchementPartiel() {
        JsonArray courses = list(course("c1", "08:00", "09:00", "T1", "401"), course("c2", "09:00", "10:00", "T1", "401"));
        // 8 h-9 h 05 : cinq minutes de débordement ne remplissent pas le cours suivant.
        JsonObject debordement = control(courses, list(session(1, null, "T1", "a401", "08:00", "09:05", true)));
        Assert.assertEquals("FILLED", status(debordement, 0));
        Assert.assertEquals("MISSING", status(debordement, 1));
        // Exactement la moitié : retenu ; bord à bord : non.
        Assert.assertEquals("FILLED", status(control(courses, list(session(1, null, "T1", "a401", "09:30", "10:30", true))), 1));
        Assert.assertEquals("MISSING", status(control(courses, list(session(1, null, "T1", "a401", "10:00", "11:00", true))), 1));
        // Une séance de deux heures vaut pour deux heures de suite.
        JsonObject double_ = control(courses, list(session(1, null, "T1", "a401", "08:00", "10:00", true)));
        Assert.assertEquals("FILLED", status(double_, 0));
        Assert.assertEquals("FILLED", status(double_, 1));
    }

    @Test
    public void deuxSeancesPourUnCours() {
        JsonArray courses = list(course("c1", "08:00", "10:00", "T1", "401"));
        JsonObject result = control(courses, list(session(1, null, "T1", "a401", "08:00", "09:00", false), session(2, null, "T1", "a401", "09:00", "10:00", true)));
        assertCount(result.getJsonObject("total"), 1, 1, 0, 0, 100.0);
        JsonObject line = result.getJsonArray("courses").getJsonObject(0);
        Assert.assertEquals(Integer.valueOf(2), line.getInteger("sessionCount"));
        Assert.assertEquals(Long.valueOf(2), line.getLong("sessionId"));
    }

    @Test
    public void seanceSansContenu() {
        JsonObject result = control(list(course("c1", "08:00", "09:00", "T1", "401")), list(session(1, "c1", "T1", "a401", "08:00", "09:00", false)));
        Assert.assertEquals("EMPTY", status(result, 0));
        assertCount(result.getJsonObject("total"), 1, 0, 1, 0, 0.0);
    }

    @Test
    public void coursFuturOuEnCoursNonControle() {
        JsonArray courses = list(course("passe", "17:00", "18:00", "T1", "401"), course("encours", "17:30", "18:30", "T1", "401"),
                course("futur", "19:00", "20:00", "T1", "401"));
        JsonObject result = control(courses, new JsonArray());
        assertCount(result.getJsonObject("total"), 1, 0, 0, 1, 0.0);
        Assert.assertEquals("passe", result.getJsonArray("courses").getJsonObject(0).getString("courseId"));
    }

    @Test
    public void aucunCours() {
        JsonObject result = control(new JsonArray(), list(session(1, null, "T1", "a401", "08:00", "09:00", true)));
        assertCount(result.getJsonObject("total"), 0, 0, 0, 0, null);
        Assert.assertTrue(result.getJsonArray("teachers").isEmpty());
        Assert.assertTrue(result.getJsonArray("audiences").isEmpty());
    }

    @Test
    public void coursCommunADeuxClasses() {
        JsonArray courses = list(course("c1", "08:00", "09:00", "T1", "401", "402"));
        JsonArray sessions = list(session(1, "c1", "T1", "a401", "08:00", "09:00", true));
        JsonObject result = control(courses, sessions);
        assertCount(result.getJsonObject("total"), 2, 1, 0, 1, 50.0);
        assertCount(result.getJsonArray("audiences").getJsonObject(0), 1, 1, 0, 0, 100.0);
        assertCount(result.getJsonArray("audiences").getJsonObject(1), 1, 0, 0, 1, 0.0);
        // Filtre sur la 402 : seule sa part du cours est comptée.
        assertCount(control(courses, sessions, Collections.singletonList("a402"), null).getJsonObject("total"), 1, 0, 0, 1, 0.0);
    }

    @Test
    public void coursADeuxEnseignants() {
        JsonObject shared = course("c1", "08:00", "09:00", "T1", "401");
        shared.getJsonArray("teacherIds").add("T2");
        JsonArray sessions = list(session(1, null, "T2", "a401", "08:00", "09:00", true));
        JsonObject result = control(list(shared), sessions);
        assertCount(result.getJsonObject("total"), 1, 1, 0, 0, 100.0);
        Assert.assertEquals(2, result.getJsonArray("teachers").size());
        // Un enseignant ne reçoit pas la ligne de son collègue.
        JsonArray own = control(list(shared), sessions, Collections.emptyList(), Collections.singleton("T1")).getJsonArray("teachers");
        Assert.assertEquals(1, own.size());
        Assert.assertEquals("DUPONT Anne", own.getJsonObject(0).getString("name"));
    }

    @Test
    public void groupeEtCoursSansEnseignantOuSansClasse() {
        JsonObject latin = course("c1", "08:00", "09:00", "T1").put("groups", new JsonArray().add("401 LATIN"));
        JsonObject reunion = course("c2", "10:00", "11:00", "T1");
        JsonObject permanence = course("c3", "11:00", "12:00", "T1", "401").put("teacherIds", new JsonArray());
        JsonObject result = control(list(latin, reunion, permanence), list(session(1, null, "T1", "g1", "08:00", "09:00", true)));
        assertCount(result.getJsonObject("total"), 1, 1, 0, 0, 100.0);
        Assert.assertEquals(Integer.valueOf(2), result.getInteger("skipped"));
    }

    @Test
    public void tauxArrondiVersLeBas() {
        JsonArray courses = list(course("c1", "08:00", "09:00", "T1", "401"), course("c2", "09:00", "10:00", "T1", "401"), course("c3", "10:00", "11:00", "T1", "401"));
        JsonArray sessions = list(session(1, "c1", "T1", "a401", "08:00", "09:00", true), session(2, "c2", "T1", "a401", "09:00", "10:00", true));
        assertCount(control(courses, sessions).getJsonArray("teachers").getJsonObject(0), 3, 2, 0, 1, 66.6);
    }
}
