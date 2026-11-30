package fr.openent.diary.controllers;

import fr.openent.diary.security.OwnContent;
import org.entcore.common.user.UserInfos;
import java.util.Collections;
import java.util.List;
import fr.openent.diary.core.constants.Actions;
import fr.openent.diary.security.workflow.SessionManage;
import fr.openent.diary.security.workflow.SessionRead;
import fr.openent.diary.services.ProgressionService;
import fr.openent.diary.services.impl.ProgessionServiceImpl;
import fr.wseduc.rs.Delete;
import fr.wseduc.rs.Get;
import fr.wseduc.rs.Post;
import fr.wseduc.rs.Put;
import fr.wseduc.security.ActionType;
import fr.wseduc.security.SecuredAction;
import fr.wseduc.webutils.Either;
import fr.wseduc.webutils.request.RequestUtils;
import io.vertx.core.Handler;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonObject;
import org.entcore.common.controller.ControllerHelper;
import org.entcore.common.http.filter.ResourceFilter;
import org.entcore.common.http.filter.Trace;
import org.entcore.common.http.response.DefaultResponseHandler;
import org.entcore.common.user.UserUtils;

import static fr.wseduc.webutils.http.response.DefaultResponseHandler.defaultResponseHandler;

public class ProgressionController extends ControllerHelper {

    ProgressionService progressionService;

    public ProgressionController(ProgessionServiceImpl diary) {
        this.progressionService = diary;
    }

    /** Exécute l'action si toutes ces lignes sont à l'usager, sinon refuse. */
    private void ifOwned(HttpServerRequest request, UserInfos user, String table, String ownerColumn, List<Long> ids, Runnable action) {
        OwnContent.owns(user, table, ownerColumn, ids, owned -> {
            if (owned) action.run();
            else unauthorized(request);
        });
    }

    @Get("/progressions/:ownerId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionRead.class)
    public void getProgressions(final HttpServerRequest request) {

        String ownerId = request.getParam("ownerId");

        progressionService.getProgressions(ownerId, DefaultResponseHandler.arrayResponseHandler(request));
    }

    @Get("/progression/:progressionId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionManage.class)
    public void getProgression(final HttpServerRequest request) {

        String progressionId = request.getParam("progressionId");

        UserUtils.getUserInfos(eb, request, user -> {
            Long id = OwnContent.parse(progressionId);
            Handler<Boolean> answer = owned -> {
                if (owned) progressionService.getProgression(progressionId, DefaultResponseHandler.arrayResponseHandler(request));
                else unauthorized(request);
            };
            if (id != null && user.isADMC()) answer.handle(true);
            else OwnContent.owns(user, "progression_session", "owner_id", Collections.singletonList(id), answer);
        });
    }

    @Delete("/progressions")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.DELETE_PROGRESSION)
    @ResourceFilter(SessionManage.class)
    public void deleteProgression(final HttpServerRequest request) {
        RequestUtils.bodyToJson(request, body -> UserUtils.getUserInfos(eb, request, user ->
                ifOwned(request, user, "progression_session", "owner_id", OwnContent.ids(body.getJsonArray("session_ids")), () ->
                        progressionService.deleteProgressions(body.put("owner_id", user.getUserId()), DefaultResponseHandler.arrayResponseHandler(request)))));
    }

    @Delete("/progression/folders")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.DELETE_PROGRESSION_FOLDER)
    @ResourceFilter(SessionManage.class)
    public void deleteProgressionFolders(final HttpServerRequest request) {
        RequestUtils.bodyToJson(request, body -> UserUtils.getUserInfos(eb, request, user ->
                ifOwned(request, user, "progression_folder", "teacher_id", OwnContent.ids(body.getJsonArray("folder_ids")), () ->
                        progressionService.deleteProgressionFolders(body.put("owner_id", user.getUserId()), DefaultResponseHandler.arrayResponseHandler(request)))));
    }


