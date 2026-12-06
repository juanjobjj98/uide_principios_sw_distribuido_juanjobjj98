package tcp.protocol;

import java.util.List;

import common.protocol.Message;

/**
 * Tipos de mensaje del protocolo QLD en la versión TCP (valor de {@code header.type}).
 *
 * <p>La descripción completa de cada tipo (campos del payload y ejemplos) está en el
 * README, sección "Protocolo JSON".</p>
 */
public final class MessageType {

    // ------------------------------------------------------------------
    // Cliente -> servidor (solicitudes)
    // ------------------------------------------------------------------

    /** Identifica al jugador. Payload: {@code {"name": "JJ"}}. */
    public static final String NAME = "name";

    /** Inicia una partida. Payload vacío. */
    public static final String START = "start";

    /** Intento de respuesta. Payload: {@code {"answer": "Darth Vader"}}. */
    public static final String GUESS = "guess";

    /** Pide otra frase (pista) del mismo personaje. Payload vacío. */
    public static final String MORE = "more";

    /** Cambia a un personaje nuevo. Payload vacío. */
    public static final String NEXT = "next";

    /** Pide el marcador. Payload vacío. El servidor responde con el mismo tipo. */
    public static final String LEADERBOARD = "leaderboard";

    /** Respuesta a "¿deseas jugar otra vez?". Payload: {@code {"answer": "si"}}. */
    public static final String REPLAY = "replay";

    /** Termina la sesión. Payload vacío. */
    public static final String QUIT = "quit";

    // ------------------------------------------------------------------
    // Servidor -> cliente (respuestas y avisos)
    // ------------------------------------------------------------------

    /** Primer mensaje del servidor al aceptar la conexión. */
    public static final String WELCOME = "welcome";

    /** Respuesta a {@link #NAME}: saludo y marcador inicial. */
    public static final String GREETING = "greeting";

    /** Imagen asociada + frase del personaje actual. */
    public static final String QUESTION = "question";

    /** Resultado de un {@link #GUESS}. */
    public static final String GUESS_RESULT = "guess_result";

    /** Fin de la partida (victoria o derrota) con imagen, puntos y marcador. */
    public static final String GAME_OVER = "game_over";

    /** Despedida; después el servidor cierra la conexión. */
    public static final String BYE = "bye";

    /** Error de protocolo o de estado (común a TCP y UDP). */
    public static final String ERROR = Message.TYPE_ERROR;

    /** Tipos que el servidor acepta del cliente. */
    public static final List<String> CLIENT_TYPES =
            List.of(NAME, START, GUESS, MORE, NEXT, LEADERBOARD, REPLAY, QUIT);

    private MessageType() {
        // Solo constantes.
    }
}
