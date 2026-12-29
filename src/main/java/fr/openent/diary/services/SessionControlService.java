package fr.openent.diary.services;

import fr.openent.diary.models.SessionControlRequest;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;

import java.util.Set;

public interface SessionControlService {

    /**
     * Cours passés de la période, avec ou sans séance saisie, et taux de saisie par enseignant et par classe.
     *
     * @param request         paramètres vérifiés
     * @param allowedTeachers enseignants que l'appelant peut contrôler ; null = tous ceux de l'établissement
     * @param detail          joindre la liste des cours
     * @return échec {@link IllegalArgumentException} (clé i18n) si une classe demandée n'est pas de l'établissement
     */
    Future<JsonObject> control(SessionControlRequest request, Set<String> allowedTeachers, boolean detail);
}
