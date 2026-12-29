package fr.openent.diary.models;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Contrôle de la saisie du cahier de textes : rapproche les cours de l'emploi du temps des séances saisies.
 * Calcul pur, sans base ni bus.
 * <p>
 * L'unité comptée est le cours d'une classe : un cours commun aux classes 401 et 402 compte pour deux, car chaque
 * classe a son cahier. Un cours à deux enseignants est saisi dès que l'un des deux a rempli la séance.
 */
public final class SessionControl {

    public enum Status { FILLED, EMPTY, MISSING }

    /** Classe ou groupe d'un cours ; plusieurs identifiants si l'établissement a des homonymes, aucun s'il est inconnu. */
    public static final class Audience {
        final String name;
        final Set<String> ids;

        Audience(String name, Set<String> ids) {
            this.name = name;
            this.ids = ids;
        }

        String id() {
            return ids.isEmpty() ? null : ids.iterator().next();
        }

        JsonObject toJson() {
            return new JsonObject().put("id", id()).put("name", name);
        }
    }

    /** Annuaire des classes et groupes de l'établissement, par nom (l'emploi du temps ne donne que des noms). */
    public static final class Directory {
        private final Map<String, Set<String>> classes = new HashMap<>();
        private final Map<String, Set<String>> groups = new HashMap<>();
        private final Map<String, String> names = new HashMap<>();

        /** @param rows lignes {id, name, type} ; type vaut CLASS ou GROUP */
        public Directory(JsonArray rows) {
            for (int i = 0; rows != null && i < rows.size(); i++) {
                JsonObject row = rows.getJsonObject(i);
                String id = row.getString("id");
                String name = row.getString("name");
                if (id == null || name == null) continue;
                names.put(id, name);
                ("CLASS".equals(row.getString("type")) ? classes : groups)
                        .computeIfAbsent(name, k -> new LinkedHashSet<>()).add(id);
            }
        }

        public String nameOf(String audienceId) {
            return names.get(audienceId);
        }

        List<Audience> audiencesOf(JsonObject course) {
            List<Audience> found = new ArrayList<>();
            for (String name : strings(course, "classes")) found.add(new Audience(name, classes.getOrDefault(name, Collections.emptySet())));
            for (String name : strings(course, "groups")) found.add(new Audience(name, groups.getOrDefault(name, Collections.emptySet())));
            return found;
        }
    }

    /** Cours d'une classe et résultat de son contrôle. */
    public static final class Entry {
        final String courseId;
        final String subject;
        final LocalDateTime start;
        final LocalDateTime end;
        final Set<String> teacherIds;
        final Audience audience;
        /** Le cours ne concerne que cette classe. */
        final boolean single;
        Status status = Status.MISSING;
        JsonObject session;
        int sessionCount;

        Entry(JsonObject course, LocalDateTime start, LocalDateTime end, Set<String> teacherIds, Audience audience, boolean single) {
            this.courseId = course.getString("_id");
            this.subject = subjectOf(course);
            this.start = start;
            this.end = end;
            this.teacherIds = teacherIds;
            this.audience = audience;
            this.single = single;
        }

