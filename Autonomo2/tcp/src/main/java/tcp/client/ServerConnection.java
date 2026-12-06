package tcp.client;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONObject;

import common.net.JsonUtils;
import common.net.NetworkUtils;
import common.protocol.Message;
import common.protocol.ProtocolException;

/**
 * Conexión TCP del cliente con el servidor.
 *
 * <p>Un hilo lector recibe continuamente los mensajes del servidor y los entrega al
 * {@link Listener}. Esto es necesario porque el servidor también envía mensajes por
 * iniciativa propia (por ejemplo, {@code game_over} cuando se acaba el tiempo), no solo
 * respuestas a lo que escribe el usuario.</p>
 */
final class ServerConnection {

    /** Tiempo máximo para establecer la conexión (saludo de tres vías de TCP). */
    static final int CONNECT_TIMEOUT_MS = 5_000;

    /** Recibe los eventos de la conexión (se invoca desde el hilo lector). */
    interface Listener {
        /** Llegó un mensaje válido del servidor. */
        void onMessage(JSONObject message);

        /** Llegó algo que no respeta el protocolo. */
        void onProtocolError(String detail);

        /** La conexión terminó (cierre normal del servidor o pérdida de la red). */
        void onDisconnected(String reason);
    }

    private final Socket socket;
    private final InputStream in;
    private final OutputStream out;
    private final Listener listener;
    private final AtomicInteger seq = new AtomicInteger();
    private volatile boolean closing;

    private ServerConnection(Socket socket, Listener listener) throws IOException {
        this.socket = socket;
        this.listener = listener;
        this.in = new BufferedInputStream(socket.getInputStream());
        this.out = new BufferedOutputStream(socket.getOutputStream());
    }

    /**
     * Abre la conexión con el servidor.
     *
     * @param host     nombre o IP del servidor
     * @param port     puerto TCP
     * @param listener receptor de eventos
     * @return conexión abierta (el hilo lector se inicia con {@link #startReading()})
     * @throws IOException si el servidor no responde o rechaza la conexión
     */
    static ServerConnection connect(String host, int port, Listener listener) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            return new ServerConnection(socket, listener);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /** Inicia el hilo que lee los mensajes del servidor. */
    void startReading() {
        Thread reader = new Thread(this::readLoop, "lector-servidor");
        reader.setDaemon(true);
        reader.start();
    }

    private void readLoop() {
        try {
            while (!closing) {
                byte[] bytes = NetworkUtils.receive(in);
                try {
                    listener.onMessage(Message.parse(bytes));
                } catch (ProtocolException e) {
                    listener.onProtocolError(e.code() + ": " + e.getMessage());
                }
            }
        } catch (EOFException e) {
            if (!closing) {
                listener.onDisconnected("El servidor cerró la conexión.");
            }
        } catch (IOException e) {
            if (!closing) {
                listener.onDisconnected("Se perdió la conexión con el servidor: " + e.getMessage());
            }
        }
    }

    /**
     * Envía un mensaje del protocolo.
     *
     * @param type    tipo de mensaje
     * @param payload contenido
     * @return mensaje enviado (con su número de secuencia)
     * @throws IOException si la conexión ya no está disponible
     */
    synchronized JSONObject send(String type, JSONObject payload) throws IOException {
        JSONObject message = Message.build(type, seq.incrementAndGet(), null, payload);
        NetworkUtils.send(out, JsonUtils.toByteArray(message));
        return message;
    }

    /**
     * Envía texto arbitrario enmarcado (solo para probar el manejo de errores del
     * servidor, por ejemplo un JSON mal formado).
     *
     * @param text texto a enviar tal cual
     * @throws IOException si la conexión ya no está disponible
     */
    synchronized void sendRaw(String text) throws IOException {
        NetworkUtils.send(out, text.getBytes(StandardCharsets.UTF_8));
    }

    /** @return descripción del servidor, por ejemplo {@code /172.24.80.5:8080} */
    String remoteAddress() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    /** Cierra la conexión sin avisar al usuario (cierre iniciado por el cliente). */
    void close() {
        closing = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Ya estaba cerrada.
        }
    }

    /** @return {@code true} si el socket sigue abierto */
    boolean isOpen() {
        return !closing && !socket.isClosed();
    }
}
