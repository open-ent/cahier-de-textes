package fr.openent.diary.controllers;

import fr.openent.diary.security.NotebookAccess;
import fr.openent.diary.security.WorkflowUtils;
import fr.openent.diary.security.workflow.AdminVisaRead;
import org.entcore.common.user.DefaultFunctions;
import org.entcore.common.user.UserInfos;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/** Qui peut contrôler la saisie, et de quels enseignants. */
public class SessionControlControllerRightsTest {

    private static UserInfos user(String type, String structure) {
        UserInfos user = new UserInfos();
        user.setUserId("U");
        user.setType(type);
        user.setStructures(Collections.singletonList(structure));
        user.setFunctions(new HashMap<>());
        UserInfos.Action right = new UserInfos.Action();
        right.setDisplayName(WorkflowUtils.ADMIN_VISA_READ);
        user.setAuthorizedActions(Collections.singletonList(right));
        return user;
    }

    /** Même enchaînement que la route : règle des cahiers, puis restriction propre au contrôle. */
    private static Set<String> teachers(UserInfos user, String... habilitated) {
        Set<String> allowed = NotebookAccess.allowedTeachers(user, "S", new HashSet<>(Arrays.asList(habilitated)));
        return SessionControlController.controllableTeachers(user, "S", allowed);
    }

    private static boolean passesFilter(UserInfos user) {
        boolean[] result = new boolean[1];
        new AdminVisaRead().authorize(null, null, user, ok -> result[0] = ok);
        return result[0];
    }

    @Test
    public void directionDeSonEtablissementSeulement() {
        Assert.assertNull(teachers(user("Personnel", "S")));
        Assert.assertTrue(teachers(user("Personnel", "AUTRE")).isEmpty());
    }

    @Test
    public void enseignantLuiSeul() {
        Assert.assertEquals(Collections.singleton("U"), teachers(user("Teacher", "S")));
        Assert.assertEquals(Collections.singleton("U"), teachers(user("Teacher", "S"), "T1"));
        Assert.assertTrue(teachers(user("Teacher", "AUTRE")).isEmpty());
    }

    /** Directrice d'école qui enseigne : toute l'école dont elle est administratrice locale, pas une autre. */
    @Test
    public void enseignantAdministrateurLocalTouteSonEcole() {
        UserInfos.Function adml = new UserInfos.Function();
        adml.setScope(Collections.singletonList("S"));
        UserInfos director = user("Teacher", "S");
        director.getFunctions().put(DefaultFunctions.ADMIN_LOCAL, adml);
        Assert.assertNull(teachers(director));

        adml.setScope(Collections.singletonList("AUTRE"));
        Assert.assertEquals(Collections.singleton("U"), teachers(director));
    }

    @Test
    public void inspecteurSesHabilitations() {
        Assert.assertEquals(new HashSet<>(Arrays.asList("U", "T1")), teachers(user("Personnel", "RECTORAT"), "T1"));
    }

    @Test
    public void eleveEtParentRefusesMemeAvecLeDroit() {
        for (String type : Arrays.asList("Student", "Relative")) {
            Assert.assertFalse(passesFilter(user(type, "S")));
            Assert.assertTrue(teachers(user(type, "S")).isEmpty());
        }
        Assert.assertTrue(passesFilter(user("Personnel", "S")));
    }

    @Test
    public void sansDroitDeVisaRefuse() {
        UserInfos user = user("Personnel", "S");
        user.setAuthorizedActions(Collections.emptyList());
        Assert.assertFalse(passesFilter(user));
        user.getFunctions().put(DefaultFunctions.SUPER_ADMIN, new UserInfos.Function());
        Assert.assertTrue(passesFilter(user));
    }
}
