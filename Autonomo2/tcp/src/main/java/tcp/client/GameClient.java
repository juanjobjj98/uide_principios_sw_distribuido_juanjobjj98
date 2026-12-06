package tcp.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Locale;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

import org.json.JSONArray;
import org.json.JSONObject;

import common.gui.CardRenderer;
import common.gui.ClientGui;
import common.gui.GridMaker;
import common.net.JsonUtils;
import common.protocol.Message;
import common.util.ImageCodec;
import tcp.protocol.MessageType;

/**
 * Cliente TCP del juego "¿Quién lo dijo?" con interfaz gráfica.
 *
 * <p><b>Ejecución:</b> {@code gradlew :tcp:runClient} (localhost:8080) o
 * {@code gradlew :tcp:runClient -Phost=<IP del servidor> -Pport=8080}.</p>
 *
 * <p><b>Integración con la interfaz gráfica del código base:</b> la imagen asociada al
 * personaje se muestra en el {@code PicturePanel} con la frase dibujada encima
 * ({@link CardRenderer}); los textos, el marcador y los resultados se muestran en el
 * {@code OutputPanel}; lo que el usuario escribe llega por {@link ClientGui.InputListener}
 * y se convierte en mensajes JSON con {@link CommandParser}.</p>
 *
 * <p><b>Hilos:</b> el hilo de Swing (EDT) atiende la interfaz y envía los mensajes; el
 * hilo lector de {@link ServerConnection} recibe las respuestas y los avisos del servidor
 * y los pasa al EDT con {@link SwingUtilities#invokeLater(Runnable)}.</p>
 */
public final class GameClient implements ClientGui.InputListener, ServerConnection.Listener {

    /** Estado local del cliente (refleja lo que indicó el servidor en su último mensaje). */
    private enum State { CONNECTING, ASK_NAME, READY, PLAYING, GAME_OVER, DISCONNECTED }

    private static final String HELP = String.join("\n",
            "Comandos:",
            "  start            inicia una partida",
            "  <personaje>      adivina quién dijo la frase (también: guess <personaje>)",
            "  more             otra frase del mismo personaje (máximo 4)",
            "  next             cambia a otro personaje",
            "  leaderboard      muestra el marcador",
            "  quit             termina la sesión",
            "  ayuda            muestra esta ayuda",
            "  /debug           muestra u oculta los mensajes JSON enviados y recibidos",
            "Pruebas de robustez: /<tipo> envía un tipo de mensaje inventado y",
            "/raw <texto> envía texto que no es JSON.");

    private final String host;
    private final int port;
    private final ClientGui gui;
    private final Timer countdown;

    private ServerConnection connection;
    private State state = State.CONNECTING;
    private boolean debug;

    // Datos que se muestran en la barra de estado.
    private String player = "";
    private int points;
    private int correctCount;
    private int target = 3;
    private long deadlineMillis;

