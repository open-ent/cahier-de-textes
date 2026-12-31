package fr.openent.diary.controllers;

import fr.openent.diary.helper.SessionControlCsv;
import fr.openent.diary.models.SessionControlRequest;
import fr.openent.diary.security.NotebookAccess;
import fr.openent.diary.security.WorkflowUtils;
import fr.openent.diary.security.workflow.AdminVisaRead;
import fr.openent.diary.services.InspectorService;
import fr.openent.diary.services.SessionControlService;
import fr.wseduc.rs.ApiDoc;
import fr.wseduc.rs.Get;
import fr.wseduc.security.ActionType;
import fr.wseduc.security.SecuredAction;
import fr.wseduc.webutils.I18n;
import io.vertx.core.Handler;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonObject;
import org.entcore.common.controller.ControllerHelper;
import org.entcore.common.http.filter.ResourceFilter;
import org.entcore.common.user.UserInfos;
import org.entcore.common.user.UserUtils;

import java.util.Collections;
import java.util.Set;

/** Contrôle de la saisie du cahier de textes par cours, réservé au droit de lecture des visas. */
public class SessionControlController extends ControllerHelper {

    private final SessionControlService controlService;
    private final InspectorService inspectorService;

    public SessionControlController(SessionControlService controlService, InspectorService inspectorService) {
        this.controlService = controlService;
        this.inspectorService = inspectorService;
    }

    @Get("/structures/:structureId/sessions/control")
    @ApiDoc("Timetable courses with or without a diary session, and entry rate by teacher and class")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AdminVisaRead.class)
    public void getControl(final HttpServerRequest request) {
        control(request, Boolean.parseBoolean(request.getParam("detail")), result -> renderJson(request, result));
    }

    @Get("/structures/:structureId/sessions/control/export")
    @ApiDoc("CSV export of the diary entry control")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AdminVisaRead.class)
    public void exportControl(final HttpServerRequest request) {
        String content = request.getParam("content") == null ? SessionControlCsv.COURSES : request.getParam("content");
        if (!SessionControlCsv.CONTENTS.contains(content)) {
            badRequest(request, "diary.control.error.content");
            return;
        }
        control(request, SessionControlCsv.COURSES.equals(content), result -> {
            String host = getHost(request);
            String language = I18n.acceptLanguage(request);
            String csv = SessionControlCsv.render(result, content, key -> I18n.getInstance().translate(key, host, language));
            request.response()
                    .putHeader("Content-Type", "text/csv; charset=utf-8")
                    .putHeader("Content-Disposition", String.format("attachment; filename=controle-saisie-%s-%s.csv",
                            result.getString("startDate"), result.getString("endDate")))
                    .end(csv);
        });
    }

    private void control(HttpServerRequest request, boolean detail, Handler<JsonObject> handler) {
        SessionControlRequest params;
        try {
            params = new SessionControlRequest(request.getParam("structureId"), request.getParam("startDate"), request.getParam("endDate"),
                    request.params().getAll("teacherId"), request.params().getAll("audienceId"));
        } catch (IllegalArgumentException e) {
            badRequest(request, e.getMessage());
            return;
        }
        UserUtils.getUserInfos(eb, request, user -> NotebookAccess.resolve(inspectorService, user, params.structureId, access -> {
            if (access.isLeft()) {
                renderError(request);
                return;
            }
            Set<String> teachers = controllableTeachers(user, params.structureId, access.right().getValue());
            if (teachers != null && teachers.isEmpty()) {
                unauthorized(request);
                return;
            }
            controlService.control(params, teachers, detail).onSuccess(handler).onFailure(error -> {
                if (error instanceof IllegalArgumentException) {
                    badRequest(request, error.getMessage());
                } else {
                    log.error("[Diary@SessionControlController::control] " + error.getMessage(), error);
                    renderError(request);
                }
            });
        }));
    }

    /**
     * Enseignants contrôlables ; null = tous, vide = accès refusé.
     * Ex. chef d'établissement → null ; inspecteur habilité pour T1 → [T1] ; enseignant, même avec le droit de visa →
     * lui seul, sauf s'il est administrateur local de l'établissement (directeur d'école qui enseigne) → null ; personnel d'un autre établissement, sans habilitation → vide.
     *
     * @param allowed résultat de {@link NotebookAccess#resolve}
     */
    static Set<String> controllableTeachers(UserInfos user, String structureId, Set<String> allowed) {
        if (user == null || WorkflowUtils.isStudentOrRelative(user)) return Collections.emptySet();
        boolean member = NotebookAccess.belongsToStructure(user, structureId);
        if (WorkflowUtils.PROFILE_TEACHER.equals(user.getType()) && !user.isADMC() && !NotebookAccess.isLocalAdmin(user, structureId)) {
            return member ? Collections.singleton(user.getUserId()) : Collections.emptySet();
        }
        // Hors de l'établissement, NotebookAccess laisse à chacun ses propres cahiers : sans habilitation, rien à contrôler.
        if (!member && allowed != null && allowed.equals(Collections.singleton(user.getUserId()))) return Collections.emptySet();
        return allowed;
    }
}
