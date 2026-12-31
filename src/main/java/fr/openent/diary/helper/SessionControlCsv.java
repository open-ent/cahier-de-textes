package fr.openent.diary.helper;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Export du contrôle de la saisie : point-virgule, UTF-8 avec BOM, lisible tel quel par un tableur en français. */
public final class SessionControlCsv {

    public static final String COURSES = "courses";
    public static final String TEACHERS = "teachers";
    public static final String AUDIENCES = "audiences";
    public static final List<String> CONTENTS = Arrays.asList(COURSES, TEACHERS, AUDIENCES);

    private static final String KEY = "diary.control.";

    private SessionControlCsv() {
    }

    /** @param content une des valeurs de {@link #CONTENTS} ; @param translate clé i18n → libellé */
    public static String render(JsonObject control, String content, Function<String, String> translate) {
        StringBuilder csv = new StringBuilder("\uFEFF");
        if (COURSES.equals(content)) {
            append(csv, labels(translate, "date", "start", "end", "teacher", "audience", "subject", "status", "published", "homework"));
            for (Object o : control.getJsonArray(COURSES)) append(csv, course((JsonObject) o, translate));
        } else {
            append(csv, labels(translate, TEACHERS.equals(content) ? "teacher" : "audience", "expected", "filled", "empty", "missing", "rate"));
            for (Object o : control.getJsonArray(content)) append(csv, summary((JsonObject) o, translate));
        }
        return csv.toString();
    }

    private static List<String> labels(Function<String, String> translate, String... keys) {
        return Arrays.stream(keys).map(key -> translate.apply(KEY + key)).collect(Collectors.toList());
    }

    private static List<String> course(JsonObject line, Function<String, String> translate) {
        String[] day = line.getString("date").split("-");
        JsonArray teachers = line.getJsonArray("teachers");
        return Arrays.asList(day[2] + "/" + day[1] + "/" + day[0], line.getString("startTime"), line.getString("endTime"),
                teachers.stream().map(t -> name((JsonObject) t, translate)).collect(Collectors.joining(", ")),
                line.getJsonObject("audience").getString("name"), line.getString("subject"),
                translate.apply(KEY + "status." + line.getString("status")),
                yesNo(line.getBoolean("published"), translate), yesNo(line.getBoolean("withHomework"), translate));
    }

    private static List<String> summary(JsonObject line, Function<String, String> translate) {
        Double rate = line.getDouble("rate");
        return Arrays.asList(name(line, translate), String.valueOf(line.getInteger("expected")), String.valueOf(line.getInteger("filled")),
                String.valueOf(line.getInteger("empty")), String.valueOf(line.getInteger("missing")),
                rate == null ? "" : String.valueOf(rate).replace('.', ','));
    }

    private static String name(JsonObject line, Function<String, String> translate) {
        String name = line.getString("name");
        return name == null || name.isEmpty() ? translate.apply(KEY + "unknown") : name;
    }

    /** Sans séance, la question ne se pose pas : case vide. */
    private static String yesNo(Boolean value, Function<String, String> translate) {
        return value == null ? "" : translate.apply(KEY + (value ? "yes" : "no"));
    }

    private static void append(StringBuilder csv, List<String> cells) {
        csv.append(cells.stream().map(SessionControlCsv::cell).collect(Collectors.joining(";"))).append("\r\n");
    }

    /** Ex. « Sortie ; musée » → entre guillemets ; « =1+1 » → « '=1+1 », pour qu'un tableur ne l'exécute pas. */
    static String cell(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) text = "'" + text;
        return text.matches("(?s).*[;\"\r\n].*") ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }
}