    private GameClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.gui = new ClientGui("¿Quién lo dijo? - Cliente TCP (" + host + ":" + port + ")");
        this.gui.setInputListener(this);
        // Cuenta regresiva local: se sincroniza con remainingMs de cada mensaje del servidor.
        this.countdown = new Timer(250, e -> refreshStatus());
    }

    /**
     * Punto de entrada.
     *
     * @param args {@code [host] [puerto]} (localhost y 8080 si no se indican)
     */
    public static void main(String[] args) {
        String host = args.length > 0 && !args[0].isBlank() ? args[0].trim() : "localhost";
        int port = 8080;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1].trim());
            } catch (NumberFormatException e) {
                System.err.println("Puerto invalido: " + args[1] + ". Se usa 8080.");
            }
        }
        final int finalPort = port;
        SwingUtilities.invokeLater(() -> new GameClient(host, finalPort).start());
    }

    private void start() {
        gui.showImage(CardRenderer.captionCard(null, "¿Quién lo dijo?", "Conectando con " + host + ":" + port + "..."));
        gui.show();
        connectAsync();
    }

    /** Conecta en un hilo aparte para no congelar la ventana si el servidor tarda. */
    private void connectAsync() {
        state = State.CONNECTING;
        gui.appendOutput("Conectando con " + host + ":" + port + " por TCP...");
        gui.setStatus("Conectando...");
        Thread connector = new Thread(() -> {
            try {
                ServerConnection opened = ServerConnection.connect(host, port, this);
                SwingUtilities.invokeLater(() -> {
                    connection = opened;
                    gui.appendOutput("Conectado a " + opened.remoteAddress() + ". Esperando la bienvenida del servidor...");
                    opened.startReading();
                });
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    state = State.DISCONNECTED;
                    gui.showImage(CardRenderer.captionCard(null, "Sin conexión", "No se pudo conectar con " + host + ":" + port));
                    gui.appendOutput("[!] No se pudo conectar con " + host + ":" + port + " (" + e.getMessage() + ").");
                    gui.appendOutput("    Verifica que el servidor esté iniciado y que la IP y el puerto sean correctos.");
                    gui.appendOutput("    Escribe reconectar para intentar de nuevo.");
                    gui.setStatus("Sin conexión");
                });
            }
        }, "conector");
        connector.setDaemon(true);
        connector.start();
    }

    // ------------------------------------------------------------------
    // Entrada del usuario (hilo de Swing)
    // ------------------------------------------------------------------

    @Override
    public void onInput(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.equals("ayuda") || lower.equals("help") || lower.equals("?")) {
            gui.appendOutput(HELP);
            return;
        }
        if (lower.equals("/debug")) {
            debug = !debug;
            gui.appendOutput("Modo depuración " + (debug ? "activado: se muestran los mensajes JSON." : "desactivado."));
            return;
        }
        if (state == State.DISCONNECTED || connection == null || !connection.isOpen()) {
            if (lower.equals("reconectar") || lower.equals("conectar")) {
                connectAsync();
            } else if (state == State.CONNECTING) {
                gui.appendOutput("Aún se está conectando, espera un momento.");
            } else {
                gui.appendOutput("No hay conexión. Escribe reconectar o cierra la ventana.");
            }
            return;
        }
        try {
            if (lower.startsWith("/raw ")) {
                // Prueba de robustez: texto que no es JSON -> el servidor responde BAD_JSON.
                String raw = text.substring(5);
                connection.sendRaw(raw);
                gui.appendOutput("-> (texto sin formato JSON) " + raw);
            } else if (lower.startsWith("/") && lower.length() > 1) {
                // Prueba de robustez: tipo inventado -> el servidor responde UNKNOWN_TYPE.
                sendMessage(text.substring(1).trim(), new JSONObject());
            } else {
                CommandParser.Command command = CommandParser.parse(text, state == State.ASK_NAME,
                        state == State.GAME_OVER);
                sendMessage(command.type(), command.payload());
            }
        } catch (IOException e) {
            onDisconnected("No se pudo enviar el mensaje: " + e.getMessage());
        }
    }

    private void sendMessage(String type, JSONObject payload) throws IOException {
        JSONObject sent = connection.send(type, payload);
        if (debug) {
            gui.appendOutput("-> " + JsonUtils.summarize(sent));
        }
    }

    @Override
    public void onClose() {
        // Cierre ordenado: se avisa al servidor (quit) y se libera el socket.
        if (connection != null && connection.isOpen()) {
            try {
                connection.send(MessageType.QUIT, new JSONObject());
            } catch (IOException ignored) {
                // El servidor ya no está disponible.
            }
            connection.close();
        }
        countdown.stop();
        System.exit(0);
    }

    // ------------------------------------------------------------------
    // Mensajes del servidor (hilo lector -> hilo de Swing)
    // ------------------------------------------------------------------

    @Override
    public void onMessage(JSONObject message) {
        SwingUtilities.invokeLater(() -> handle(message));
    }

    @Override
    public void onProtocolError(String detail) {
        SwingUtilities.invokeLater(() -> gui.appendOutput("[!] Mensaje del servidor con formato inválido: " + detail));
    }

    @Override
    public void onDisconnected(String reason) {
        SwingUtilities.invokeLater(() -> {
            if (state == State.DISCONNECTED) {
                // Cierre ya informado (por ejemplo, después de "bye"): no se repite el aviso.
                return;
            }
            if (connection != null) {
                connection.close();
            }
            boolean wasPlaying = state == State.PLAYING;
            state = State.DISCONNECTED;
            countdown.stop();
            gui.appendOutput("[!] " + reason + (wasPlaying ? " La partida en curso se perdió." : ""));
            gui.appendOutput("    Escribe reconectar para volver a conectarte o cierra la ventana.");
            gui.setStatus("Sin conexión");
        });
    }

    private void handle(JSONObject message) {
        if (debug) {
            gui.appendOutput("<- " + JsonUtils.summarize(message));
        }
        JSONObject payload = Message.payload(message);
        switch (Message.type(message)) {
            case MessageType.WELCOME -> onWelcome(payload);
            case MessageType.GREETING -> onGreeting(payload);
            case MessageType.QUESTION -> onQuestion(payload);
            case MessageType.GUESS_RESULT -> onGuessResult(payload);
            case MessageType.GAME_OVER -> onGameOver(payload);
            case MessageType.LEADERBOARD -> printLeaderboard(payload.optJSONArray("leaderboard"));
            case MessageType.BYE -> onBye(payload);
            case MessageType.ERROR -> onError(payload);
            default -> gui.appendOutput("[!] Tipo de mensaje desconocido recibido del servidor: " + Message.type(message));
        }
    }

    private void onWelcome(JSONObject payload) {
        state = State.ASK_NAME;
        showImage(payload, null, null);
        JSONObject rules = payload.optJSONObject("rules", new JSONObject());
        target = rules.optInt("target", 3);
        gui.appendOutput("");
        gui.appendOutput(payload.optString("message"));
        gui.appendOutput("Reglas: " + rules.optInt("seconds", 60) + " segundos para adivinar " + target
                + " frases. Cada personaje tiene " + rules.optInt("cluesPerCharacter", 4) + " frases (pistas).");
        gui.appendOutput("Escribe ayuda para ver los comandos.");
        gui.appendOutput(">> " + payload.optString("prompt", "Escribe tu nombre."));
        gui.setStatus("Conectado a " + host + ":" + port + "  |  Escribe tu nombre");
    }

    private void onGreeting(JSONObject payload) {
        state = State.READY;
        player = payload.optString("player");
        gui.appendOutput(payload.optString("message"));
        printLeaderboard(payload.optJSONArray("leaderboard"));
        gui.appendOutput(">> " + payload.optString("prompt"));
        refreshStatus();
    }

    private void onQuestion(JSONObject payload) {
        state = State.PLAYING;
        updateScore(payload);
        String quote = payload.optString("quote");
        String badge = "PISTA " + payload.optInt("clue") + " DE " + payload.optInt("totalClues", 4);
        showImage(payload, quote, badge);
        gui.appendOutput("");
        gui.appendOutput(payload.optString("message"));
        gui.appendOutput("Personaje #" + payload.optInt("round") + " | " + badge.toLowerCase(Locale.ROOT)
                + ": «" + quote + "»");
        gui.appendOutput(">> ¿Quién lo dijo? (more = otra frase, next = otro personaje)");
        if (!countdown.isRunning()) {
            countdown.start();
        }
        refreshStatus();
    }

    private void onGuessResult(JSONObject payload) {
        updateScore(payload);
        String prefix = payload.optBoolean("correct") ? "[OK] " : "[X] ";
        gui.appendOutput(prefix + payload.optString("message"));
        refreshStatus();
    }

    private void onGameOver(JSONObject payload) {
        state = State.GAME_OVER;
        countdown.stop();
        boolean won = "win".equals(payload.optString("result"));
        points = payload.optInt("points", points);
        correctCount = payload.optInt("correctCount", correctCount);
        showImage(payload, null, null);
        gui.appendOutput("");
        gui.appendOutput(won ? "================  ¡GANASTE!  ================"
                             : "================  DERROTA  ================");
        gui.appendOutput(payload.optString("message"));
        if (!won && payload.has("character")) {
            gui.appendOutput("La última frase era de: " + payload.optString("character") + " ("
                    + payload.optString("film") + ").");
        }
        gui.appendOutput("Puntos de la partida: " + points + (payload.optInt("bonus") > 0
                ? " (incluye bono de " + payload.optInt("bonus") + ")" : "")
                + " | Posición en el marcador: " + payload.optInt("rank")
                + (payload.optBoolean("newRecord") ? " | ¡Nuevo récord personal!" : ""));
        printLeaderboard(payload.optJSONArray("leaderboard"));
        gui.appendOutput(">> " + payload.optString("prompt"));
        gui.setStatus("Jugador: " + player + "  |  Partida terminada  |  Puntos: " + points
                + "  |  ¿Otra partida? (si/no)");
    }

    private void onBye(JSONObject payload) {
        state = State.DISCONNECTED;
        countdown.stop();
        if (connection != null) {
            connection.close();
        }
        gui.appendOutput("");
        gui.appendOutput(payload.optString("message"));
        gui.appendOutput("El servidor cerró la conexión. Puedes cerrar la ventana o escribir reconectar.");
        gui.setStatus("Sesión terminada");
    }

    private void onError(JSONObject payload) {
        gui.appendOutput("[!] Error " + payload.optString("code") + ": " + payload.optString("message"));
        if ("SERVER_BUSY".equals(payload.optString("code"))) {
            state = State.DISCONNECTED;
        }
    }

    // ------------------------------------------------------------------
    // Apoyo para mostrar información
    // ------------------------------------------------------------------

    /** Decodifica la imagen del payload y la muestra (con la frase encima si se indica). */
    private void showImage(JSONObject payload, String quote, String badge) {
        BufferedImage image = null;
        String base64 = payload.optString("image", null);
        if (base64 != null) {
            try {
                image = ImageCodec.decode(base64);
            } catch (IOException e) {
                gui.appendOutput("[!] No se pudo mostrar la imagen recibida: " + e.getMessage());
            }
        }
        if (quote != null) {
            gui.showImage(CardRenderer.quoteCard(image, quote, badge));
        } else if (image != null) {
            gui.showImage(GridMaker.resize(image, ClientGui.IMAGE_WIDTH, ClientGui.IMAGE_HEIGHT));
        }
    }

    private void updateScore(JSONObject payload) {
        points = payload.optInt("points", points);
        correctCount = payload.optInt("correctCount", correctCount);
        target = payload.optInt("target", target);
        if (payload.has("remainingMs")) {
            deadlineMillis = System.currentTimeMillis() + payload.optLong("remainingMs");
        }
    }

    /** Actualiza la barra de estado; durante la partida muestra la cuenta regresiva. */
    private void refreshStatus() {
        if (state == State.PLAYING) {
            long remaining = Math.max(0, deadlineMillis - System.currentTimeMillis());
            long seconds = (remaining + 999) / 1000;
            gui.setStatus(String.format(Locale.ROOT, "Jugador: %s  |  Puntos: %d  |  Aciertos: %d/%d  |  Tiempo: %d:%02d",
                    player, points, correctCount, target, seconds / 60, seconds % 60));
        } else if (state == State.READY) {
            gui.setStatus("Jugador: " + player + "  |  Escribe start para jugar");
        }
    }

    private void printLeaderboard(JSONArray entries) {
        String border = "+----+----------------------+-------+-----------+----------+";
        gui.appendOutput(border);
        gui.appendOutput("| #  | Jugador              | Mejor | Victorias | Partidas |");
        gui.appendOutput(border);
        if (entries == null || entries.isEmpty()) {
            String empty = "(todavía no hay partidas registradas)";
            gui.appendOutput("|    | " + String.format("%-" + (border.length() - 9) + "s", empty) + " |");
        } else {
            for (int i = 0; i < entries.length(); i++) {
                JSONObject e = entries.getJSONObject(i);
                gui.appendOutput(String.format(Locale.ROOT, "| %-2d | %-20s | %5d | %9d | %8d |",
                        e.optInt("rank"), cut(e.optString("name"), 20), e.optInt("bestScore"),
                        e.optInt("wins"), e.optInt("gamesPlayed")));
            }
        }
        gui.appendOutput(border);
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