        public Status getStatus() {
            return status;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    /** Cours passés sans enseignant ou sans classe : personne n'a de séance à y saisir. */
    private int skipped;

    private SessionControl() {
    }

    /**
     * @param courses     cours de la période (startDate et endDate « AAAA-MM-JJ hh:mm:ss », heure de l'établissement)
     * @param sessions    séances {id, teacher_id, audience_id, course_id, date, start_time, end_time, has_content, …}
     * @param audienceIds classes demandées ; vide = toutes
     * @param now         un cours n'est contrôlé que s'il est terminé à cet instant
     */
    public static SessionControl compute(JsonArray courses, JsonArray sessions, Directory directory,
                                         Collection<String> audienceIds, LocalDateTime now) {
        SessionControl control = new SessionControl();
        Set<String> knownCourses = new HashSet<>();
        for (int i = 0; i < courses.size(); i++) knownCourses.add(courses.getJsonObject(i).getString("_id"));

        Map<String, List<JsonObject>> byCourse = new HashMap<>();
        Map<String, List<JsonObject>> byTeacherDay = new HashMap<>();
        for (int i = 0; i < sessions.size(); i++) {
            JsonObject session = sessions.getJsonObject(i);
            String courseId = session.getString("course_id");
            if (courseId != null && knownCourses.contains(courseId)) {
                byCourse.computeIfAbsent(courseId, k -> new ArrayList<>()).add(session);
            } else {
                // Sans cours, ou rattachée à un cours disparu (emploi du temps réimporté) : rapprochée par l'horaire.
                byTeacherDay.computeIfAbsent(session.getString("teacher_id") + "|" + session.getString("date"), k -> new ArrayList<>()).add(session);
            }
        }

        for (int i = 0; i < courses.size(); i++) {
            JsonObject course = courses.getJsonObject(i);
            LocalDateTime start = dateTime(course.getString("startDate"));
            LocalDateTime end = dateTime(course.getString("endDate"));
            if (start == null || end == null || end.isAfter(now)) continue;
            Set<String> teachers = new LinkedHashSet<>(strings(course, "teacherIds"));
            List<Audience> audiences = directory.audiencesOf(course);
            if (teachers.isEmpty() || audiences.isEmpty()) {
                control.skipped++;
                continue;
            }
            for (Audience audience : audiences) {
                if (!audienceIds.isEmpty() && Collections.disjoint(audience.ids, audienceIds)) continue;
                Entry entry = new Entry(course, start, end, teachers, audience, audiences.size() == 1);
                control.match(entry, byCourse.getOrDefault(entry.courseId, Collections.emptyList()), byTeacherDay);
                control.entries.add(entry);
            }
        }
        control.entries.sort(Comparator.comparing((Entry e) -> e.start).thenComparing(e -> e.audience.name));
        return control;
    }

    private void match(Entry entry, List<JsonObject> linked, Map<String, List<JsonObject>> byTeacherDay) {
        for (JsonObject session : linked) {
            // Cours commun à 401 et 402, séance saisie pour 401 : 402 reste sans séance.
            if (entry.single || entry.audience.ids.contains(session.getString("audience_id"))) accept(entry, session);
        }
        for (String teacherId : entry.teacherIds) {
            for (JsonObject session : byTeacherDay.getOrDefault(teacherId + "|" + entry.start.toLocalDate(), Collections.emptyList())) {
                if (entry.audience.ids.contains(session.getString("audience_id"))
                        && covers(entry.start, entry.end, sessionTime(session, "start_time"), sessionTime(session, "end_time"))) {
                    accept(entry, session);
                }
            }
        }
    }

    /** Plusieurs séances pour un cours : une seule avec du contenu suffit, et c'est elle qui est montrée. */
    private static void accept(Entry entry, JsonObject session) {
        entry.sessionCount++;
        boolean filled = Boolean.TRUE.equals(session.getBoolean("has_content"));
        if (entry.session == null || (filled && entry.status != Status.FILLED)) entry.session = session;
        if (filled) entry.status = Status.FILLED;
        else if (entry.status == Status.MISSING) entry.status = Status.EMPTY;
    }

    /**
     * La séance correspond-elle à l'horaire du cours ? Oui si la partie commune atteint la moitié du plus court des deux.
     * Ex. cours 9 h-10 h : séance 9 h 15-10 h → oui ; séance 8 h-9 h 05, qui déborde du cours précédent → non ;
     * séance 8 h-10 h saisie pour deux heures de suite → oui, pour chacun des deux cours.
     */
    static boolean covers(LocalDateTime courseStart, LocalDateTime courseEnd, LocalDateTime sessionStart, LocalDateTime sessionEnd) {
        if (sessionStart == null || sessionEnd == null) return false;
        LocalDateTime from = courseStart.isAfter(sessionStart) ? courseStart : sessionStart;
        LocalDateTime to = courseEnd.isBefore(sessionEnd) ? courseEnd : sessionEnd;
        long common = Duration.between(from, to).toMinutes();
        long shortest = Math.min(Duration.between(courseStart, courseEnd).toMinutes(), Duration.between(sessionStart, sessionEnd).toMinutes());
        return common > 0 && common * 2 >= shortest;
    }

    public List<Entry> getEntries() {
        return entries;
    }

    /** Enseignants à nommer. */
    public Set<String> teacherIds() {
        return entries.stream().flatMap(e -> e.teacherIds.stream()).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Taux de saisie en pourcentage, une décimale, arrondi vers le bas : 100 signifie que tout est saisi.
     * Ex. 2 sur 3 → 66.6 ; 1999 sur 2000 → 99.9 ; aucun cours → null.
     */
    static Double rate(int filled, int expected) {
        return expected == 0 ? null : (filled * 1000L / expected) / 10.0;
    }

    private static JsonObject count(JsonObject line, List<Entry> list) {
        int filled = (int) list.stream().filter(e -> e.status == Status.FILLED).count();
        int empty = (int) list.stream().filter(e -> e.status == Status.EMPTY).count();
        return line.put("expected", list.size())
                .put("filled", filled)
                .put("empty", empty)
                .put("missing", list.size() - filled - empty)
                .put("rate", rate(filled, list.size()));
    }

    /**
     * @param names           nom affiché par identifiant d'enseignant
     * @param visibleTeachers enseignants dont l'appelant peut voir la ligne ; null = tous. Ex. un enseignant voit son
     *                        cours partagé avec un collègue, pas le taux de ce collègue.
     */
    public JsonObject toJson(Map<String, String> names, Set<String> visibleTeachers, boolean detail) {
        Map<String, List<Entry>> byTeacher = new LinkedHashMap<>();
        Map<String, List<Entry>> byAudience = new LinkedHashMap<>();
        for (Entry entry : entries) {
            for (String id : entry.teacherIds) {
                if (visibleTeachers == null || visibleTeachers.contains(id)) byTeacher.computeIfAbsent(id, k -> new ArrayList<>()).add(entry);
            }
            byAudience.computeIfAbsent(entry.audience.id() + "|" + entry.audience.name, k -> new ArrayList<>()).add(entry);
        }
        List<JsonObject> teachers = new ArrayList<>();
        byTeacher.forEach((id, list) -> teachers.add(count(teacher(id, names), list)));
        List<JsonObject> audiences = new ArrayList<>();
        byAudience.forEach((key, list) -> audiences.add(count(list.get(0).audience.toJson(), list)));
        Comparator<JsonObject> byName = Comparator.comparing(line -> line.getString("name"), String.CASE_INSENSITIVE_ORDER);
        teachers.sort(byName);
        audiences.sort(byName);

        JsonObject result = new JsonObject()
                .put("total", count(new JsonObject(), entries))
                .put("skipped", skipped)
                .put("teachers", new JsonArray(teachers))
                .put("audiences", new JsonArray(audiences));
        if (detail) {
            JsonArray lines = new JsonArray();
            entries.forEach(entry -> lines.add(line(entry, names)));
            result.put("courses", lines);
        }
        return result;
    }

    private static JsonObject teacher(String id, Map<String, String> names) {
        return new JsonObject().put("id", id).put("name", names.getOrDefault(id, ""));
    }

    private static JsonObject line(Entry entry, Map<String, String> names) {
        JsonArray teachers = new JsonArray();
        entry.teacherIds.forEach(id -> teachers.add(teacher(id, names)));
        JsonObject session = entry.session;
        return new JsonObject()
                .put("courseId", entry.courseId)
                .put("date", entry.start.toLocalDate().toString())
                .put("startTime", entry.start.toLocalTime().toString())
                .put("endTime", entry.end.toLocalTime().toString())
                .put("subject", entry.subject)
                .put("teachers", teachers)
                .put("audience", entry.audience.toJson())
                .put("status", entry.status.name())
                .put("sessionCount", entry.sessionCount)
                .put("sessionId", session == null ? null : session.getLong("id"))
                .put("published", session == null ? null : session.getBoolean("is_published"))
                .put("withHomework", session == null ? null : session.getBoolean("with_homework"));
    }

    private static String subjectOf(JsonObject course) {
        String free = course.getString("exceptionnal");
        if (free != null && !free.isEmpty()) return free;
        JsonObject subject = course.getJsonObject("subject");
        return subject == null ? "" : subject.getString("name", "");
    }

    private static LocalDateTime sessionTime(JsonObject session, String field) {
        return dateTime(session.getString("date") + " " + session.getString(field));
    }

    /** « 2026-11-02 08:00:00 » ou « 2026-11-02T08:00:00.000Z » : heure lue telle quelle. Illisible → null. */
    static LocalDateTime dateTime(String value) {
        if (value == null || value.length() < 19) return null;
        try {
            return LocalDateTime.parse(value.substring(0, 19).replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static List<String> strings(JsonObject course, String field) {
        Object value = course.getValue(field);
        if (!(value instanceof JsonArray)) return Collections.emptyList();
        return ((JsonArray) value).stream().filter(String.class::isInstance).map(String.class::cast).distinct().collect(Collectors.toList());
    }
}
