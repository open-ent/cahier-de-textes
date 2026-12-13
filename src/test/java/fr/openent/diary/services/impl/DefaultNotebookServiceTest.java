package fr.openent.diary.services.impl;

import io.vertx.core.Vertx;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.unit.Async;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import org.entcore.common.sql.Sql;
import org.entcore.common.user.UserInfos;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.powermock.reflect.Whitebox;

import java.util.Arrays;
import java.util.Collections;

@RunWith(VertxUnitRunner.class)
public class DefaultNotebookServiceTest {

    private Vertx vertx;
    private DefaultNotebookService defaultNotebookService;

    @Before
    public void setUp() {
        vertx = Vertx.vertx();
        Sql.getInstance().init(vertx.eventBus(), "fr.openent.diary");
        this.defaultNotebookService = new DefaultNotebookService(vertx.eventBus(), vertx, null, new JsonObject());
    }

    @Test
    public void testGetSelectNotebookQuery(TestContext ctx) throws Exception {
        JsonArray params = new JsonArray().add("query");
        JsonArray expectedParams = new JsonArray(Arrays.asList("query","limit","offset"));
        String result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "ASC", null, "limit",
                "offset", params);
        String expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST LIMIT ? OFFSET ? ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query","limit"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "ASC", null, "limit",
                null, params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST LIMIT ? ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "ASC", null, null,
                null, params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "ASC", 1, "limit",
                "offset", params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST LIMIT 20 OFFSET 20 ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, false, "ASC", 1, null,
                null, params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST LIMIT 20 OFFSET 20 ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", true, false, "ASC", 1, null,
                null, params);
        expected = " SELECT COUNT(DISTINCT notebook_id) FROM notebooks";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "DESC", null, null,
                null, params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa DESC NULLS LAST ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);

        params = new JsonArray().add("query");
        expectedParams = new JsonArray(Arrays.asList("query"));
        result = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookQuery", false, true, "other", null, null,
                null, params);
        expected = " SELECT * FROM (SELECT DISTINCT ON (notebook_id) * FROM notebooks) AS notebooks ORDER BY visa ASC NULLS FIRST ";
        ctx.assertEquals(expected, result);
        ctx.assertEquals(expectedParams, params);
    }

    // Matières libres (subject_id vide ou « exceptional ») : le libellé fait partie de la clé du cahier.
    // Avant : notebook_id = matière$enseignant$classe, donc « Français » et « Arts plastiques » d'une même classe
    // donnaient le même identifiant et le DISTINCT ON (notebook_id) n'en gardait qu'un.
    @Test
    public void testNotebookKeyIncludesFreeSubjectLabel(TestContext ctx) throws Exception {
        String select = Whitebox.invokeMethod(this.defaultNotebookService, "getSelectNotebookContentQuery", (Boolean) null);
        String labelKey = "CASE WHEN coalesce(notebook.subject_id, '') IN ('', 'exceptional') THEN coalesce(notebook.exceptional_label, '') END";
        ctx.assertEquals(labelKey, DefaultNotebookService.FREE_SUBJECT_LABEL_KEY);
        ctx.assertTrue(select.contains("concat(notebook.subject_id, '$', notebook.teacher_id, '$', notebook.audience_id, '$' || "
                + labelKey + ") as notebook_id"), select);
        ctx.assertTrue(select.contains(labelKey + " as exceptional_label"), select);
        ctx.assertTrue(select.contains("count(distinct (notebook.type, notebook.id)) as sessions"), select);

        JsonArray params = new JsonArray();
        String filter = Whitebox.invokeMethod(this.defaultNotebookService, "getFilterSelectQueryNotebook", "s1", null,
                null, null, null, null, null, params, null);
        ctx.assertTrue(filter.endsWith("GROUP BY notebook.subject_id, notebook.teacher_id, notebook.audience_id, " + labelKey + " "), filter);
        ctx.assertEquals(new JsonArray().add("s1"), params);
    }

    @Test
    public void testNotebookContentFiltersByFreeSubjectLabel(TestContext ctx) throws Exception {
        JsonArray params = new JsonArray();
        String filter = Whitebox.invokeMethod(this.defaultNotebookService, "getFilterQueryNotebookHomeworksSessions",
                "s1", null, null, "", "Arts plastiques", "t1", "a1", false, null, null, params);
        ctx.assertTrue(filter.contains("AND notebook.subject_id = ? AND (NOT coalesce(notebook.subject_id, '') IN ('', 'exceptional') "
                + "OR coalesce(notebook.exceptional_label, '') = ?) AND notebook.teacher_id = ? "), filter);
        ctx.assertEquals(new JsonArray(Arrays.asList("s1", "", "Arts plastiques", "t1", "a1")), params);

        // Sans libellé (cahier à matière réelle, ancien client) : pas de filtre supplémentaire.
        params = new JsonArray();
        filter = Whitebox.invokeMethod(this.defaultNotebookService, "getFilterQueryNotebookHomeworksSessions",
                "s1", null, null, "sub1", null, "t1", "a1", false, null, null, params);
        ctx.assertFalse(filter.contains("exceptional_label, '') = ?"), filter);
        ctx.assertEquals(new JsonArray(Arrays.asList("s1", "sub1", "t1", "a1")), params);
    }
}
