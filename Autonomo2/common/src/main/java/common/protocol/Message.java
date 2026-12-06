package common.protocol;

import common.net.JsonUtils;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Sobre ("envelope") común de todos los mensajes del protocolo QLD ("¿Quién Lo Dijo?"),
 * tanto en TCP como en UDP.
 *
 * <pre>
 * {
 *   "header": {
 *     "protocol": "QLD",     // identificador del protocolo
 *     "version":  1,         // versión del protocolo
 *     "type":     "guess",   // tipo de mensaje (define qué campos lleva el payload)
 *     "seq":      7,         // número de secuencia del emisor (empieza en 1)
 *     "replyTo":  6          // solo en respuestas: seq del mensaje al que responde
 *   },
 *   "payload": { ... }       // contenido propio de cada tipo (puede ser {})
 * }
 * </pre>
 *
 * <p>{@code replyTo} permite relacionar cada respuesta con su solicitud. Los mensajes que
 * el servidor envía por iniciativa propia (bienvenida, fin de tiempo) no lo incluyen. En
 * UDP sirve además para descartar respuestas tardías de una retransmisión anterior.</p>
 */
public final class Message {

    /** Identificador del protocolo. */
    public static final String PROTOCOL = "QLD";

    /** Versión actual del protocolo. */
    public static final int VERSION = 1;

    /** Tipo de mensaje común a TCP y UDP para informar errores. */
    public static final String TYPE_ERROR = "error";

    private Message() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Construye un mensaje con su encabezado.
     *
     * @param type    tipo de mensaje
     * @param seq     número de secuencia del emisor
     * @param replyTo secuencia del mensaje al que se responde, o {@code null}
     * @param payload contenido del mensaje ({@code null} equivale a {})
     * @return mensaje listo para enviarse
     */
    public static JSONObject build(String type, int seq, Integer replyTo, JSONObject payload) {
        JSONObject header = new JSONObject()
                .put("protocol", PROTOCOL)
                .put("version", VERSION)
                .put("type", type)
                .put("seq", seq);
        if (replyTo != null) {
            header.put("replyTo", replyTo.intValue());
        }
        return new JSONObject()
                .put("header", header)
                .put("payload", payload == null ? new JSONObject() : payload);
    }

    /**
     * Construye un mensaje de error.
     *
     * @param seq         número de secuencia del emisor
     * @param replyTo     secuencia del mensaje que causó el error, o {@code null}
     * @param code        código de error
     * @param detail      explicación para el usuario ({@code null} usa la descripción del código)
     * @param requestType tipo del mensaje que causó el error, o {@code null}
     * @return mensaje de error
     */
    public static JSONObject error(int seq, Integer replyTo, ErrorCode code, String detail, String requestType) {
        JSONObject payload = new JSONObject()
                .put("code", code.name())
                .put("message", detail == null ? code.description() : detail);
        if (requestType != null) {
            payload.put("requestType", requestType);
        }
        return build(TYPE_ERROR, seq, replyTo, payload);
    }

    /**
     * Convierte los bytes recibidos en un mensaje y valida el sobre.
     *
     * @param bytes bytes recibidos
     * @return mensaje válido
     * @throws ProtocolException con {@link ErrorCode#BAD_JSON}, {@link ErrorCode#BAD_ENVELOPE}
     *                           o {@link ErrorCode#UNSUPPORTED_VERSION}
     */
    public static JSONObject parse(byte[] bytes) throws ProtocolException {
        JSONObject json;
        try {
            json = JsonUtils.fromByteArray(bytes);
        } catch (JSONException e) {
            throw new ProtocolException(ErrorCode.BAD_JSON,
                    "El mensaje no es un JSON válido: " + e.getMessage());
        }
        return validate(json);
    }

    /**
     * Valida que un objeto JSON cumpla el formato del sobre.
     *
     * @param json objeto recibido
     * @return el mismo objeto, si es válido
     * @throws ProtocolException si falta algún campo del encabezado o tiene un tipo incorrecto
     */
    public static JSONObject validate(JSONObject json) throws ProtocolException {
        JSONObject header = json.optJSONObject("header");
        if (header == null) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE, "Falta el objeto \"header\".");
        }
        Integer seq = header.opt("seq") instanceof Number n ? n.intValue() : null;
        String type = header.opt("type") instanceof String s ? s : null;

        if (!PROTOCOL.equals(header.opt("protocol"))) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE,
                    "El campo header.protocol debe ser \"" + PROTOCOL + "\".", seq, type);
        }
        if (!(header.opt("version") instanceof Number version)) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE,
                    "El campo header.version es obligatorio y numérico.", seq, type);
        }
        if (version.intValue() != VERSION) {
            throw new ProtocolException(ErrorCode.UNSUPPORTED_VERSION,
                    "Versión " + version + " no soportada; este servidor usa la versión " + VERSION + ".", seq, type);
        }
        if (type == null || type.isBlank()) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE,
                    "El campo header.type es obligatorio y debe ser texto.", seq, null);
        }
        if (seq == null || seq < 0) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE,
                    "El campo header.seq es obligatorio y debe ser un entero no negativo.", null, type);
        }
        if (!(json.opt("payload") instanceof JSONObject)) {
            throw new ProtocolException(ErrorCode.BAD_ENVELOPE,
                    "Falta el objeto \"payload\" (puede ser {} si el mensaje no lleva datos).", seq, type);
        }
        return json;
    }

    /** @return tipo del mensaje (header.type) */
    public static String type(JSONObject message) {
        return message.getJSONObject("header").getString("type");
    }

    /** @return número de secuencia del mensaje (header.seq) */
    public static int seq(JSONObject message) {
        return message.getJSONObject("header").getInt("seq");
    }

    /** @return secuencia a la que responde el mensaje (header.replyTo), o {@code null} */
    public static Integer replyTo(JSONObject message) {
        Object value = message.getJSONObject("header").opt("replyTo");
        return value instanceof Number n ? n.intValue() : null;
    }

    /** @return contenido del mensaje (payload) */
    public static JSONObject payload(JSONObject message) {
        return message.getJSONObject("payload");
    }

    /**
     * Lee un campo de texto obligatorio del payload.
     *
     * @param message  mensaje recibido (para informar seq y tipo en el error)
     * @param field    nombre del campo
     * @param maxChars longitud máxima permitida
     * @return texto sin espacios al inicio ni al final
     * @throws ProtocolException con {@link ErrorCode#INVALID_FIELD} si falta, no es texto,
     *                           está vacío o es demasiado largo
     */
    public static String requireText(JSONObject message, String field, int maxChars) throws ProtocolException {
        Object value = payload(message).opt(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new ProtocolException(ErrorCode.INVALID_FIELD,
                    "El campo payload." + field + " es obligatorio y debe ser texto no vacío.",
                    seq(message), type(message));
        }
        String trimmed = text.trim();
        if (trimmed.length() > maxChars) {
            throw new ProtocolException(ErrorCode.INVALID_FIELD,
                    "El campo payload." + field + " admite como máximo " + maxChars + " caracteres.",
                    seq(message), type(message));
        }
        return trimmed;
    }
}
