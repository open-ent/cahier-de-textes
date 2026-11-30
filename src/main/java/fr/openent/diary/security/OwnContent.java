package fr.openent.diary.security;

import fr.openent.diary.Diary;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.entcore.common.sql.Sql;
import org.entcore.common.sql.SqlResult;
import org.entcore.common.user.UserInfos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import io.vertx.core.http.HttpServerRequest;

/**
 * Contenus dont l'usager est l'auteur : on ne publie que ses séances et devoirs, on n'agit que sur ses progressions.
 * L'identité vient toujours de la session, jamais de ce qu'envoie le client.
 */
public final class OwnContent {

    private OwnContent() {
    }

    /** Publication d'une séance ou d'un devoir ({@code table}) : droit requis et enseignant du contenu, ou super-administrateur. */
    public static void checkPublish(HttpServerRequest request, UserInfos user, String right, String table, Handler<Boolean> handler) {
        if (user.isADMC()) {
            handler.handle(true);
            return;
        }
        Long id = parse(request.getParam("id"));
        if (id == null || !WorkflowUtils.hasRight(user, right)) {
            handler.handle(false);
            return;
        }
        request.pause();
        owns(user, table, "teacher_id", Collections.singletonList(id), owned -> {
            request.resume();
            handler.handle(owned);
        });
    }

    /** Toutes ces lignes existent-elles et appartiennent-elles à l'usager ? Aucune ligne : rien à refuser. */
    public static void owns(UserInfos user, String table, String ownerColumn, Collection<Long> ids, Handler<Boolean> handler) {
        count("SELECT count(*) AS n FROM " + Diary.DIARY_SCHEMA + "." + table + " WHERE " + ownerColumn + " = ? AND id IN ",
                user.getUserId(), ids, handler);
    }

    /** Ces devoirs sont-ils tous ceux de cette progression ? */
    public static void homeworksOf(long progressionId, Collection<Long> ids, Handler<Boolean> handler) {
        count("SELECT count(*) AS n FROM " + Diary.DIARY_SCHEMA + ".progression_homework WHERE progression_session_id = ? AND id IN ",
                progressionId, ids, handler);
    }

    /** Ce devoir de progression appartient-il à une progression de l'usager ? */
    public static void ownsHomework(UserInfos user, long id, Handler<Boolean> handler) {
        count("SELECT count(*) AS n FROM " + Diary.DIARY_SCHEMA + ".progression_homework h INNER JOIN " + Diary.DIARY_SCHEMA
                + ".progression_session p ON p.id = h.progression_session_id WHERE p.owner_id = ? AND h.id IN ",
                user.getUserId(), Collections.singletonList(id), handler);
    }

    private static void count(String query, Object first, Collection<Long> ids, Handler<Boolean> handler) {
        Set<Long> distinct = new LinkedHashSet<>(ids);
        if (distinct.contains(null)) {
            handler.handle(false);
            return;
        }
        if (distinct.isEmpty()) {
            handler.handle(true);
            return;
        }
        List<Long> list = new ArrayList<>(distinct);
        JsonArray params = new JsonArray().add(first);
        list.forEach(params::add);
        Sql.getInstance().prepared(query + Sql.listPrepared(list), params, SqlResult.validUniqueResultHandler(r ->
                handler.handle(r.isRight() && r.right().getValue().getLong("n", -1L) == list.size())));
    }

    /** Ex. : « 12 » → 12 ; « abc », null → null (refusé). */
    public static Long parse(String id) {
        try {
            return id == null ? null : Long.valueOf(id);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Identifiants d'un tableau JSON ; un élément qui n'est pas un nombre devient null (refusé par {@link #owns}). */
    public static List<Long> ids(JsonArray values) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; values != null && i < values.size(); i++) {
            Object value = values.getValue(i);
            ids.add(value instanceof Number ? Long.valueOf(((Number) value).longValue()) : value instanceof String ? parse((String) value) : null);
        }
        return ids;
    }

    /** Devoirs déjà enregistrés d'une progression reçue (ceux à créer n'ont pas d'identifiant). */
    public static List<Long> homeworkIds(JsonObject progression) {
        JsonArray known = new JsonArray();
        JsonArray homeworks = progression.getJsonArray("progression_homeworks");
        for (int i = 0; homeworks != null && i < homeworks.size(); i++) {
            Object id = homeworks.getJsonObject(i).getValue("id");
            if (id != null) known.add(id);
        }
        return ids(known);
    }

    /** Dossier visé (0 ou 1 identifiant). Ex. : {progression_folder_id: 3} → [3] ; null → []. */
    public static List<Long> folder(JsonObject body, String key) {
        Object id = body.getValue(key);
        return id == null ? Collections.emptyList() : ids(new JsonArray().add(id));
    }

    /** La progression et ses devoirs sont attribués à l'usager, quoi qu'annonce le client. */
    public static JsonObject attributedTo(UserInfos user, JsonObject progression) {
        progression.put("owner_id", user.getUserId());
        JsonArray homeworks = progression.getJsonArray("progression_homeworks");
        for (int i = 0; homeworks != null && i < homeworks.size(); i++) homeworks.getJsonObject(i).put("owner_id", user.getUserId());
        return progression;
    }
}
