package tcp.client;

import org.json.JSONObject;

import common.util.TextUtils;
import tcp.protocol.MessageType;

/**
 * Traduce lo que escribe el usuario a un mensaje del protocolo.
 *
 * <table>
 *   <caption>Comandos aceptados (también en español)</caption>
 *   <tr><th>Texto</th><th>Mensaje enviado</th></tr>
 *   <tr><td>start, jugar, iniciar</td><td>{@code start}</td></tr>
 *   <tr><td>guess &lt;nombre&gt;, adivinar &lt;nombre&gt;, o solo el nombre</td><td>{@code guess}</td></tr>
 *   <tr><td>more, mas, pista</td><td>{@code more}</td></tr>
 *   <tr><td>next, siguiente, saltar</td><td>{@code next}</td></tr>
 *   <tr><td>leaderboard, marcador, ranking</td><td>{@code leaderboard}</td></tr>
 *   <tr><td>quit, salir</td><td>{@code quit}</td></tr>
 *   <tr><td>si / no (al terminar la partida)</td><td>{@code replay}</td></tr>
 * </table>
 *
 * <p>El cliente no decide si un comando es válido en el estado actual: lo envía y el
 * servidor responde con un error {@code INVALID_STATE} si corresponde. Así toda la
 * lógica de reglas queda en un solo lugar (el servidor).</p>
 */
final class CommandParser {

    /**
     * Mensaje a enviar.
     *
     * @param type    tipo de mensaje
     * @param payload contenido
     */
    record Command(String type, JSONObject payload) {
    }

    private CommandParser() {
        // Solo métodos estáticos.
    }

    /**
     * Convierte el texto escrito en un mensaje.
     *
     * @param text         texto escrito por el usuario (no vacío)
     * @param askingName   {@code true} si el servidor espera el nombre del jugador
     * @param askingReplay {@code true} si el servidor preguntó si desea jugar otra vez
     * @return mensaje a enviar
     */
    static Command parse(String text, boolean askingName, boolean askingReplay) {
        String trimmed = text.trim();
        if (askingName) {
            return new Command(MessageType.NAME, new JSONObject().put("name", trimmed));
        }
        String normalized = TextUtils.normalize(trimmed);
        String first = normalized.contains(" ") ? normalized.substring(0, normalized.indexOf(' ')) : normalized;

        switch (normalized) {
            case "start", "jugar", "iniciar", "comenzar":
                return empty(MessageType.START);
            case "more", "mas", "pista", "otra pista":
                return empty(MessageType.MORE);
            case "next", "siguiente", "saltar":
                return empty(MessageType.NEXT);
            case "leaderboard", "marcador", "ranking", "puntajes":
                return empty(MessageType.LEADERBOARD);
            case "quit", "salir", "exit":
                return empty(MessageType.QUIT);
            default:
                break;
        }
        if ((first.equals("guess") || first.equals("adivinar")) && trimmed.indexOf(' ') > 0) {
            String answer = trimmed.substring(trimmed.indexOf(' ') + 1).trim();
            return new Command(MessageType.GUESS, new JSONObject().put("answer", answer));
        }
        if (askingReplay) {
            return new Command(MessageType.REPLAY, new JSONObject().put("answer", trimmed));
        }
        // Cualquier otro texto se interpreta como un intento de respuesta.
        return new Command(MessageType.GUESS, new JSONObject().put("answer", trimmed));
    }

    private static Command empty(String type) {
        return new Command(type, new JSONObject());
    }
}
