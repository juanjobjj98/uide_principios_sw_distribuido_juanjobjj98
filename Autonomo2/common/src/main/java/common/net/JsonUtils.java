package common.net;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Conversión entre objetos JSON y bytes.
 *
 * <p><b>Origen:</b> clase {@code JsonUtils} del archivo anexo Starter-2-1
 * (activity1, paquete {@code taskone}).</p>
 *
 * <p><b>Modificaciones:</b> se fija la codificación UTF-8 en ambos sentidos (el código
 * base usaba la codificación por defecto del sistema, que puede diferir entre cliente
 * y servidor y dañar las tildes), se eliminó la impresión de cada mensaje recibido y se
 * agregó {@link #summarize(JSONObject)} para registrar mensajes sin imprimir imágenes
 * completas en Base64.</p>
 */
public final class JsonUtils {

    /** Longitud a partir de la cual un texto se resume en el registro. */
    private static final int LOG_TEXT_LIMIT = 90;

    private JsonUtils() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Convierte los bytes recibidos (texto UTF-8) en un objeto JSON.
     *
     * @param bytes bytes del mensaje
     * @return objeto JSON
     * @throws JSONException si el texto no es un objeto JSON válido
     */
    public static JSONObject fromByteArray(byte[] bytes) {
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    /**
     * Convierte un objeto JSON en bytes (texto UTF-8) listos para enviarse.
     *
     * @param object objeto JSON
     * @return bytes del mensaje
     */
    public static byte[] toByteArray(JSONObject object) {
        return object.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Devuelve el mensaje en una sola línea para el registro, con el encabezado primero y
     * los campos en un orden fácil de leer. Los textos muy largos (las imágenes en Base64)
     * se reemplazan por un resumen como {@code <imagen base64: 41.3 KB>}.
     *
     * <p>El orden de las claves no cambia el significado de un objeto JSON; solo se ordena
     * aquí para que el registro sea legible.</p>
     *
     * @param message mensaje a resumir
     * @return representación compacta del mensaje
     */
    public static String summarize(JSONObject message) {
        StringBuilder out = new StringBuilder();
        write(out, message);
        return out.toString();
    }

    /** Orden preferido de las claves en el registro (las demás van después, en orden alfabético). */
    private static final List<String> KEY_ORDER = List.of(
            "header", "payload", "protocol", "version", "type", "seq", "replyTo", "code",
            "message", "requestType", "result", "player", "rank", "name", "bestScore", "wins",
            "gamesPlayed", "answer", "correct", "character", "film", "quote", "clue", "totalClues",
            "round", "seconds", "correctCount", "target", "cluesPerCharacter", "characters",
            "points", "pointsEarned", "bonus", "attempts", "remainingMs", "newRecord",
            "persistent", "prompt", "rules", "commands", "leaderboard", "imageId", "imageFormat",
            "imageBytes", "image");

    private static void write(StringBuilder out, Object value) {
        if (value instanceof JSONObject object) {
            List<String> keys = new ArrayList<>(object.keySet());
            keys.sort(Comparator.comparingInt((String k) -> {
                int index = KEY_ORDER.indexOf(k);
                return index < 0 ? Integer.MAX_VALUE : index;
            }).thenComparing(Comparator.naturalOrder()));
            out.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                out.append(JSONObject.quote(keys.get(i))).append(':');
                write(out, object.get(keys.get(i)));
            }
            out.append('}');
        } else if (value instanceof JSONArray array) {
            out.append('[');
            for (int i = 0; i < array.length(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                write(out, array.get(i));
            }
            out.append(']');
        } else if (value instanceof String text) {
            if (text.length() > LOG_TEXT_LIMIT && !text.contains(" ")) {
                out.append(String.format(Locale.ROOT, "\"<imagen base64: %.1f KB>\"", text.length() / 1024.0));
            } else if (text.length() > LOG_TEXT_LIMIT) {
                out.append(JSONObject.quote(text.substring(0, LOG_TEXT_LIMIT - 3) + "..."));
            } else {
                out.append(JSONObject.quote(text));
            }
        } else if (value == null || value == JSONObject.NULL) {
            out.append("null");
        } else {
            out.append(value);
        }
    }
}
