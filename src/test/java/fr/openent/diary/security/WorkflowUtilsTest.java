package fr.openent.diary.security;

import org.entcore.common.user.UserInfos;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Élèves et parents n'écrivent pas, quel que soit le droit porté par leur session. */
public class WorkflowUtilsTest {

    private static final List<String> WRITES = Arrays.asList(WorkflowUtils.SESSION_MANAGE, WorkflowUtils.SESSION_PUBLISH,
            WorkflowUtils.HOMEWORK_MANAGE, WorkflowUtils.HOMEWORK_PUBLISH, WorkflowUtils.VIESCO_SETTING_INIT_DATA,
            WorkflowUtils.VIESCO_SETTING_HOMEWORK_AND_SESSION_TYPE_MANAGE, WorkflowUtils.ADMIN_VISA_MANAGE,
            WorkflowUtils.ADMIN_VISA_MASS_MANAGE);
    private static final List<String> READS = Arrays.asList(WorkflowUtils.VIEW, WorkflowUtils.SESSION_READ,
            WorkflowUtils.HOMEWORK_READ, WorkflowUtils.HOMEWORK_SET_PROGRESS, WorkflowUtils.ACCESS_CHILD_DATA);

    private UserInfos user(String type, List<String> rights) {
        UserInfos u = new UserInfos();
        u.setType(type);
        u.setAuthorizedActions(rights.stream().map(r -> {
            UserInfos.Action a = new UserInfos.Action();
            a.setDisplayName(r);
            return a;
        }).collect(Collectors.toList()));
        return u;
    }

    @Test
    public void elevesEtParentsNEcriventPas() {
        for (String type : Arrays.asList("Student", "Relative"))
            for (String right : WRITES) Assert.assertFalse(type + " " + right, WorkflowUtils.hasRight(user(type, WRITES), right));
    }

    @Test
    public void elevesEtParentsGardentLaLectureEtLaCaseFait() {
        for (String type : Arrays.asList("Student", "Relative"))
            for (String right : READS) Assert.assertTrue(type + " " + right, WorkflowUtils.hasRight(user(type, READS), right));
    }

    @Test
    public void lesAutresProfilsSuiventLeursDroits() {
        for (String type : Arrays.asList("Teacher", "Personnel", "Guest")) {
            for (String right : WRITES) Assert.assertTrue(type + " " + right, WorkflowUtils.hasRight(user(type, WRITES), right));
            Assert.assertFalse(WorkflowUtils.hasRight(user(type, READS), WorkflowUtils.SESSION_MANAGE));
        }
    }
}
