package udp.client;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.PortUnreachableException;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.function.Consumer;

import org.json.JSONObject;

import common.net.JsonUtils;
import common.protocol.Message;
import common.protocol.ProtocolException;

/**
 * Envía una solicitud por UDP y espera su respuesta, con tiempo límite y reintentos.
 *
 * <p>UDP no garantiza la entrega: un datagrama (la solicitud o la respuesta) se puede
 * perder sin aviso. Por eso el cliente espera {@value #TIMEOUT_MS} ms y, si no llega
 * respuesta, retransmite la misma solicitud (mismo {@code seq}) hasta
 * {@value #MAX_ATTEMPTS} veces. Las respuestas cuyo {@code replyTo} no coincide con la
 * solicitud actual (por ejemplo, la respuesta tardía de un intento anterior) se descartan.</p>
 */
final class UdpRequester implements AutoCloseable {

    /** Espera máxima por cada intento. */
    static final int TIMEOUT_MS = 2_000;

    /** Cantidad máxima de envíos de una misma solicitud. */
    static final int MAX_ATTEMPTS = 3;

    /** Búfer de recepción: el máximo de datos de un datagrama UDP. */
    private static final int BUFFER_BYTES = 65_535;

    /** La solicitud no obtuvo respuesta después de todos los reintentos. */
    static final class NoResponseException extends IOException {
        private static final long serialVersionUID = 1L;

        NoResponseException(String message) {
            super(message);
        }
    }

    private final DatagramSocket socket;
    private final InetSocketAddress server;
    private int seq;

    /**
     * Crea el socket UDP del cliente.
     *
     * @param host nombre o IP del servidor
     * @param port puerto UDP del servidor
     * @throws IOException si no se puede crear el socket
     */
    UdpRequester(String host, int port) throws IOException {
        this.server = new InetSocketAddress(host, port);
        if (server.isUnresolved()) {
            throw new IOException("No se pudo resolver el nombre del servidor: " + host);
        }
        this.socket = new DatagramSocket();
        // "Conectar" un socket UDP no crea una conexión: solo fija el destino y hace que se
        // ignoren datagramas de otros remitentes. Además permite detectar "puerto inalcanzable".
        this.socket.connect(server);
    }

    /**
     * Envía una solicitud y devuelve la respuesta del servidor.
     *
     * @param type     tipo de mensaje
     * @param payload  contenido
     * @param progress recibe mensajes de avance para mostrarlos al usuario
     * @return respuesta (tipo "image" o "error")
     * @throws NoResponseException si no hubo respuesta después de {@value #MAX_ATTEMPTS} intentos
     * @throws IOException         si falla el envío
     */
    JSONObject request(String type, JSONObject payload, Consumer<String> progress) throws IOException {
        int requestSeq = ++seq;
        byte[] bytes = JsonUtils.toByteArray(Message.build(type, requestSeq, null, payload));
        byte[] buffer = new byte[BUFFER_BYTES];

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            socket.send(new DatagramPacket(bytes, bytes.length));
            progress.accept("Intento " + attempt + "/" + MAX_ATTEMPTS + ": datagrama enviado (" + bytes.length
                    + " bytes) a " + server.getAddress().getHostAddress() + ":" + server.getPort() + ".");
            long deadline = System.currentTimeMillis() + TIMEOUT_MS;
            try {
                while (true) {
                    long wait = deadline - System.currentTimeMillis();
                    if (wait <= 0) {
                        throw new SocketTimeoutException();
                    }
                    socket.setSoTimeout((int) wait);
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    JSONObject response;
                    try {
                        response = Message.parse(Arrays.copyOf(packet.getData(), packet.getLength()));
                    } catch (ProtocolException e) {
                        progress.accept("Se descartó un datagrama inválido: " + e.getMessage());
                        continue;
                    }
                    Integer replyTo = Message.replyTo(response);
                    if (replyTo != null && replyTo != requestSeq) {
                        progress.accept("Se descartó una respuesta tardía (replyTo=" + replyTo + ").");
                        continue;
                    }
                    progress.accept("Respuesta recibida (" + packet.getLength() + " bytes).");
                    return response;
                }
            } catch (SocketTimeoutException e) {
                progress.accept("Sin respuesta en " + (TIMEOUT_MS / 1000) + " s.");
            } catch (PortUnreachableException e) {
                progress.accept("El equipo destino indicó \"puerto inalcanzable\" (¿el servidor UDP está apagado?).");
                sleepQuietly(TIMEOUT_MS);
            }
        }
        throw new NoResponseException("El servidor UDP no respondió después de " + MAX_ATTEMPTS + " intentos.");
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        socket.close();
    }
}
