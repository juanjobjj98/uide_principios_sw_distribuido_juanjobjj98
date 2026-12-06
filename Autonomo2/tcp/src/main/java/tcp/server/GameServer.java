package tcp.server;

import java.io.IOException;
import java.net.BindException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import common.net.JsonUtils;
import common.net.NetworkUtils;
import common.protocol.ErrorCode;
import common.protocol.Message;
import common.util.Log;

/**
 * Servidor TCP del juego "¿Quién lo dijo?".
 *
 * <p><b>Ejecución:</b> {@code gradlew :tcp:runServer} (puerto 8080) o
 * {@code gradlew :tcp:runServer -Pport=9000}.</p>
 *
 * <p><b>Funcionamiento:</b></p>
 * <ol>
 *   <li>Carga los personajes ({@code data/characters.json}), las imágenes ({@code img/}) y
 *       el marcador persistente ({@code data/leaderboard.json}).</li>
 *   <li>Abre un {@link ServerSocket} en todas las interfaces de red (0.0.0.0), de modo que
 *       se puede conectar desde el mismo equipo (localhost) o desde otro equipo o máquina
 *       virtual usando la IP del servidor.</li>
 *   <li>Por cada conexión aceptada crea una {@link ClientSession} que se ejecuta en su propio
 *       hilo. Así, cuando un jugador termina, el servidor queda disponible para el siguiente
 *       y un cliente lento no bloquea a los demás. Si se supera el máximo de clientes
 *       simultáneos, responde el error {@code SERVER_BUSY} y cierra esa conexión.</li>
 * </ol>
 */
public final class GameServer {

    private static final String TAG = "TCP-SERVIDOR";

    private GameServer() {
        // Solo método main.
    }

    /**
     * Punto de entrada.
     *
     * @param args {@code [puerto]} (8080 si no se indica)
     */
    public static void main(String[] args) {
        int port = parsePort(args.length > 0 ? args[0] : null);
        GameConfig config = GameConfig.fromSystemProperties(port);

        CharacterCatalog catalog;
        try {
            catalog = CharacterCatalog.load(config.charactersFile(), config.baseDir());
        } catch (IOException e) {
            Log.error(TAG, e.getMessage());
            Log.error(TAG, "Ejecuta el servidor desde la carpeta del proyecto (gradlew :tcp:runServer).");
            System.exit(1);
            return;
        }
        GameAssets assets = GameAssets.load(config.baseDir(), catalog);
        Leaderboard leaderboard = Leaderboard.open(config.leaderboardFile());

        Log.info(TAG, "Personajes cargados: " + catalog.size() + " (4 frases cada uno). Partida: "
                + config.gameSeconds() + " s, meta " + config.target() + " aciertos.");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Log.info(TAG, "Servidor detenido.")));

        try (ServerSocket server = new ServerSocket(port)) {
            Log.info(TAG, "Servidor TCP escuchando en el puerto " + port + " (todas las interfaces).");
            Log.info(TAG, "Direcciones IPv4 de este equipo: " + String.join(", ", localAddresses()));
            Log.info(TAG, "Esperando clientes... (Ctrl+C para detener)");
            acceptLoop(server, config, catalog, assets, leaderboard);
        } catch (BindException e) {
            Log.error(TAG, "El puerto " + port + " ya está en uso. Cierra el otro servidor o usa -Pport=<otro>.");
            System.exit(2);
        } catch (IOException e) {
            Log.error(TAG, "No se pudo iniciar el servidor: " + e.getMessage());
            System.exit(3);
        }
    }

    /** Acepta conexiones indefinidamente y atiende cada una en su propio hilo. */
    private static void acceptLoop(ServerSocket server, GameConfig config, CharacterCatalog catalog,
                                   GameAssets assets, Leaderboard leaderboard) throws IOException {
        ExecutorService pool = Executors.newCachedThreadPool();
        AtomicInteger active = new AtomicInteger();
        while (true) {
            Socket socket = server.accept();
            if (active.get() >= config.maxClients()) {
                rejectBusy(socket, config.maxClients());
                continue;
            }
            int now = active.incrementAndGet();
            Log.info(TAG, "Clientes activos: " + now + " de " + config.maxClients() + ".");
            pool.execute(() -> {
                try {
                    new ClientSession(socket, config, catalog, assets, leaderboard).run();
                } finally {
                    Log.info(TAG, "Clientes activos: " + active.decrementAndGet() + ".");
                }
            });
        }
    }

    /** Responde SERVER_BUSY y cierra la conexión cuando se alcanzó el máximo de clientes. */
    private static void rejectBusy(Socket socket, int max) {
        try (socket) {
            Log.info(TAG, "Conexión rechazada de " + socket.getRemoteSocketAddress()
                    + ": máximo de " + max + " clientes alcanzado.");
            NetworkUtils.send(socket.getOutputStream(), JsonUtils.toByteArray(
                    Message.error(1, null, ErrorCode.SERVER_BUSY, null, null)));
        } catch (IOException ignored) {
            // El cliente ya se desconectó.
        }
    }

    /** Lista las IPv4 del equipo (excepto loopback) para saber a qué IP debe conectarse el cliente. */
    private static List<String> localAddresses() {
        List<String> result = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address) {
                        result.add(address.getHostAddress() + " (" + nic.getName() + ")");
                    }
                }
            }
        } catch (SocketException e) {
            result.add("no disponible");
        }
        if (result.isEmpty()) {
            result.add("solo localhost");
        }
        return result;
    }

    /** Valida el puerto recibido; si falta o es inválido usa 8080. */
    static int parsePort(String value) {
        if (value == null || value.isBlank()) {
            return GameConfig.DEFAULT_PORT;
        }
        try {
            int port = Integer.parseInt(value.trim());
            if (port >= 1 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException ignored) {
            // Se informa abajo.
        }
        Log.error(TAG, "Puerto inválido \"" + value + "\"; se usa " + GameConfig.DEFAULT_PORT + ".");
        return GameConfig.DEFAULT_PORT;
    }
}
