package fr.openent.diary.security;

import org.entcore.common.user.DefaultFunctions;
import org.entcore.common.user.UserInfos;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Qui peut lister, lire et viser les cahiers d'un établissement. */
public class NotebookAccessTest {

    private UserInfos user(String type, String... structures) {
        UserInfos u = new UserInfos();
        u.setUserId("U");
        u.setType(type);
        u.setStructures(Arrays.asList(structures));
        u.setFunctions(new HashMap<>());
        return u;
    }

    private UserInfos withFunction(UserInfos u, String code, String... scope) {
        UserInfos.Function f = new UserInfos.Function();
        f.setCode(code);
        f.setScope(Arrays.asList(scope));
        Map<String, UserInfos.Function> functions = new HashMap<>();
        functions.put(code, f);
        u.setFunctions(functions);
        return u;
    }

    private Set<String> set(String... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    @Test
    public void personnelRattacheVoitTout() {
        Assert.assertNull(NotebookAccess.allowedTeachers(user("Personnel", "S"), "S", null));
    }

    @Test
    public void chefDePlusieursEtablissementsGardeChacun() {
        Assert.assertNull(NotebookAccess.allowedTeachers(user("Personnel", "S", "L"), "L", null));
    }

    @Test
    public void admlNonRattacheVoitSonPerimetreSeulement() {
        UserInfos adml = withFunction(user("Personnel", "R"), DefaultFunctions.ADMIN_LOCAL, "S");
        Assert.assertNull(NotebookAccess.allowedTeachers(adml, "S", null));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(adml, "L", null));
    }

    @Test
    public void superAdministrateurVoitTout() {
        UserInfos admc = withFunction(user("Personnel"), DefaultFunctions.SUPER_ADMIN);
        Assert.assertNull(NotebookAccess.allowedTeachers(admc, "S", null));
    }

    @Test
    public void inspecteurDuRectoratLimiteASesHabilitations() {
        UserInfos inspector = user("Personnel", "R");
        Assert.assertEquals(set("T1", "U"), NotebookAccess.allowedTeachers(inspector, "S", set("T1")));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, "L", null));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, "L", Collections.emptySet()));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, null, null));
    }

    @Test
    public void inspecteurRattacheResteLimiteASesHabilitations() {
        Assert.assertEquals(set("T1", "U"), NotebookAccess.allowedTeachers(user("Personnel", "S"), "S", set("T1")));
    }

    @Test
    public void enseignantNonRattacheNeVoitQueSesCahiers() {
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(user("Teacher", "S"), "L", null));
    }

    @Test
    public void sansSessionAucunAcces() {
        Assert.assertTrue(NotebookAccess.allowedTeachers(null, "S", null).isEmpty());
    }

    @Test
    public void seanceLisibleSelonSonEnseignant() {
        io.vertx.core.json.JsonObject session = new io.vertx.core.json.JsonObject().put("structure_id", "S").put("teacher_id", "T1");
        Assert.assertTrue(NotebookAccess.readable(session, null));
        Assert.assertTrue(NotebookAccess.readable(session, set("T1", "U")));
        Assert.assertFalse(NotebookAccess.readable(session, set("T2", "U")));
        Assert.assertFalse(NotebookAccess.readable(session, Collections.emptySet()));
    }

    @Test
    public void eleveEtParentLisentDansLeurEtablissementSeulement() {
        for (String type : Arrays.asList("Student", "Relative")) {
            Assert.assertNull(NotebookAccess.allowedTeachers(user(type, "S"), "S", null));
            Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(user(type, "S"), "L", null));
        }
    }

    private io.vertx.core.json.JsonObject row(String structureId, String teacherId) {
        return new io.vertx.core.json.JsonObject().put("structure_id", structureId).put("teacher_id", teacherId);
    }

    @Test
    public void listesFiltreesParEtablissement() {
        Map<String, Set<String>> allowed = new HashMap<>();
        allowed.put("S", null);
        allowed.put("L", set("T1"));
        io.vertx.core.json.JsonArray rows = new io.vertx.core.json.JsonArray()
                .add(row("S", "T9")).add(row("L", "T1")).add(row("L", "T2")).add(row("X", "T1")).add(row(null, "T1"));
        Assert.assertEquals(new io.vertx.core.json.JsonArray().add(row("S", "T9")).add(row("L", "T1")),
                NotebookAccess.keepReadable(rows, allowed));
    }

    @Test
    public void brouillonsRetires() {
        io.vertx.core.json.JsonObject published = new io.vertx.core.json.JsonObject().put("is_published", true);
        io.vertx.core.json.JsonArray rows = new io.vertx.core.json.JsonArray().add(published)
                .add(new io.vertx.core.json.JsonObject().put("is_published", false)).add(new io.vertx.core.json.JsonObject()).addNull();
        Assert.assertEquals(new io.vertx.core.json.JsonArray().add(published), NotebookAccess.publishedOnly(rows));
        Assert.assertTrue(NotebookAccess.publishedOnly(null).isEmpty());
    }

    @Test
    public void archivesDeSonEtablissement() {
        Assert.assertTrue(NotebookAccess.belongsToStructure(user("Teacher", "S"), "S"));
        Assert.assertFalse(NotebookAccess.belongsToStructure(user("Personnel", "R"), "S"));
        Assert.assertFalse(NotebookAccess.belongsToStructure(null, "S"));
    }

    @Test
    public void donneesDeLEleveParLuiMeme() {
        boolean[] r = new boolean[1];
        NotebookAccess.isSelfOrParent(user("Student", "S"), "U", x -> r[0] = x);
        Assert.assertTrue(r[0]);
        for (String type : Arrays.asList("Student", "Teacher", "Personnel")) {
            NotebookAccess.isSelfOrParent(user(type, "S"), "autre", x -> r[0] = x);
            Assert.assertFalse(type, r[0]);
        }
    }
}
