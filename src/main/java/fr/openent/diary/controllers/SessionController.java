package fr.openent.diary.controllers;

import fr.wseduc.webutils.Either;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonObject;
import org.entcore.common.user.UserInfos;
import fr.openent.diary.security.NotebookAccess;
import fr.openent.diary.services.InspectorService;
import fr.openent.diary.services.impl.InspectorServiceImpl;
import fr.openent.diary.core.constants.Actions;
import fr.openent.diary.security.WorkflowUtils;
import fr.openent.diary.security.workflow.*;
import fr.openent.diary.services.ExportPDFService;
import fr.openent.diary.services.SessionService;
import fr.openent.diary.services.impl.DiaryRbsBridgeService;
import fr.openent.diary.services.impl.ExportPDFServiceImpl;
import fr.wseduc.rs.Delete;
import fr.wseduc.rs.Get;
import fr.wseduc.rs.Post;
import fr.wseduc.rs.Put;
import fr.wseduc.security.ActionType;
import fr.wseduc.security.SecuredAction;
import fr.wseduc.webutils.request.RequestUtils;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonArray;
import org.entcore.common.controller.ControllerHelper;
import org.entcore.common.events.EventStore;
import org.entcore.common.http.filter.ResourceFilter;
import org.entcore.common.http.filter.Trace;
import org.entcore.common.http.response.DefaultResponseHandler;
import org.entcore.common.user.UserUtils;

import java.util.Arrays;
import java.util.List;

public class SessionController extends ControllerHelper {

