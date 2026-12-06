package common.protocol;

/**
 * Códigos de error del protocolo JSON.
 *
 * <p>Toda respuesta de error tiene {@code header.type = "error"} y en el payload los campos
 * {@code code} (uno de estos valores), {@code message} (explicación para el usuario) y,
 * cuando se conoce, {@code requestType} (tipo del mensaje que causó el error).</p>
 */
public enum ErrorCode {

    /** El contenido recibido no es un objeto JSON válido. */
    BAD_JSON("El mensaje no es un JSON válido."),

    /** Falta el objeto header o el payload, o el encabezado tiene campos inválidos. */
    BAD_ENVELOPE("El mensaje no respeta el formato {header, payload} del protocolo."),

    /** La versión del protocolo indicada en el encabezado no es soportada. */
    UNSUPPORTED_VERSION("Versión de protocolo no soportada."),

    /** El tipo de mensaje no existe en el protocolo. */
    UNKNOWN_TYPE("Tipo de mensaje desconocido."),

    /** El mensaje existe, pero no es válido en el estado actual de la sesión. */
    INVALID_STATE("Ese mensaje no es válido en el estado actual de la sesión."),

    /** Un campo obligatorio del payload falta o tiene un valor inválido. */
    INVALID_FIELD("Un campo del payload falta o tiene un valor inválido."),

    /** El jugador ya vio las 4 frases del personaje actual. */
    NO_MORE_CLUES("Ya se mostraron las 4 frases de este personaje."),

    /** El mensaje supera el tamaño máximo permitido. */
    MESSAGE_TOO_LARGE("El mensaje supera el tamaño máximo permitido."),

    /** El servidor alcanzó el máximo de clientes simultáneos. */
    SERVER_BUSY("El servidor está ocupado; intenta de nuevo en unos minutos."),

    /** Error inesperado del servidor. */
    INTERNAL_ERROR("Error interno del servidor.");

    private final String description;

    ErrorCode(String description) {
        this.description = description;
    }

    /**
     * Descripción genérica del error (se usa cuando no hay un detalle más específico).
     *
     * @return descripción en español
     */
    public String description() {
        return description;
    }
}
