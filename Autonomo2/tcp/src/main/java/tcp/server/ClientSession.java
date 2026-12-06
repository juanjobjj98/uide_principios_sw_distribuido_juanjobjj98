package tcp.server;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

import common.net.JsonUtils;
import common.net.NetworkUtils;
import common.protocol.ErrorCode;
import common.protocol.Message;
import common.protocol.ProtocolException;
import common.util.Log;
import common.util.TextUtils;
import tcp.protocol.MessageType;

/**
 * Atiende a un cliente conectado por TCP durante toda su sesión.
 *
 * <p><b>Estados de la sesión</b> (el servidor decide qué mensajes son válidos en cada uno):</p>
 * <pre>
 *  WAITING_NAME --name--> READY --start--> PLAYING --(3 aciertos | fin de tiempo)--> GAME_OVER
 *                                              ^                                      |
 *                                              +------------ replay "si" -------------+
 *  GAME_OVER --replay "no"--> CLOSED      cualquier estado --quit--> CLOSED
 * </pre>
 *
 * <p><b>Temporizador:</b> mientras se juega, el servidor espera el siguiente mensaje solo
 * durante el tiempo que le queda a la partida (SO_TIMEOUT del socket, ver
 * {@link NetworkUtils#receive(Socket, InputStream, int)}). Si el tiempo vence sin que el
 * jugador acierte, el servidor envía por iniciativa propia el mensaje {@code game_over}
 * con la imagen de derrota, aunque el cliente no haya enviado nada.</p>
 *
 * <p><b>Cierre:</b> al responder "no" a "¿deseas jugar otra vez?" (o con {@code quit}),
 * el servidor envía {@code bye}, cierra el socket y el hilo termina; el servidor sigue
 * aceptando clientes nuevos.</p>
 */
final class ClientSession implements Runnable {

    private static final String TAG = "TCP-SERVIDOR";

    /** Nombres válidos: letras (con tildes), números, espacio, punto, guion y guion bajo. */
    private static final Pattern NAME_PATTERN = Pattern.compile("[\\p{L}\\p{N} ._-]{1,20}");

    private static final int MAX_NAME_CHARS = 20;
    private static final int MAX_ANSWER_CHARS = 60;
    private static final int MAX_REPLAY_CHARS = 10;

    /** Estados de la sesión. */
    private enum State { WAITING_NAME, READY, PLAYING, GAME_OVER, CLOSED }

    private final Socket socket;
    private final GameConfig config;
    private final CharacterCatalog catalog;
    private final GameAssets assets;
    private final Leaderboard leaderboard;
    private final String clientId;
    private final Random random = new Random();

    private InputStream in;
    private OutputStream out;
    private State state = State.WAITING_NAME;
    private String playerName;
    private Game game;
    private int seq;

    ClientSession(Socket socket, GameConfig config, CharacterCatalog catalog, GameAssets assets,
                  Leaderboard leaderboard) {
        this.socket = socket;
        this.config = config;
        this.catalog = catalog;
        this.assets = assets;
        this.leaderboard = leaderboard;
        this.clientId = socket.getRemoteSocketAddress().toString();
    }

