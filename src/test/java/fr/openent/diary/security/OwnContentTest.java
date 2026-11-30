package fr.openent.diary.security;

import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.entcore.common.user.DefaultFunctions;
import org.entcore.common.user.UserInfos;
import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;

/** Parties de la règle qui ne touchent pas la base ; la propriété elle-même est vérifiée par la spec e2e 22. */
public class OwnContentTest {

    private UserInfos user() {
        UserInfos u = new UserInfos();
        u.setUserId("U");
        u.setType("Teacher");
        u.setFunctions(new HashMap<>());
        u.setAuthorizedActions(Collections.emptyList());
        return u;
    }

    @Test
    public void identifiantsIllisiblesRefuses() {
        Assert.assertEquals(Long.valueOf(12), OwnContent.parse("12"));
        Assert.assertNull(OwnContent.parse("abc"));
        Assert.assertNull(OwnContent.parse(null));
        Assert.assertEquals(Arrays.asList(1L, 2L, null, null), OwnContent.ids(new JsonArray().add(1).add("2").add("x").addNull()));
        boolean[] r = {true};
        OwnContent.owns(user(), "session", "teacher_id", Collections.singletonList(null), x -> r[0] = x);
        Assert.assertFalse(r[0]);
    }

    @Test
    public void rienAVerifierQuandAucunDossierNiDevoir() {
        boolean[] r = {false};
        OwnContent.owns(user(), "progression_folder", "teacher_id", OwnContent.folder(new JsonObject().putNull("parent_id"), "parent_id"), x -> r[0] = x);
        Assert.assertTrue(r[0]);
        Assert.assertEquals(Collections.singletonList(3L), OwnContent.folder(new JsonObject().put("parent_id", 3), "parent_id"));
    }

    @Test
    public void lAuteurEstCeluiDeLaSession() {
        JsonObject p = OwnContent.attributedTo(user(), new JsonObject().put("owner_id", "autre").put("progression_homeworks",
                new JsonArray().add(new JsonObject().put("id", 7).put("owner_id", "autre")).add(new JsonObject().putNull("id"))));
        Assert.assertEquals("U", p.getString("owner_id"));
        Assert.assertEquals("U", p.getJsonArray("progression_homeworks").getJsonObject(0).getString("owner_id"));
        Assert.assertEquals(Collections.singletonList(7L), OwnContent.homeworkIds(p));
    }

    @Test
    public void publierExigeLeDroitOuLeSuperAdministrateur() {
        HttpServerRequest request = Mockito.mock(HttpServerRequest.class);
        Mockito.when(request.getParam("id")).thenReturn("1");
        boolean[] r = {true};
        OwnContent.checkPublish(request, user(), WorkflowUtils.SESSION_PUBLISH, "session", x -> r[0] = x);
        Assert.assertFalse(r[0]);
        UserInfos admc = user();
        admc.setFunctions(Collections.singletonMap(DefaultFunctions.SUPER_ADMIN, new UserInfos.Function()));
        OwnContent.checkPublish(request, admc, WorkflowUtils.SESSION_PUBLISH, "session", x -> r[0] = x);
        Assert.assertTrue(r[0]);
    }
}
