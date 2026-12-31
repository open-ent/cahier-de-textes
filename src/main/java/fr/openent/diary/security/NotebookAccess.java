package fr.openent.diary.security;

import org.entcore.common.neo4j.Neo4j;
import org.entcore.common.neo4j.Neo4jResult;
import java.util.ArrayList;
import fr.openent.diary.Diary;
import fr.openent.diary.services.InspectorService;
import fr.wseduc.webutils.Either;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.entcore.common.sql.Sql;
import org.entcore.common.sql.SqlResult;
import org.entcore.common.user.DefaultFunctions;
import org.entcore.common.user.UserInfos;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Enseignants dont un usager peut lister, lire et viser les cahiers dans un établissement :
 * <ul>
 *   <li>personnel habilité inspecteur dans l'établissement : les seuls enseignants de ses habilitations ;</li>
 *   <li>super-administrateur, administrateur local de l'établissement, usager rattaché : tous ;</li>
 *   <li>tout autre usager : les enseignants pour lesquels il est habilité, et lui-même.</li>
 * </ul>
 * Ex. : inspectrice rattachée au rectorat, habilitée pour T1 au collège S → T1 en S, aucun enseignant au lycée L.
 */
public final class NotebookAccess {

    private NotebookAccess() {
    }

    /** Sans habilitation, l'usager voit-il tout l'établissement ? */
    static boolean belongsTo(UserInfos user, String structureId) {
        if (user.isADMC()) return true;
        if (structureId == null) return false;
        return (user.getStructures() != null && user.getStructures().contains(structureId)) || isLocalAdmin(user, structureId);
    }

    /** Administrateur local de cet établissement ? Ex. directrice qui enseigne, administratrice de l'école S → vrai en S seulement. */
    public static boolean isLocalAdmin(UserInfos user, String structureId) {
        if (structureId == null) return false;
        UserInfos.Function adml = user.getFunctions() == null ? null : user.getFunctions().get(DefaultFunctions.ADMIN_LOCAL);
        return adml != null && adml.getScope() != null && adml.getScope().contains(structureId);
    }

    /** @return les enseignants autorisés, ou {@code null} si l'accès n'est pas restreint. */
    public static Set<String> allowedTeachers(UserInfos user, String structureId, Set<String> habilitated) {
        if (user == null) return Collections.emptySet();
        boolean habilitatedHere = habilitated != null && !habilitated.isEmpty();
        boolean inspector = WorkflowUtils.PROFILE_PERSONNEL.equals(user.getType()) && habilitatedHere;
        if (!inspector && belongsTo(user, structureId)) return null;
        Set<String> allowed = new HashSet<>();
        if (habilitatedHere) allowed.addAll(habilitated);
        allowed.add(user.getUserId());
        return allowed;
    }

    /** Règle évaluée pour plusieurs établissements : {@code structure_id → enseignants autorisés (null = tous)}. */
    public static void resolve(InspectorService service, UserInfos user, List<String> structureIds,
                               Handler<Either<String, Map<String, Set<String>>>> handler) {
        if (user == null) {
            handler.handle(new Either.Left<>("unauthorized"));
            return;
        }
        service.getInspectorTeachers(user.getUserId(), structureIds, result -> {
            if (result.isLeft()) {
                handler.handle(new Either.Left<>(result.left().getValue()));
                return;
            }
            Map<String, Set<String>> habilitations = habilitationsByStructure(result.right().getValue());
            Map<String, Set<String>> allowed = new HashMap<>();
            for (String id : structureIds) allowed.put(id, allowedTeachers(user, id, habilitations.get(id)));
            handler.handle(new Either.Right<>(allowed));
        });
    }

    /** Règle évaluée pour un établissement ; la valeur {@code null} signifie « tous les enseignants ». */
    public static void resolve(InspectorService service, UserInfos user, String structureId,
                               Handler<Either<String, Set<String>>> handler) {
        List<String> ids = structureId == null ? Collections.emptyList() : Collections.singletonList(structureId);
        resolve(service, user, ids, result -> {
            if (result.isLeft()) handler.handle(new Either.Left<>(result.left().getValue()));
            else if (structureId == null) handler.handle(new Either.Right<>(allowedTeachers(user, null, null)));
            else handler.handle(new Either.Right<>(result.right().getValue().get(structureId)));
        });
    }

    /** Contenu (séance ou devoir) d'un enseignant, lisible avec ces enseignants autorisés ({@code null} = tous) ? */
    static boolean readable(JsonObject content, Set<String> allowed) {
        return allowed == null || allowed.contains(content.getString("teacher_id"));
    }

    /**
     * L'usager peut-il lire cette séance ? Même règle que les cahiers ; un élève ou un parent, seulement si elle est
     * publiée ou porte un devoir publié (comme leurs listes). Séance inconnue : non, pour ne pas révéler par la
     * réponse quels identifiants existent.
     */
    public static void checkSession(InspectorService service, UserInfos user, long sessionId, Handler<Boolean> handler) {
        checkContent(service, user, "SELECT s.structure_id, s.teacher_id, (s.is_published OR EXISTS (SELECT 1 FROM "
                + Diary.DIARY_SCHEMA + ".homework h WHERE h.session_id = s.id AND h.is_published)) AS visible FROM "
                + Diary.DIARY_SCHEMA + ".session s WHERE s.id = ?", sessionId, handler);
    }

