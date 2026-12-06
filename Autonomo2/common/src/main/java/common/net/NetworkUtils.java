package common.net;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;

/**
 * Envío y recepción de mensajes sobre un flujo TCP usando enmarcado por longitud explícita.
 *
 * <p><b>Origen:</b> clase {@code NetworkUtils} del archivo anexo Starter-2-1
 * (activity1, paquete {@code taskone}), adaptada para este proyecto.</p>
 *
 * <p><b>Formato de cada mensaje en el flujo TCP</b> (TCP entrega un flujo de bytes sin
 * fronteras, por eso cada mensaje se "enmarca"):</p>
 * <pre>
 *  +----------------------------+-------------------------------------+
 *  | longitud: 4 bytes (int)    | contenido: "longitud" bytes (JSON)  |
 *  | big-endian (orden de red)  | texto UTF-8                          |
 *  +----------------------------+-------------------------------------+
 * </pre>
 *
 * <p><b>Modificaciones respecto al código base:</b></p>
 * <ul>
 *   <li>La lectura usa un ciclo hasta completar los bytes pedidos ({@link #readFully}).
 *       El código base hacía un solo {@code read()}, que en TCP puede devolver menos bytes
 *       de los solicitados (frecuente con imágenes) y perdía el mensaje.</li>
 *   <li>Se valida la longitud recibida (no negativa y como máximo {@link #MAX_MESSAGE_BYTES})
 *       para que un encabezado corrupto no reserve memoria sin límite.</li>
 *   <li>Si el otro extremo cierra la conexión se lanza {@link EOFException} en lugar de
 *       devolver un arreglo vacío.</li>
 *   <li>Se agregó {@link #receive(Socket, InputStream, int)}, que espera el inicio de un
 *       mensaje con un tiempo límite; el servidor la usa para el temporizador del juego.</li>
 * </ul>
 */
public final class NetworkUtils {

    /** Tamaño máximo aceptado para un mensaje: 8 MB. */
    public static final int MAX_MESSAGE_BYTES = 8 * 1024 * 1024;

    /** Tiempo máximo para terminar de leer un mensaje que ya empezó a llegar. */
    public static final int MESSAGE_READ_TIMEOUT_MS = 10_000;

    private NetworkUtils() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Convierte un entero a 4 bytes en orden big-endian (orden de bytes de red).
     * Código base: https://mkyong.com/java/java-convert-byte-to-int-and-vice-versa/
     *
     * @param data entero a convertir
     * @return arreglo de 4 bytes
     */
    public static byte[] intToBytes(final int data) {
        return new byte[] {
            (byte) ((data >> 24) & 0xff), (byte) ((data >> 16) & 0xff),
            (byte) ((data >> 8) & 0xff), (byte) (data & 0xff),
        };
    }

    /**
     * Convierte 4 bytes en orden big-endian a un entero.
     *
     * @param bytes arreglo de al menos 4 bytes
     * @return entero representado
     */
    public static int bytesToInt(byte[] bytes) {
        return ((bytes[0] & 0xFF) << 24) | ((bytes[1] & 0xFF) << 16)
                | ((bytes[2] & 0xFF) << 8) | (bytes[3] & 0xFF);
    }

    /**
     * Envía un mensaje: primero 4 bytes con su longitud y luego el contenido.
     *
     * @param out   flujo de salida del socket
     * @param bytes contenido del mensaje
     * @throws IOException si el mensaje es demasiado grande o falla la escritura
     */
    public static void send(OutputStream out, byte... bytes) throws IOException {
        if (bytes.length > MAX_MESSAGE_BYTES) {
            throw new IOException("Mensaje demasiado grande para enviarlo: " + bytes.length + " bytes");
        }
        out.write(intToBytes(bytes.length));
        out.write(bytes);
        out.flush();
    }

    /**
     * Recibe un mensaje completo (bloquea hasta que llegue).
     *
     * @param in flujo de entrada del socket
     * @return contenido del mensaje
     * @throws EOFException          si el otro extremo cerró la conexión
     * @throws InvalidFrameException si el encabezado indica una longitud inválida
     * @throws IOException           si falla la lectura
     */
    public static byte[] receive(InputStream in) throws IOException {
        byte[] header = new byte[4];
        readFully(in, header, 0);
        return readBody(in, header);
    }

    /**
     * Espera el inicio de un mensaje durante {@code waitMillis} milisegundos como máximo.
     *
     * <p>Solo el primer byte se espera con ese tiempo límite: si vence, todavía no se ha
     * consumido nada del flujo y el método devuelve {@code null} sin desincronizar el
     * enmarcado. Una vez que el mensaje empezó a llegar, el resto se lee con un límite
     * holgado ({@link #MESSAGE_READ_TIMEOUT_MS}).</p>
     *
     * @param socket     socket de la conexión (para ajustar SO_TIMEOUT)
     * @param in         flujo de entrada del socket
     * @param waitMillis milisegundos a esperar el inicio del mensaje (mínimo 1)
     * @return contenido del mensaje o {@code null} si no llegó nada a tiempo
     * @throws EOFException          si el otro extremo cerró la conexión
     * @throws InvalidFrameException si el encabezado indica una longitud inválida
     * @throws IOException           si falla la lectura
     */
    public static byte[] receive(Socket socket, InputStream in, int waitMillis) throws IOException {
        socket.setSoTimeout(Math.max(1, waitMillis));
        int first;
        try {
            first = in.read();
        } catch (SocketTimeoutException timeout) {
            return null;
        }
        if (first == -1) {
            throw new EOFException("El otro extremo cerró la conexión");
        }
        socket.setSoTimeout(MESSAGE_READ_TIMEOUT_MS);
        byte[] header = new byte[4];
        header[0] = (byte) first;
        readFully(in, header, 1);
        return readBody(in, header);
    }

    /**
     * El encabezado de 4 bytes indica una longitud imposible (negativa o mayor que el
     * máximo). Después de este error el flujo queda desincronizado y la conexión debe cerrarse.
     */
    public static final class InvalidFrameException extends IOException {
        private static final long serialVersionUID = 1L;

        /**
         * @param message descripción del problema
         */
        public InvalidFrameException(String message) {
            super(message);
        }
    }

    /** Lee el contenido cuya longitud viene en los 4 bytes del encabezado. */
    private static byte[] readBody(InputStream in, byte[] header) throws IOException {
        int length = bytesToInt(header);
        if (length < 0 || length > MAX_MESSAGE_BYTES) {
            throw new InvalidFrameException("Longitud de mensaje inválida: " + length
                    + " bytes (máximo " + MAX_MESSAGE_BYTES + ")");
        }
        byte[] body = new byte[length];
        readFully(in, body, 0);
        return body;
    }

    /**
     * Lee bytes hasta llenar el arreglo desde la posición indicada. En TCP un solo
     * {@code read()} puede devolver menos bytes de los pedidos, por eso se repite.
     */
    private static void readFully(InputStream in, byte[] buffer, int offset) throws IOException {
        int position = offset;
        while (position < buffer.length) {
            int read = in.read(buffer, position, buffer.length - position);
            if (read == -1) {
                throw new EOFException("El otro extremo cerró la conexión");
            }
            position += read;
        }
    }
}