    @Override
    public void run() {
        Log.info(TAG, "Cliente conectado desde " + clientId);
        try (Socket s = socket) {
            s.setTcpNoDelay(true);
            in = new BufferedInputStream(s.getInputStream());
            out = new BufferedOutputStream(s.getOutputStream());
            sendWelcome();
            while (state != State.CLOSED) {
                try {
                    processNext();
                } catch (NetworkUtils.InvalidFrameException e) {
                    // El encabezado de longitud es imposible: el flujo quedó desincronizado.
                    Log.error(TAG, clientId + ": " + e.getMessage() + ". Se cierra la conexión.");
                    trySendError(ErrorCode.MESSAGE_TOO_LARGE, e.getMessage() + ". La conexión se cerrará.");
                    state = State.CLOSED;
                } catch (RuntimeException e) {
                    // Un error inesperado al procesar un mensaje no debe detener la sesión ni el servidor.
                    Log.error(TAG, "Error inesperado con " + clientId + ": " + e);
                    trySendError(ErrorCode.INTERNAL_ERROR, "Error interno del servidor al procesar el mensaje.");
                }
            }
        } catch (EOFException e) {
            Log.info(TAG, clientId + " cerró la conexión" + describeAbandon() + ".");
        } catch (SocketException e) {
            Log.info(TAG, "La conexión con " + clientId + " se interrumpió" + describeAbandon() + ": " + e.getMessage());
        } catch (IOException e) {
            Log.error(TAG, "Error de E/S con " + clientId + ": " + e.getMessage());
        } finally {
            Log.info(TAG, "Sesión con " + clientId + " terminada. El servidor sigue disponible para nuevos clientes.");
        }
    }

    /** Espera el siguiente mensaje (o el fin del tiempo de la partida) y lo procesa. */
    private void processNext() throws IOException {
        if (state == State.PLAYING && game.isTimeUp()) {
            endGame(false, null);
            return;
        }
        long wait = state == State.PLAYING ? game.remainingMillis() : config.idleTimeoutMillis();
        byte[] bytes = NetworkUtils.receive(socket, in, (int) Math.min(Integer.MAX_VALUE, Math.max(1, wait)));
        if (bytes == null) {
            if (state == State.PLAYING) {
                // Venció el temporizador: el servidor avisa por iniciativa propia.
                endGame(false, null);
            } else {
                Log.info(TAG, clientId + " estuvo inactivo " + (config.idleTimeoutMillis() / 60000) + " minutos.");
                sendBye(null, "Sesión cerrada por inactividad. ¡Hasta pronto!");
            }
            return;
        }
        handle(bytes);
    }

    /** Valida el mensaje recibido y lo envía al manejador de su tipo. */
    private void handle(byte[] bytes) throws IOException {
        JSONObject request;
        try {
            request = Message.parse(bytes);
        } catch (ProtocolException e) {
            Log.info(TAG, clientId + " <- (mensaje inválido) "
                    + TextUtils.truncate(new String(bytes, StandardCharsets.UTF_8), 80));
            sendError(e);
            return;
        }
        Log.info(TAG, clientId + " <- " + JsonUtils.summarize(request));

        int requestSeq = Message.seq(request);
        if (state == State.PLAYING && game.isTimeUp()) {
            // El mensaje llegó cuando el tiempo ya había vencido: primero se cierra la partida.
            endGame(false, requestSeq);
            return;
        }
        String type = Message.type(request);
        try {
            switch (type) {
                case MessageType.NAME -> onName(request);
                case MessageType.START -> onStart(request);
                case MessageType.GUESS -> onGuess(request);
                case MessageType.MORE -> onMore(request);
                case MessageType.NEXT -> onNext(request);
                case MessageType.LEADERBOARD -> onLeaderboard(request);
                case MessageType.REPLAY -> onReplay(request);
                case MessageType.QUIT -> onQuit(request);
                default -> throw new ProtocolException(ErrorCode.UNKNOWN_TYPE,
                        "Tipo de mensaje desconocido: \"" + type + "\". Tipos válidos: "
                                + String.join(", ", MessageType.CLIENT_TYPES) + ".",
                        requestSeq, type);
            }
        } catch (ProtocolException e) {
            sendError(e);
        }
    }

    // ------------------------------------------------------------------
    // Manejadores de cada tipo de mensaje
    // ------------------------------------------------------------------