    private SessionService sessionService;
    private final InspectorService inspectorService = new InspectorServiceImpl();
    private ExportPDFService exportPDFService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
        this.exportPDFService = new ExportPDFServiceImpl(eb, vertx, null, config);
    }

    @SecuredAction(value = WorkflowUtils.SESSION_READ, type = ActionType.WORKFLOW)
    public void workflow1(final HttpServerRequest request) {
    }

    @SecuredAction(value = WorkflowUtils.SESSION_MANAGE, type = ActionType.WORKFLOW)
    public void workflow2(final HttpServerRequest request) {
    }

    @SecuredAction(value = WorkflowUtils.SESSION_PUBLISH, type = ActionType.WORKFLOW)
    public void workflow3(final HttpServerRequest request) {
    }

    @Get("/sessions/own/:startDate/:endDate/:structureId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AccessOwnData.class)
    public void getOwnSessions(final HttpServerRequest request) {
        UserUtils.getUserInfos(eb, request, user -> {

            String startDate = request.getParam("startDate");
            String endDate = request.getParam("endDate");
            String structureId = request.getParam("structureId");
            List<String> audienceIds = request.params().getAll("audienceId");
            String subjectId = request.getParam("subjectId");

            sessionService.getOwnSessions(structureId, startDate, endDate, audienceIds, subjectId, user,
                    ownFilter(inspectorService, user, DefaultResponseHandler.arrayResponseHandler(request)));
        });
    }

    /** Un élève ne reçoit que ses classes ; un enseignant peut demander un collègue, donc filtré. */
    static Handler<Either<String, JsonArray>> ownFilter(InspectorService service, UserInfos user, Handler<Either<String, JsonArray>> response) {
        return WorkflowUtils.PROFILE_STUDENT.equals(user.getType()) ? response : NotebookAccess.filtered(service, user, response);
    }


    @Get("/sessions/external/:startDate/:endDate")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AccessExternalData.class)
    public void getExternalSessions(final HttpServerRequest request) {
        String startDate = request.getParam("startDate");
        String endDate = request.getParam("endDate");
        List<String> audienceIds = request.params().getAll("audienceId");
        String teacherId = request.getParam("teacherId");
        String subjectId = request.getParam("subjectId");

        UserUtils.getUserInfos(eb, request, user -> sessionService.getExternalSessions(startDate, endDate, teacherId, audienceIds, subjectId,
                NotebookAccess.filtered(inspectorService, user, DefaultResponseHandler.arrayResponseHandler(request))));
    }

    @Get("/sessions/child/:startDate/:endDate/:childId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AccessChildData.class)
    public void getChildSessions(final HttpServerRequest request) {
        String structureId = request.getParam("structureId");
        String startDate = request.getParam("startDate");
        String endDate = request.getParam("endDate");
        String childId = request.getParam("childId");
        List<String> listSubjectId = request.getParam("subjectId") != null ? Arrays.asList(request.getParam("subjectId").split("\\s*,\\s*")) : null;

        UserUtils.getUserInfos(eb, request, user -> NotebookAccess.forChild(inspectorService, user, childId,
                DefaultResponseHandler.arrayResponseHandler(request), response -> {
                    if (response == null) {
                        unauthorized(request);
                        return;
                    }
                    sessionService.getChildSessions(structureId, startDate, endDate, childId, listSubjectId, response);
                }));
    }


    @Get("/sessions/visa/:startDate/:endDate")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(AdminAccess.class)
    public void getSessionsWithVisaField(final HttpServerRequest request) {
        String startDate = request.getParam("startDate");
        String endDate = request.getParam("endDate");
        Boolean vised = request.getParam("vised") != null && Boolean.parseBoolean(request.getParam("vised"));
        Boolean notVised = request.getParam("notVised") != null && Boolean.parseBoolean(request.getParam("notVised"));
        Boolean published = request.getParam("published") != null && Boolean.parseBoolean(request.getParam("published"));
        Boolean notPublished = request.getParam("notPublished") != null && Boolean.parseBoolean(request.getParam("notPublished"));

        List<String> listTeacherId = request.getParam("teachersId") != null ? Arrays.asList(request.getParam("teachersId").split("\\s*,\\s*")) : null;
        List<String> listAudienceId = request.getParam("audienceId") != null ? Arrays.asList(request.getParam("audienceId").split("\\s*,\\s*")) : null;
        String StructureId = request.getParam("structureId") != null ? request.getParam("structureId") : null;
        UserUtils.getUserInfos(eb, request, user -> sessionService.getSessionsAndHomeworksWithVisas(StructureId, startDate, endDate, null, listAudienceId,
                listTeacherId, null, published, notPublished, vised, notVised,
                NotebookAccess.filtered(inspectorService, user, DefaultResponseHandler.arrayResponseHandler(request))));
    }


    @Get("/session/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionRead.class)
    public void getSession(final HttpServerRequest request) {
        long sessionId = Long.parseLong(request.getParam("id"));
        UserUtils.getUserInfos(eb, request, user -> NotebookAccess.checkSession(inspectorService, user, sessionId, allowed -> {
            if (!allowed) {
                unauthorized(request);
                return;
            }
            sessionService.getSession(sessionId, result -> {
                if (result.isRight() && WorkflowUtils.isStudentOrRelative(user)) {
                    JsonObject session = result.right().getValue();
                    session.put("homeworks", NotebookAccess.publishedOnly(session.getJsonArray("homeworks")));
                    session.put("from_homeworks", NotebookAccess.publishedOnly(session.getJsonArray("from_homeworks")));
                }
                DefaultResponseHandler.defaultResponseHandler(request).handle(result);
            });
        }));
    }

    @Post("/session")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.CREATE_SESSION)
    @ResourceFilter(SessionManage.class)
    public void createSession(final HttpServerRequest request) {
        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, pathPrefix + "session", session -> {
            sessionService.createSession(session, user, result -> {
                // Uniquement pour une séance créée directement (course_id absent) — une séance
                // dérivée d'un cours EDT ne crée jamais sa propre réservation RBS (déjà créée
                // côté EDT), voir DiaryRbsBridgeService#createBookings. On attend le résultat
                // avant de répondre pour pouvoir signaler un conflit de créneau à l'enseignant
                // (sinon l'échec de réservation reste entièrement silencieux).
                if (result.isRight() && user != null) {
                    long sessionId = result.right().getValue().getLong("id");
                    DiaryRbsBridgeService.createBookings(eb, session, sessionId, user.getUserId())
                            .onComplete(ar -> {
                                JsonArray conflicts = ar.succeeded() ? ar.result() : new JsonArray();
                                if (!conflicts.isEmpty()) {
                                    result.right().getValue().put("rbsConflictResourceIds", conflicts);
                                }
                                DefaultResponseHandler.defaultResponseHandler(request).handle(result);
                            });
                } else {
                    DefaultResponseHandler.defaultResponseHandler(request).handle(result);
                }
            });
        }));
    }

    @Put("/session/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.UPDATE_SESSION)
    @ResourceFilter(SessionManage.class)
    public void updateSession(final HttpServerRequest request) {
        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, pathPrefix + "session", session -> {
            long sessionId = Long.parseLong(request.getParam("id"));
            // Récupère les anciennes rbs_booking_ids AVANT mise à jour : stratégie simple "tout
            // supprimer / tout recréer" (même choix que RbsBridgeService côté EDT), pas de diff fin.
            sessionService.getSession(sessionId, oldSessionResult -> {
                JsonArray oldBookingIds = oldSessionResult.isRight()
                        ? oldSessionResult.right().getValue().getJsonArray("rbs_booking_ids")
                        : null;

                sessionService.updateSession(sessionId, session, result -> {
                    if (result.isRight() && user != null) {
                        if (oldBookingIds != null && !oldBookingIds.isEmpty())
                            DiaryRbsBridgeService.deleteBookings(eb, oldBookingIds, user.getUserId());
                        DiaryRbsBridgeService.createBookings(eb, session, sessionId, user.getUserId())
                                .onComplete(ar -> {
                                    JsonArray conflicts = ar.succeeded() ? ar.result() : new JsonArray();
                                    if (!conflicts.isEmpty()) {
                                        result.right().getValue().put("rbsConflictResourceIds", conflicts);
                                    }
                                    DefaultResponseHandler.defaultResponseHandler(request).handle(result);
                                });
                    } else {
                        DefaultResponseHandler.defaultResponseHandler(request).handle(result);
                    }
                });
            });
        }));
    }

    @Delete("/session/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.DELETE_SESSION)
    @ResourceFilter(SessionManage.class)
    public void deleteSession(final HttpServerRequest request) {
        long sessionId = Long.parseLong(request.getParam("id"));
        UserUtils.getUserInfos(eb, request, user ->
            sessionService.getSession(sessionId, oldSessionResult -> {
                JsonArray bookingIds = oldSessionResult.isRight()
                        ? oldSessionResult.right().getValue().getJsonArray("rbs_booking_ids")
                        : null;

                sessionService.deleteSession(sessionId, result -> {
                    DefaultResponseHandler.defaultResponseHandler(request).handle(result);
                    if (result.isRight() && user != null && bookingIds != null && !bookingIds.isEmpty())
                        DiaryRbsBridgeService.deleteBookings(eb, bookingIds, user.getUserId());
                });
            })
        );
    }

    @Get("/structures/:id/rbs/resources")
    @SecuredAction(value = "", type = ActionType.AUTHENTICATED)
    public void getRbsResources(final HttpServerRequest request) {
        String structureId = request.getParam("id");
        DiaryRbsBridgeService.listResourcesForStructure(eb, structureId)
                .onSuccess(res -> renderJson(request, res))
                .onFailure(err -> renderError(request));
    }

    @Post("/session/publish/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionPublish.class)
    public void publishSession(final HttpServerRequest request) {
        long sessionId = Long.parseLong(request.getParam("id"));
        sessionService.publishSession(sessionId, DefaultResponseHandler.defaultResponseHandler(request));
    }

    @Post("/session/unpublish/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionPublish.class)
    public void unpublishSession(final HttpServerRequest request) {
        long sessionId = Long.parseLong(request.getParam("id"));
        sessionService.unpublishSession(sessionId, DefaultResponseHandler.defaultResponseHandler(request));
    }

    @Get("/session-types")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(ViescoSettingHomeworkSessionTypeRead.class)
    public void getSessionTypes(final HttpServerRequest request) {
        if (!request.params().contains("idStructure")) {
            badRequest(request);
            return;
        }
        final String structure_id = request.params().get("idStructure");
        sessionService.getSessionTypes(structure_id, DefaultResponseHandler.arrayResponseHandler(request));
    }

    @Post("/session-type")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(ViescoSettingHomeworkSessionTypeManage.class)
    public void createSessionType(final HttpServerRequest request) {
        RequestUtils.bodyToJson(request, sessionType -> {
            sessionService.createSessionType(sessionType, DefaultResponseHandler.defaultResponseHandler(request));
        });
    }

    @Put("/session-type/:id")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(ViescoSettingHomeworkSessionTypeManage.class)
    public void updateSessionType(final HttpServerRequest request) {
        RequestUtils.bodyToJson(request, sessionType -> {
            Integer sessionTypeId = Integer.parseInt(request.getParam("id"));
            sessionService.updateSessionType(sessionTypeId, sessionType, DefaultResponseHandler.defaultResponseHandler(request));
        });
    }

    @Delete("/session-type/:id/:structureId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(ViescoSettingHomeworkSessionTypeManage.class)
    public void deleteSessionType(final HttpServerRequest request) {
        Integer sessionTypeId = Integer.parseInt(request.getParam("id"));
        String structureId = request.getParam("structureId");
        sessionService.deleteSessionType(sessionTypeId, structureId, DefaultResponseHandler.defaultResponseHandler(request));
    }
}