    @Post("/progression/create")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.CREATE_PROGRESSION)
    @ResourceFilter(SessionManage.class)
    public void createProgression(final HttpServerRequest request) {

        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, pathPrefix + "progression_session", new Handler<JsonObject>() {
            @Override
            public void handle(JsonObject received) {
                JsonObject progression = OwnContent.attributedTo(user, received);
                ifOwned(request, user, "progression_folder", "teacher_id", OwnContent.folder(progression, "progression_folder_id"), () -> {
                    if (progression.containsKey("progression_homeworks") && !progression.getJsonArray("progression_homeworks").isEmpty()) {
                        progressionService.createFullProgression(progression, defaultResponseHandler(request));
                    } else {
                        progressionService.createSessionProgression(progression, DefaultResponseHandler.arrayResponseHandler(request));
                    }
                });
            }

        }));
    }


    @Post("/progression/folder/create")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.CREATE_PROGRESSION_FOLDER)
    @ResourceFilter(SessionManage.class)
    public void createProgressionFolder(final HttpServerRequest request) {
        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, json -> {
            Handler<Either<String, JsonObject>> handler = defaultResponseHandler(request);
            ifOwned(request, user, "progression_folder", "teacher_id", OwnContent.folder(json, "parent_id"), () ->
                    progressionService.createFolder(request, json, user, handler));
        }));
    }

    @Put("/progression/folder/update/:progressionId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.UPDATE_PROGRESSION_FOLDER)
    @ResourceFilter(SessionManage.class)
    public void updateProgressionFolder(final HttpServerRequest request) {
        String progressionId = request.getParam("progressionId");
        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, json -> {
            // Le service ne modifie qu'un dossier de l'usager ; reste à vérifier celui où il le range.
            ifOwned(request, user, "progression_folder", "teacher_id", OwnContent.folder(json, "parent_id"), () ->
                    progressionService.updateProgressionFolder(json, progressionId, user, DefaultResponseHandler.defaultResponseHandler(request)));
        }));

    }


    @Delete("/progression/homework/:progressionHomeworkId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.DELETE_PROGRESSION)
    @ResourceFilter(SessionManage.class)
    public void deleteProgressionHomework(final HttpServerRequest request) {

        String progressionHomeworkId = request.getParam("progressionHomeworkId");

        UserUtils.getUserInfos(eb, request, user -> {
            Long id = OwnContent.parse(progressionHomeworkId);
            if (id == null) {
                unauthorized(request);
                return;
            }
            OwnContent.ownsHomework(user, id, owned -> {
                if (owned) progressionService.deleteHomeworkProgression(progressionHomeworkId, DefaultResponseHandler.arrayResponseHandler(request));
                else unauthorized(request);
            });
        });
    }


    @Put("/progression/update/:progressionId")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @Trace(value = Actions.UPDATE_PROGRESSION)
    @ResourceFilter(SessionManage.class)
    public void updateProgressions(final HttpServerRequest request) {
        String folderId = request.getParam("progressionId");

        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, pathPrefix + "progression_session", new Handler<JsonObject>() {
            @Override
            public void handle(JsonObject progression) {
                OwnContent.attributedTo(user, progression);
                Long id = OwnContent.parse(folderId);
                ifOwned(request, user, "progression_session", "owner_id", Collections.singletonList(id), () ->
                        ifOwned(request, user, "progression_folder", "teacher_id", OwnContent.folder(progression, "progression_folder_id"), () ->
                                OwnContent.homeworksOf(id, OwnContent.homeworkIds(progression), owned -> {
                                    if (owned) progressionService.updateProgressions(progression, folderId, DefaultResponseHandler.defaultResponseHandler(request));
                                    else unauthorized(request);
                                })));
            }

        }));

    }

    //TODO CHECK IF STILL CALLED
    @Put("/progression/to/session/:idProgression/:idSession")
    @SecuredAction(value = "", type = ActionType.RESOURCE)
    @ResourceFilter(SessionManage.class)
    public void progressionToSession(final HttpServerRequest request) {
        String idProgression = request.getParam("idProgression");

        String idSession = request.getParam("idSession");
        UserUtils.getUserInfos(eb, request, user -> RequestUtils.bodyToJson(request, pathPrefix + "progression_session", new Handler<JsonObject>() {
            @Override
            public void handle(JsonObject progression) {
                // Le filtre SessionManage ne connaît pas :idSession : la séance et la progression sont vérifiées ici.
                OwnContent.attributedTo(user, progression);
                ifOwned(request, user, "progression_session", "owner_id", Collections.singletonList(OwnContent.parse(idProgression)), () ->
                        ifOwned(request, user, "session", "teacher_id", Collections.singletonList(OwnContent.parse(idSession)), () ->
                                progressionService.progressionToSession(progression, idProgression, idSession, DefaultResponseHandler.defaultResponseHandler(request))));
            }

        }));

    }

}