    /** {@code name}: identifica al jugador y responde con el saludo y el marcador. */
    private void onName(JSONObject request) throws IOException, ProtocolException {
        if (state != State.WAITING_NAME) {
            throw stateError(request, "Ya te identificaste como " + playerName + ".");
        }
        String name = Message.requireText(request, "name", MAX_NAME_CHARS);
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new ProtocolException(ErrorCode.INVALID_FIELD,
                    "El nombre solo puede tener letras, números, espacios, punto o guion (máximo "
                            + MAX_NAME_CHARS + " caracteres).",
                    Message.seq(request), Message.type(request));
        }
        playerName = name;
        state = State.READY;
        Log.info(TAG, clientId + " se identificó como \"" + playerName + "\".");

        JSONObject payload = new JSONObject()
                .put("player", playerName)
                .put("message", "¡Hola, " + playerName + "! Este es el marcador actual.")
                .put("leaderboard", leaderboard.topAsJson(GameConfig.LEADERBOARD_SIZE))
                .put("prompt", "Escribe start para comenzar (tienes " + config.gameSeconds()
                        + " segundos para adivinar " + config.target() + " frases).");
        send(MessageType.GREETING, Message.seq(request), payload);
    }

    /** {@code start}: inicia una partida. */
    private void onStart(JSONObject request) throws IOException, ProtocolException {
        switch (state) {
            case READY -> startGame(Message.seq(request));
            case PLAYING -> throw stateError(request, "Ya hay una partida en curso.");
            case GAME_OVER -> throw stateError(request, "La partida terminó. Responde si o no para jugar otra vez.");
            default -> throw stateError(request, "Primero envía tu nombre.");
        }
    }

    /** {@code guess}: evalúa el intento de respuesta. */
    private void onGuess(JSONObject request) throws IOException, ProtocolException {
        requirePlaying(request);
        String answer = Message.requireText(request, "answer", MAX_ANSWER_CHARS);
        Game.GuessOutcome outcome = game.guess(answer);
        int requestSeq = Message.seq(request);

        JSONObject payload = new JSONObject()
                .put("correct", outcome.correct())
                .put("answer", answer)
                .put("attempts", outcome.attempts())
                .put("pointsEarned", outcome.pointsEarned())
                .put("points", game.points())
                .put("correctCount", game.correctCount())
                .put("target", game.target())
                .put("remainingMs", game.remainingMillis());

        if (outcome.correct()) {
            MovieCharacter character = outcome.character();
            payload.put("character", character.name())
                    .put("film", character.film())
                    .put("message", "¡Correcto! Era " + character.name() + ", de \u00AB" + character.film()
                            + "\u00BB. +" + outcome.pointsEarned() + " puntos.");
            Log.info(TAG, playerName + " acertó: " + character.name() + " (+" + outcome.pointsEarned() + ").");
            send(MessageType.GUESS_RESULT, requestSeq, payload);
            if (outcome.won()) {
                endGame(true, requestSeq);
            } else {
                sendQuestion(requestSeq, "Nuevo personaje. Aciertos: " + game.correctCount() + " de " + game.target() + ".");
            }
        } else {
            payload.put("message", "Incorrecto (intento " + outcome.attempts()
                    + "). Vuelve a intentar, escribe more para otra frase o next para cambiar de personaje.");
            send(MessageType.GUESS_RESULT, requestSeq, payload);
        }
    }

    /** {@code more}: muestra otra frase del mismo personaje. */
    private void onMore(JSONObject request) throws IOException, ProtocolException {
        requirePlaying(request);
        if (!game.hasMoreClues()) {
            throw new ProtocolException(ErrorCode.NO_MORE_CLUES,
                    "Ya viste las " + MovieCharacter.QUOTES_PER_CHARACTER
                            + " frases de este personaje. Adivina o escribe next para cambiar de personaje.",
                    Message.seq(request), Message.type(request));
        }
        game.revealNextClue();
        sendQuestion(Message.seq(request), "Otra frase del mismo personaje.");
    }

    /** {@code next}: cambia a un personaje nuevo. */
    private void onNext(JSONObject request) throws IOException, ProtocolException {
        requirePlaying(request);
        game.skipCharacter();
        sendQuestion(Message.seq(request), "Cambiaste de personaje (no suma puntos).");
    }

    /** {@code leaderboard}: envía el marcador (válido en cualquier estado). */
    private void onLeaderboard(JSONObject request) throws IOException {
        JSONObject payload = new JSONObject()
                .put("leaderboard", leaderboard.topAsJson(GameConfig.LEADERBOARD_SIZE))
                .put("persistent", true);
        send(MessageType.LEADERBOARD, Message.seq(request), payload);
    }

    /** {@code replay}: respuesta a "¿deseas jugar otra vez?". */
    private void onReplay(JSONObject request) throws IOException, ProtocolException {
        if (state != State.GAME_OVER) {
            throw stateError(request, "Solo se puede responder replay cuando termina una partida.");
        }
        String answer = TextUtils.normalize(Message.requireText(request, "answer", MAX_REPLAY_CHARS));
        switch (answer) {
            case "si", "s", "yes", "y" -> startGame(Message.seq(request));
            case "no", "n" -> sendBye(Message.seq(request), "Gracias por jugar, " + playerName + ". ¡Hasta pronto!");
            default -> throw new ProtocolException(ErrorCode.INVALID_FIELD,
                    "Responde si o no.", Message.seq(request), Message.type(request));
        }
    }

    /** {@code quit}: termina la sesión desde cualquier estado. */
    private void onQuit(JSONObject request) throws IOException {
        if (state == State.PLAYING) {
            Log.info(TAG, playerName + " abandonó la partida (no se registra en el marcador).");
        }
        String who = playerName == null ? "" : ", " + playerName;
        sendBye(Message.seq(request), "Sesión terminada. ¡Hasta pronto" + who + "!");
    }

    // ------------------------------------------------------------------
    // Flujo de la partida
    // ------------------------------------------------------------------

    private void startGame(int replyTo) throws IOException {
        game = new Game(catalog, random, config.gameMillis(), config.target());
        game.start();
        state = State.PLAYING;
        Log.info(TAG, playerName + " inició una partida (" + config.gameSeconds() + " s, meta "
                + config.target() + " aciertos).");
        sendQuestion(replyTo, "¡Comienza la partida! Tienes " + config.gameSeconds()
                + " segundos para adivinar " + config.target() + " frases.");
    }

    /** Envía la imagen asociada y la frase actual del personaje. */
    private void sendQuestion(Integer replyTo, String message) throws IOException {
        MovieCharacter character = game.current();
        JSONObject payload = new JSONObject()
                .put("message", message)
                .put("quote", game.currentQuote())
                .put("clue", game.clueNumber())
                .put("totalClues", MovieCharacter.QUOTES_PER_CHARACTER)
                .put("round", game.round())
                .put("correctCount", game.correctCount())
                .put("target", game.target())
                .put("points", game.points())
                .put("remainingMs", game.remainingMillis());
        putImage(payload, assets.imageFor(character));
        send(MessageType.QUESTION, replyTo, payload);
    }

    /**
     * Cierra la partida, la registra en el marcador y pregunta si desea jugar otra vez.
     *
     * @param won     {@code true} si ganó; {@code false} si se acabó el tiempo
     * @param replyTo secuencia del mensaje que provocó el cierre, o {@code null} si fue el temporizador
     */
    private void endGame(boolean won, Integer replyTo) throws IOException {
        MovieCharacter last = game.current();
        int bonus = game.finish(won);
        Leaderboard.Result result = leaderboard.record(playerName, game.points(), won);
        state = State.GAME_OVER;
        Log.info(TAG, playerName + (won ? " GANÓ" : " PERDIÓ (se acabó el tiempo)") + " con "
                + game.points() + " puntos. Posición en el marcador: " + result.rank() + ".");

        JSONObject payload = new JSONObject()
                .put("result", won ? "win" : "lose")
                .put("points", game.points())
                .put("bonus", bonus)
                .put("correctCount", game.correctCount())
                .put("target", game.target())
                .put("rank", result.rank())
                .put("newRecord", result.newRecord())
                .put("leaderboard", leaderboard.topAsJson(GameConfig.LEADERBOARD_SIZE))
                .put("prompt", "¿Deseas jugar otra vez? Escribe si o no.");
        if (won) {
            payload.put("message", "¡Felicitaciones, " + playerName + "! Adivinaste " + game.correctCount()
                    + " frases a tiempo. Bono por tiempo sobrante: +" + bonus + ".");
            putImage(payload, assets.win());
        } else {
            payload.put("message", "¡Se acabó el tiempo! Lograste " + game.correctCount() + " de "
                    + game.target() + " aciertos.")
                    .put("character", last.name())
                    .put("film", last.film());
            putImage(payload, assets.lose());
        }
        send(MessageType.GAME_OVER, replyTo, payload);
    }

    // ------------------------------------------------------------------
    // Envío de mensajes
    // ------------------------------------------------------------------

    private void sendWelcome() throws IOException {
        JSONObject rules = new JSONObject()
                .put("seconds", config.gameSeconds())
                .put("target", config.target())
                .put("cluesPerCharacter", MovieCharacter.QUOTES_PER_CHARACTER)
                .put("characters", catalog.size());
        JSONObject payload = new JSONObject()
                .put("message", "Bienvenido a ¿Quién lo dijo? Adivina qué personaje de película dijo cada frase.")
                .put("rules", rules)
                .put("commands", new JSONArray(MessageType.CLIENT_TYPES))
                .put("prompt", "Escribe tu nombre para comenzar.");
        putImage(payload, assets.welcome());
        send(MessageType.WELCOME, null, payload);
    }

    private void sendBye(Integer replyTo, String message) throws IOException {
        state = State.CLOSED;
        send(MessageType.BYE, replyTo, new JSONObject().put("message", message));
        Log.info(TAG, "Cerrando la conexión con " + clientId + ".");
    }

    private void sendError(ProtocolException e) throws IOException {
        seq++;
        JSONObject message = Message.error(seq, e.replyTo(), e.code(), e.getMessage(), e.requestType());
        Log.info(TAG, clientId + " -> " + JsonUtils.summarize(message));
        NetworkUtils.send(out, JsonUtils.toByteArray(message));
    }

    /** Intenta avisar un error antes de cerrar (si la conexión ya no sirve, se ignora). */
    private void trySendError(ErrorCode code, String detail) {
        try {
            if (out != null) {
                sendError(new ProtocolException(code, detail));
            }
        } catch (IOException ignored) {
            // La conexión ya no está disponible.
        }
    }

    private void send(String type, Integer replyTo, JSONObject payload) throws IOException {
        seq++;
        JSONObject message = Message.build(type, seq, replyTo, payload);
        Log.info(TAG, clientId + " -> " + JsonUtils.summarize(message));
        NetworkUtils.send(out, JsonUtils.toByteArray(message));
    }

    private static void putImage(JSONObject payload, String base64) {
        if (base64 != null) {
            payload.put("image", base64).put("imageFormat", GameAssets.FORMAT);
        }
    }

    // ------------------------------------------------------------------
    // Validaciones de estado
    // ------------------------------------------------------------------

    private void requirePlaying(JSONObject request) throws ProtocolException {
        if (state != State.PLAYING) {
            String hint = switch (state) {
                case WAITING_NAME -> "Primero envía tu nombre.";
                case READY -> "No hay una partida en curso. Escribe start para comenzar.";
                case GAME_OVER -> "La partida terminó. Responde si o no para jugar otra vez.";
                default -> "La sesión está cerrada.";
            };
            throw stateError(request, hint);
        }
    }

    private static ProtocolException stateError(JSONObject request, String detail) {
        return new ProtocolException(ErrorCode.INVALID_STATE, detail, Message.seq(request), Message.type(request));
    }

    private String describeAbandon() {
        return state == State.PLAYING ? " en plena partida" : "";
    }
}
