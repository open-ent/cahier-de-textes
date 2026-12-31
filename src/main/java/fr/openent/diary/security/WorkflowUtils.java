package fr.openent.diary.security;

import org.entcore.common.user.UserInfos;

import java.util.List;

public final class WorkflowUtils {

    public static final String VIEW = "view";
    public static final String CHILDREN_READ = "children.red";

    public static final String ADMIN_ACCESS = "administrator.read";
    public static final String ADMIN_VISA_MANAGE = "administrator.visa.manage";
    public static final String ADMIN_VISA_READ = "administrator.visa.read";
    // Droit distinct du visa unitaire (ADMIN_VISA_MANAGE) : jamais accordé par défaut, doit être
    // attribué explicitement — sans lui, la sélection "tout le résultat du filtre" reste masquée
    // et POST /visas/mass reste inaccessible même à un titulaire de ADMIN_VISA_MANAGE.
    public static final String ADMIN_VISA_MASS_MANAGE = "administrator.visa.mass.manage";

    public static final String SESSION_READ = "session.read";
    public static final String SESSION_MANAGE = "session.manage";
    public static final String SESSION_PUBLISH = "session.publish";

    public static final String HOMEWORK_READ = "homework.read";
    public static final String HOMEWORK_MANAGE = "homework.manage";
    public static final String HOMEWORK_PUBLISH = "homework.publish";
    public static final String HOMEWORK_SET_PROGRESS = "homework.set.progress";

    public static final String NOTEBOOK_ARCHIVE_READ ="notebook.archive.read";
    public static final String NOTEBOOK_ARCHIVE_SEARCH_TEACHERS = "notebook.archive.search.teachers";

    public static final String VIESCO_SETTING_INIT_DATA = "viesco.setting.initalisation.data";
    public static final String VIESCO_SETTING_HOMEWORK_AND_SESSION_TYPE_READ = "viesco.setting.homework.and.session.type.read";
    public static final String VIESCO_SETTING_HOMEWORK_AND_SESSION_TYPE_MANAGE = "viesco.setting.homework.and.session.type.manage";

    public static final String VIEW_CALENDAR = "view.calendar";
    public static final String VIEW_LIST = "view.list";

    public static final String ACCESS_OWN_DATA = "access.own.data";
    public static final String ACCESS_EXTERNAL_DATA = "access.external.data";
    public static final String ACCESS_CHILD_DATA = "access.child.data";

    public static final String DIARY_SEARCH = "diary.search";

    private WorkflowUtils() {
        throw new IllegalAccessError("Utility class");
    }

    /** Profils tels que la session serveur les porte (l'API userinfo, elle, les traduit : ELEVE, PERSRELELEVE…). */
    public static final String PROFILE_STUDENT = "Student";
    public static final String PROFILE_RELATIVE = "Relative";
    public static final String PROFILE_TEACHER = "Teacher";
    public static final String PROFILE_PERSONNEL = "Personnel";

    /**
     * Droits refusés aux élèves et aux parents : écriture, et consultations réservées aux adultes de l'établissement
     * (autres enseignants, cahiers, archives, recherche). La case « fait » (homework.set.progress) n'en est pas.
     */
    private static final java.util.Set<String> STAFF_RIGHTS = new java.util.HashSet<>(java.util.Arrays.asList(
            SESSION_MANAGE, SESSION_PUBLISH, HOMEWORK_MANAGE, HOMEWORK_PUBLISH,
            VIESCO_SETTING_HOMEWORK_AND_SESSION_TYPE_MANAGE, VIESCO_SETTING_INIT_DATA,
            ADMIN_VISA_MANAGE, ADMIN_VISA_MASS_MANAGE, ADMIN_VISA_READ, ADMIN_ACCESS, ACCESS_EXTERNAL_DATA, DIARY_SEARCH,
            NOTEBOOK_ARCHIVE_READ, NOTEBOOK_ARCHIVE_SEARCH_TEACHERS));

    public static boolean isStudentOrRelative(UserInfos user) {
        return PROFILE_STUDENT.equals(user.getType()) || PROFILE_RELATIVE.equals(user.getType());
    }

    /**
     * Ex. : un élève dont la session porte « session.manage » (accès initialisés trop largement) → false ; le même
     * droit chez un enseignant → true.
     */
    public static boolean hasRight (UserInfos user, String action) {
        if (STAFF_RIGHTS.contains(action) && isStudentOrRelative(user)) return false;
        List<UserInfos.Action> actions = user.getAuthorizedActions();
        for (UserInfos.Action userAction : actions) {
            if (action.equals(userAction.getDisplayName())) {
                return true;
            }
        }
        return false;
    }

}