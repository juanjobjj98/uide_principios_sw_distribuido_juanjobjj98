package common.protocol;

/**
 * Error de protocolo: el mensaje recibido no cumple el formato o no es válido en el
 * estado actual. Lleva el {@link ErrorCode} que se enviará al otro extremo.
 */
public class ProtocolException extends Exception {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final Integer replyTo;
    private final String requestType;

    /**
     * Crea el error.
     *
     * @param code        código de error del protocolo
     * @param message     explicación para el usuario
     * @param replyTo     secuencia del mensaje que causó el error ({@code null} si no se pudo leer)
     * @param requestType tipo del mensaje que causó el error ({@code null} si no se pudo leer)
     */
    public ProtocolException(ErrorCode code, String message, Integer replyTo, String requestType) {
        super(message);
        this.code = code;
        this.replyTo = replyTo;
        this.requestType = requestType;
    }

    /**
     * Crea el error sin referencia al mensaje original.
     *
     * @param code    código de error del protocolo
     * @param message explicación para el usuario
     */
    public ProtocolException(ErrorCode code, String message) {
        this(code, message, null, null);
    }

    /** @return código de error del protocolo */
    public ErrorCode code() {
        return code;
    }

    /** @return secuencia del mensaje que causó el error, o {@code null} */
    public Integer replyTo() {
        return replyTo;
    }

    /** @return tipo del mensaje que causó el error, o {@code null} */
    public String requestType() {
        return requestType;
    }
}