    /** L'usager peut-il lire ce devoir ? Ex. : devoir non publié → oui pour l'enseignant, non pour l'élève. */
    public static void checkHomework(InspectorService service, UserInfos user, long homeworkId, Handler<Boolean> handler) {
        checkContent(service, user, "SELECT structure_id, teacher_id, is_published AS visible FROM "
                + Diary.DIARY_SCHEMA + ".homework WHERE id = ?", homeworkId, handler);
    }

    private static void checkContent(InspectorService service, UserInfos user, String query, long id, Handler<Boolean> handler) {
        if (user == null) {
            handler.handle(false);
            return;
        }
        Sql.getInstance().prepared(query, new JsonArray().add(id), SqlResult.validResultHandler(found -> {
            if (found.isLeft() || found.right().getValue().isEmpty()) {
                handler.handle(false);
                return;
            }
            JsonObject content = found.right().getValue().getJsonObject(0);
            if (WorkflowUtils.isStudentOrRelative(user) && !Boolean.TRUE.equals(content.getBoolean("visible"))) {
                handler.handle(false);
                return;
            }
            resolve(service, user, content.getString("structure_id"),
                    access -> handler.handle(access.isRight() && readable(content, access.right().getValue())));
        }));
    }

    /** Devoirs d'une séance, sans les brouillons. Ex. : [{publié}, {brouillon}] → [{publié}]. */
    public static JsonArray publishedOnly(JsonArray homeworks) {
        JsonArray kept = new JsonArray();
        for (int i = 0; homeworks != null && i < homeworks.size(); i++) {
            JsonObject homework = homeworks.getJsonObject(i);
            if (homework != null && Boolean.TRUE.equals(homework.getBoolean("is_published"))) kept.add(homework);
        }
        return kept;
    }

    /** Lignes (séances, devoirs) que l'usager peut lire, établissement par établissement. */
    public static Handler<Either<String, JsonArray>> filtered(InspectorService service, UserInfos user, Handler<Either<String, JsonArray>> handler) {
        return result -> {
            if (result.isLeft() || result.right().getValue().isEmpty()) {
                handler.handle(result);
                return;
            }
            JsonArray rows = result.right().getValue();
            Set<String> structureIds = new HashSet<>();
            for (int i = 0; i < rows.size(); i++) structureIds.add(rows.getJsonObject(i).getString("structure_id"));
            structureIds.remove(null);
            resolve(service, user, new ArrayList<>(structureIds), access -> handler.handle(access.isLeft()
                    ? new Either.Left<>(access.left().getValue())
                    : new Either.Right<>(keepReadable(rows, access.right().getValue()))));
        };
    }

    /** Une ligne sans établissement connu n'est jamais gardée. */
    static JsonArray keepReadable(JsonArray rows, Map<String, Set<String>> allowed) {
        JsonArray kept = new JsonArray();
        for (int i = 0; i < rows.size(); i++) {
            JsonObject row = rows.getJsonObject(i);
            String structureId = row.getString("structure_id");
            if (allowed.containsKey(structureId) && readable(row, allowed.get(structureId))) kept.add(row);
        }
        return kept;
    }

    /** L'usager est-il cet élève, ou l'un de ses responsables ? */
    public static void isSelfOrParent(UserInfos user, String childId, Handler<Boolean> handler) {
        if (user == null || childId == null) {
            handler.handle(false);
        } else if (childId.equals(user.getUserId())) {
            handler.handle(true);
        } else if (!WorkflowUtils.PROFILE_RELATIVE.equals(user.getType())) {
            handler.handle(false);
        } else {
            Neo4j.getInstance().execute("MATCH (:User {id: $parentId})<-[:RELATED]-(c:User {id: $childId}) RETURN count(c) AS n",
                    new JsonObject().put("parentId", user.getUserId()).put("childId", childId),
                    Neo4jResult.validUniqueResultHandler(r -> handler.handle(r.isRight() && r.right().getValue().getInteger("n", 0) > 0)));
        }
    }

    /**
     * Données d'un élève : les siennes ou celles de son enfant, sans filtre ; un élève ou parent tiers, refusé ; un
     * personnel ou enseignant, filtrées par établissement. {@code handler} reçoit le filtre à appliquer, ou null.
     */
    public static void forChild(InspectorService service, UserInfos user, String childId, Handler<Either<String, JsonArray>> response,
                                Handler<Handler<Either<String, JsonArray>>> handler) {
        isSelfOrParent(user, childId, own -> {
            if (own) handler.handle(response);
            else if (user == null || WorkflowUtils.isStudentOrRelative(user)) handler.handle(null);
            else handler.handle(filtered(service, user, response));
        });
    }

    /** Archives et recherche : sans enseignant à comparer, seul l'établissement peut être contrôlé. */
    public static boolean belongsToStructure(UserInfos user, String structureId) {
        return user != null && belongsTo(user, structureId);
    }

    /** Ex. : lignes [{S, T1}, {S, T2}] → {S: [T1, T2]}. */
    public static Map<String, Set<String>> habilitationsByStructure(JsonArray rows) {
        Map<String, Set<String>> map = new HashMap<>();
        if (rows == null) return map;
        for (int i = 0; i < rows.size(); i++) {
            map.computeIfAbsent(rows.getJsonObject(i).getString("structure_id"), k -> new HashSet<>())
                    .add(rows.getJsonObject(i).getString("teacher_id"));
        }
        return map;
    }
}
