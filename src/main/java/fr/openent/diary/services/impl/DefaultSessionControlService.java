package fr.openent.diary.services.impl;

import fr.openent.diary.Diary;
import fr.openent.diary.eventbus.Viescolaire;
import fr.openent.diary.helper.FutureHelper;
import fr.openent.diary.models.Person.User;
import fr.openent.diary.models.SessionControl;
import fr.openent.diary.models.SessionControlRequest;
import fr.openent.diary.services.SessionControlService;
import fr.openent.diary.services.UserService;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.entcore.common.neo4j.Neo4j;
import org.entcore.common.neo4j.Neo4jResult;
import org.entcore.common.sql.Sql;
import org.entcore.common.sql.SqlResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DefaultSessionControlService implements SessionControlService {

    /** Fuseau des heures de l'emploi du temps, celui de DateUtils.getCurrentDate. */
    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    /** Une séance rattachée à un cours déplacé garde sa date : cherchée jusqu'à 31 jours autour de la période. */
    private static final int MOVED_COURSE_DAYS = 31;

    /**
     * Contenu réel d'une séance : texte, image ou document joint. La colonne is_empty n'est pas utilisée : l'écran
     * React l'enregistre toujours à faux, même sans contenu. Ex. « <p>&nbsp;</p> » → faux.
     */
    static final String HAS_CONTENT =
            "(regexp_replace(regexp_replace(COALESCE(s.description, ''), '<[^>]*>', '', 'g'), '&nbsp;|&#160;|[\\s\\u00A0\\u200B]+', '', 'g') <> ''" +
            " OR COALESCE(s.description, '') ~* '<(img|video|audio|iframe|embed|object|source|mathjax|svg)[\\s/>]'" +
            " OR COALESCE(s.resources, '[]'::jsonb) NOT IN ('[]'::jsonb, '{}'::jsonb, 'null'::jsonb))";

    private final UserService userService;

    public DefaultSessionControlService() {
        this(new DefaultUserService());
    }

    DefaultSessionControlService(UserService userService) {
        this.userService = userService;
    }

    @Override
    public Future<JsonObject> control(SessionControlRequest request, Set<String> allowedTeachers, boolean detail) {
        LocalDateTime now = LocalDateTime.now(ZONE);
        Set<String> teachers = teacherScope(request.teacherIds, allowedTeachers);

        return directory(request.structureId).compose(directory -> {
            List<String> groupNames = new ArrayList<>();
            for (String id : request.audienceIds) {
                String name = directory.nameOf(id);
                if (name == null) return Future.failedFuture(new IllegalArgumentException("diary.control.error.audience"));
                groupNames.add(name);
            }
            return courses(request, teachers, groupNames, now.toLocalDate()).compose(courses ->
                    sessions(request, courses).compose(sessions -> {
                        SessionControl control = SessionControl.compute(courses, sessions, directory, request.audienceIds, now);
                        return names(control.teacherIds()).map(names -> control.toJson(names, teachers, detail)
                                .put("startDate", request.start.toString())
                                .put("endDate", request.end.toString()));
                    }));
        });
    }

    /**
     * Enseignants à contrôler ; null = tous. Ex. l'enseignant T1 demande T2 → ensemble vide, donc aucun cours ;
     * la direction demande T2 → [T2].
     */
    static Set<String> teacherScope(Collection<String> requested, Set<String> allowed) {
        if (requested.isEmpty()) return allowed;
        Set<String> scope = new LinkedHashSet<>(requested);
        if (allowed != null) scope.retainAll(allowed);
        return scope;
    }

    private Future<JsonArray> courses(SessionControlRequest request, Set<String> teachers, List<String> groupNames, LocalDate today) {
        // Aucun enseignant autorisé : ne pas interroger l'emploi du temps, qui lirait une liste vide comme « tous ».
        if ((teachers != null && teachers.isEmpty()) || request.start.isAfter(today)) return Future.succeededFuture(new JsonArray());
        LocalDate end = request.end.isAfter(today) ? today : request.end;
        Promise<JsonArray> promise = Promise.promise();
        Viescolaire.getInstance().getCourses(request.structureId, teachers == null ? new ArrayList<>() : new ArrayList<>(teachers),
                groupNames, request.start.toString(), end.toString(), promise);
        return promise.future();
    }

    private Future<JsonArray> sessions(SessionControlRequest request, JsonArray courses) {
        Set<String> teachers = new HashSet<>();
        for (int i = 0; i < courses.size(); i++) {
            Object ids = courses.getJsonObject(i).getValue("teacherIds");
            if (ids instanceof JsonArray) ((JsonArray) ids).forEach(id -> teachers.add((String) id));
        }
        teachers.remove(null);
        if (teachers.isEmpty()) return Future.succeededFuture(new JsonArray());

        JsonArray values = new JsonArray();
        String query = sessionsQuery(request, new ArrayList<>(teachers), values);
        Promise<JsonArray> promise = Promise.promise();
        Sql.getInstance().prepared(query, values, SqlResult.validResultHandler(FutureHelper.handlerEitherPromise(promise)));
        return promise.future();
    }

    /** Séances archivées comprises : une période de l'an passé reste contrôlable. */
    static String sessionsQuery(SessionControlRequest request, List<String> teachers, JsonArray values) {
        values.add(request.structureId).add(request.structureId)
                .add(request.start.toString()).add(request.end.toString());
        teachers.forEach(values::add);
        values.add(request.start.minusDays(MOVED_COURSE_DAYS).toString()).add(request.end.plusDays(MOVED_COURSE_DAYS).toString());
        return "SELECT s.id, s.teacher_id, s.audience_id, s.course_id, s.is_published," +
                " to_char(s.date, 'YYYY-MM-DD') AS date, to_char(s.start_time, 'HH24:MI:SS') AS start_time," +
                " to_char(s.end_time, 'HH24:MI:SS') AS end_time, " + HAS_CONTENT + " AS has_content," +
                " s.id IN (SELECT h.session_id FROM " + Diary.DIARY_SCHEMA + ".homework h" +
                " WHERE h.structure_id = ? AND h.session_id IS NOT NULL) AS with_homework" +
                " FROM " + Diary.DIARY_SCHEMA + ".session s WHERE s.structure_id = ?" +
                " AND ((s.date BETWEEN to_date(?, 'YYYY-MM-DD') AND to_date(?, 'YYYY-MM-DD') AND s.teacher_id IN " + Sql.listPrepared(teachers) + ")" +
                " OR (s.course_id IS NOT NULL AND s.date BETWEEN to_date(?, 'YYYY-MM-DD') AND to_date(?, 'YYYY-MM-DD')))" +
                " ORDER BY s.id";
    }

    private Future<SessionControl.Directory> directory(String structureId) {
        // Ancrée sur l'établissement, comme DefaultSearchService : ArcadeDB suit le motif dans l'ordre écrit.
        String query = "MATCH (s:Structure {id: $structureId})<-[:BELONGS]-(c:Class) " +
                "RETURN DISTINCT c.id as id, c.name as name, 'CLASS' as type " +
                "UNION " +
                "MATCH (s:Structure {id: $structureId})<-[:BELONGS|:DEPENDS]-(g) " +
                "WHERE (g:FunctionalGroup OR g:ManualGroup) " +
                "RETURN DISTINCT g.id as id, g.name as name, 'GROUP' as type";
        Promise<JsonArray> promise = Promise.promise();
        Neo4j.getInstance().execute(query, new JsonObject().put("structureId", structureId),
                Neo4jResult.validResultHandler(FutureHelper.handlerEitherPromise(promise)));
        return promise.future().map(SessionControl.Directory::new);
    }

    private Future<Map<String, String>> names(Set<String> teacherIds) {
        if (teacherIds.isEmpty()) return Future.succeededFuture(new HashMap<>());
        Promise<List<User>> promise = Promise.promise();
        userService.getTeachers(new JsonArray(new ArrayList<>(teacherIds)), promise);
        return promise.future().map(users -> {
            Map<String, String> names = new HashMap<>();
            users.forEach(user -> {
                JsonObject json = user.toJSON();
                if (json.getString("displayName") != null) names.put(json.getString("id"), json.getString("displayName"));
            });
            return names;
        });
    }
}
