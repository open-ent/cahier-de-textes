package fr.openent.diary.services.impl;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.junit.Test;
import org.powermock.reflect.Whitebox;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.Assert.*;

/**
 * Lieu du travail à faire : vérifie que l'ajout de la colonne « location » ne casse aucun des chemins
 * qui lisent ou écrivent un devoir (progression, séance, schéma d'entrée, migration).
 * Ex. appliquer une progression crée un devoir sans lieu → la base met « HOME ».
 */
public class HomeworkLocationPathsTest {

    private static String resource(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/resources/" + path)), StandardCharsets.UTF_8);
    }

    /** L'INSERT d'une progression est positionnel : autant de « ? » que de valeurs, et pas de lieu (défaut HOME). */
    @Test
    public void progressionInsertStaysConsistent() throws Exception {
        ProgessionServiceImpl service = new ProgessionServiceImpl("diary.progression");
        JsonObject homework = new JsonObject().put("estimatedTime", 10).put("description", "d").put("owner_id", "o");
        JsonObject session = new JsonObject().put("subject_id", "s").put("structure_id", "st").put("teacher_id", "t")
                .put("audience_id", "a").put("color", "c").put("is_published", false).put("id", 1).put("date", "2026-01-01");
        JsonObject stmt = Whitebox.invokeMethod(service, "getHomeworksProgressionToHomeworks", homework, session);
        String query = stmt.getString("statement");
        long placeholders = query.chars().filter(c -> c == '?').count();
        assertEquals(placeholders, stmt.getJsonArray("values").size());
        assertFalse(query.contains("location"));
    }

    /** Le devoir donné depuis une séance garde son lieu : l'objet transmis à createHomework est le même. */
    @Test
    public void sessionHomeworkKeepsLocation() throws Exception {
        DefaultSessionsHomeworkService service = new DefaultSessionsHomeworkService(
                io.vertx.core.Vertx.vertx().eventBus(), null);
        JsonObject homework = new JsonObject().put("location", "SCHOOL").put("description", "d");
        JsonObject sessionHomework = new JsonObject().put("id", 4L).put("due_date", "2026-01-01")
                .put("audience_id", "a").put("subject_id", "s").put("homework", homework);
        JsonObject out = Whitebox.invokeMethod(service, "formatHomeworkObjectWithSession", sessionHomework);
        assertEquals("SCHOOL", out.getString("location"));
    }

    @Test
    public void schemaDeclaresLocationEnum() throws Exception {
        JsonObject schema = new JsonObject(resource("jsonschema/homework.json"));
        JsonObject location = schema.getJsonObject("properties").getJsonObject("location");
        assertEquals(new JsonArray().add("HOME").add("SCHOOL"), location.getJsonArray("enum"));
        // Facultatif : un ancien client qui n'envoie pas le lieu reste accepté.
        assertFalse(schema.getJsonArray("required").contains("location"));
    }

    @Test
    public void migrationIsIdempotentWithHomeDefault() throws Exception {
        String sql = resource("sql/037-diary-homework-location.sql");
        assertTrue(sql.contains("ADD COLUMN IF NOT EXISTS location VARCHAR(16) NOT NULL DEFAULT 'HOME'"));
        assertTrue(sql.contains("IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'homework_location_check')"));
        assertTrue(sql.contains("CHECK (location IN ('HOME', 'SCHOOL'))"));
    }

    /** La vue diary.notebook liste ses colonnes : la nouvelle colonne n'y change rien. */
    @Test
    public void notebookViewListsExplicitColumns() throws Exception {
        String sql = resource("sql/027-MCDT-128-diary-archive-notebook.sql");
        assertFalse(sql.toLowerCase().contains("select *"));
        assertFalse(sql.contains("homework.*"));
    }
}
