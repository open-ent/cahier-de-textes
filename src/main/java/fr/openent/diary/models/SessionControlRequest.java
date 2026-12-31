package fr.openent.diary.models;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Paramètres vérifiés du contrôle de la saisie. */
public final class SessionControlRequest {

    /** Durée maximale, bornes comprises : un trimestre (ex. du 01/09 au 30/11 = 91 jours). */
    public static final int MAX_DAYS = 93;

    private static final String DATE = "\\d{4}-\\d{2}-\\d{2}";

    public final String structureId;
    public final LocalDate start;
    public final LocalDate end;
    public final List<String> teacherIds;
    public final List<String> audienceIds;

    /** @throws IllegalArgumentException message = clé i18n de l'erreur, renvoyée avec le statut 400 */
    public SessionControlRequest(String structureId, String startDate, String endDate, List<String> teacherIds, List<String> audienceIds) {
        this.structureId = structureId;
        this.start = date(startDate);
        this.end = date(endDate);
        if (end.isBefore(start)) throw new IllegalArgumentException("diary.control.error.order");
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) throw new IllegalArgumentException("diary.control.error.duration");
        this.teacherIds = teacherIds;
        this.audienceIds = audienceIds;
    }

    /** « 2026-02-30 », « 01/09/2026 » ou une date absente sont refusés. */
    private static LocalDate date(String value) {
        if (value != null && value.matches(DATE)) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException e) {
                // Jour inexistant : même erreur qu'un format incorrect.
            }
        }
        throw new IllegalArgumentException("diary.control.error.dates");
    }
}
