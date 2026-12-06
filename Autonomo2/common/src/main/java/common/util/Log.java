package common.util;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Registro (log) mínimo para la consola.
 *
 * <p>Cada línea lleva la hora y el componente que la escribe, por ejemplo:
 * {@code [21:30:05] [TCP-SERVIDOR] Cliente conectado desde /172.24.80.1:51514}.
 * Así se puede seguir en el video qué hace el servidor en cada momento.</p>
 */
public final class Log {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Log() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Escribe un mensaje informativo en la salida estándar.
     *
     * @param component nombre corto del componente (TCP-SERVIDOR, UDP-CLIENTE, etc.)
     * @param message   texto del mensaje
     */
    public static synchronized void info(String component, String message) {
        System.out.println("[" + LocalTime.now().format(HOUR) + "] [" + component + "] " + message);
    }

    /**
     * Escribe un mensaje de error en la salida de errores.
     *
     * @param component nombre corto del componente
     * @param message   texto del mensaje
     */
    public static synchronized void error(String component, String message) {
        System.err.println("[" + LocalTime.now().format(HOUR) + "] [" + component + "] ERROR: " + message);
    }
}
