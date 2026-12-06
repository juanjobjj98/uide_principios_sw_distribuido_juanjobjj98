package tcp.server;

import java.nio.file.Path;

/**
 * Configuración del servidor TCP.
 *
 * <p>Los valores por defecto cumplen el enunciado (puerto 8080, 1 minuto y 3 frases).
 * Se pueden cambiar desde Gradle para hacer pruebas, por ejemplo
 * {@code gradlew :tcp:runServer -Pseconds=30 -Ptarget=2}.</p>
 *
 * @param port              puerto TCP en el que escucha el servidor
 * @param gameMillis        duración de una partida en milisegundos
 * @param target            frases distintas que hay que acertar para ganar
 * @param maxClients        clientes atendidos al mismo tiempo
 * @param idleTimeoutMillis tiempo sin mensajes (fuera de una partida) antes de cerrar la sesión
 * @param baseDir           carpeta raíz del proyecto (contiene img/ y data/)
 */
public record GameConfig(int port, long gameMillis, int target, int maxClients,
                         long idleTimeoutMillis, Path baseDir) {

    /** Puerto por defecto exigido por el enunciado. */
    public static final int DEFAULT_PORT = 8080;

    /** Cantidad de jugadores que se envían en el marcador. */
    public static final int LEADERBOARD_SIZE = 10;

    /**
     * Lee la configuración de las propiedades del sistema que define Gradle.
     *
     * @param port puerto ya validado
     * @return configuración del servidor
     */
    public static GameConfig fromSystemProperties(int port) {
        int seconds = intProperty("game.seconds", 60, 5, 3600);
        int target = intProperty("game.target", 3, 1, 20);
        int maxClients = intProperty("game.maxClients", 5, 1, 100);
        return new GameConfig(port, seconds * 1000L, target, maxClients, 5 * 60 * 1000L,
                Path.of("").toAbsolutePath());
    }

    /** Lee una propiedad entera; si falta o es inválida usa el valor por defecto. */
    private static int intProperty(String name, int defaultValue, int min, int max) {
        try {
            int value = Integer.parseInt(System.getProperty(name, String.valueOf(defaultValue)).trim());
            return Math.max(min, Math.min(max, value));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** @return duración de la partida en segundos */
    public int gameSeconds() {
        return (int) (gameMillis / 1000);
    }

    /** @return ruta del archivo de personajes */
    public Path charactersFile() {
        return baseDir.resolve("data").resolve("characters.json");
    }

    /** @return ruta del archivo del marcador persistente */
    public Path leaderboardFile() {
        return baseDir.resolve("data").resolve("leaderboard.json");
    }
}
