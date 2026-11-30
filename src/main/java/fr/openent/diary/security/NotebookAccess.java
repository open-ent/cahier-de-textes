package fr.openent.diary.security;

import fr.openent.diary.services.InspectorService;
import fr.wseduc.webutils.Either;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonArray;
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
        if (user.getStructures() != null && user.getStructures().contains(structureId)) return true;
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
