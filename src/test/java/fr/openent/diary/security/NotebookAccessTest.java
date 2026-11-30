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
        Assert.assertNull(NotebookAccess.allowedTeachers(user("PERSONNEL", "S"), "S", null));
    }

    @Test
    public void chefDePlusieursEtablissementsGardeChacun() {
        Assert.assertNull(NotebookAccess.allowedTeachers(user("PERSONNEL", "S", "L"), "L", null));
    }

    @Test
    public void admlNonRattacheVoitSonPerimetreSeulement() {
        UserInfos adml = withFunction(user("PERSONNEL", "R"), DefaultFunctions.ADMIN_LOCAL, "S");
        Assert.assertNull(NotebookAccess.allowedTeachers(adml, "S", null));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(adml, "L", null));
    }

    @Test
    public void superAdministrateurVoitTout() {
        UserInfos admc = withFunction(user("PERSONNEL"), DefaultFunctions.SUPER_ADMIN);
        Assert.assertNull(NotebookAccess.allowedTeachers(admc, "S", null));
    }

    @Test
    public void inspecteurDuRectoratLimiteASesHabilitations() {
        UserInfos inspector = user("PERSONNEL", "R");
        Assert.assertEquals(set("T1", "U"), NotebookAccess.allowedTeachers(inspector, "S", set("T1")));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, "L", null));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, "L", Collections.emptySet()));
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(inspector, null, null));
    }

    @Test
    public void inspecteurRattacheResteLimiteASesHabilitations() {
        Assert.assertEquals(set("T1", "U"), NotebookAccess.allowedTeachers(user("PERSONNEL", "S"), "S", set("T1")));
    }

    @Test
    public void enseignantNonRattacheNeVoitQueSesCahiers() {
        Assert.assertEquals(set("U"), NotebookAccess.allowedTeachers(user("ENSEIGNANT", "S"), "L", null));
    }

    @Test
    public void sansSessionAucunAcces() {
        Assert.assertTrue(NotebookAccess.allowedTeachers(null, "S", null).isEmpty());
    }
}
