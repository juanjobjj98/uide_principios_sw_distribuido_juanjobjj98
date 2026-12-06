package udp.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Locale;

import javax.swing.SwingUtilities;

import org.json.JSONObject;

import common.gui.CardRenderer;
import common.gui.ClientGui;
import common.net.JsonUtils;
import common.protocol.Message;
import common.util.ImageCodec;

/**
 * Cliente UDP (versión reducida) con la misma interfaz gráfica del código base.
 *
 * <p><b>Ejecución:</b> {@code gradlew :udp:runClient} (localhost:8080) o
 * {@code gradlew :udp:runClient -Phost=<IP del servidor> -Pport=8080}.</p>
 *
 * <p>El usuario escribe su nombre; el cliente lo envía en un datagrama JSON de tipo
 * {@code name} y muestra la imagen que responde el servidor, con un saludo encima. Cada
 * envío es independiente (UDP no establece conexión), por lo que se pueden probar varios
 * nombres seguidos.</p>
 */
public final class UdpImageClient implements ClientGui.InputListener {

    private final String host;
    private final int port;
    private final ClientGui gui;
    private UdpRequester requester;
    private volatile boolean busy;
    private boolean debug;

    private UdpImageClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.gui = new ClientGui("¿Quién lo dijo? - Cliente UDP (" + host + ":" + port + ")");
        this.gui.setInputListener(this);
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
        SwingUtilities.invokeLater(() -> new UdpImageClient(host, finalPort).start());
    }

    private void start() {
        gui.showImage(CardRenderer.captionCard(null, "Cliente UDP", "Escribe tu nombre y presiona Enter"));
        gui.show();
        gui.setStatus("Servidor UDP: " + host + ":" + port + "  |  UDP no establece conexión");
        gui.appendOutput("Cliente UDP listo. El servidor responde con una imagen asociada a tu nombre.");
        gui.appendOutput("UDP no establece conexión: cada nombre viaja en un datagrama independiente.");
        gui.appendOutput("Si no hay respuesta en " + (UdpRequester.TIMEOUT_MS / 1000) + " s se retransmite (máximo "
                + UdpRequester.MAX_ATTEMPTS + " intentos). Escribe /debug para ver el JSON.");
        gui.appendOutput(">> Escribe tu nombre:");
        try {
            requester = new UdpRequester(host, port);
        } catch (IOException e) {
            gui.appendOutput("[!] No se pudo preparar el socket UDP: " + e.getMessage());
            gui.setInputEnabled(false);
        }
    }

    @Override
    public void onInput(String text) {
        if (text.equalsIgnoreCase("/debug")) {
            debug = !debug;
            gui.appendOutput("Modo depuración " + (debug ? "activado." : "desactivado."));
            return;
        }
        if (requester == null) {
            gui.appendOutput("[!] El socket UDP no está disponible.");
            return;
        }
        if (busy) {
            gui.appendOutput("Espera la respuesta de la solicitud anterior.");
            return;
        }
        busy = true;
        gui.setInputEnabled(false);
        JSONObject payload = new JSONObject().put("name", text);
        if (debug) {
            gui.appendOutput("-> payload " + payload);
        }
        // La espera (hasta 3 x 2 s) se hace fuera del hilo de Swing para no congelar la ventana.
        Thread worker = new Thread(() -> {
            try {
                JSONObject response = requester.request("name", payload, gui::appendOutput);
                SwingUtilities.invokeLater(() -> show(response));
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    gui.appendOutput("[!] " + e.getMessage());
                    gui.appendOutput("    Verifica que el servidor UDP esté iniciado y que la IP y el puerto sean correctos.");
                });
            } finally {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    gui.setInputEnabled(true);
                });
            }
        }, "solicitud-udp");
        worker.setDaemon(true);
        worker.start();
    }

    /** Muestra la imagen recibida o el error informado por el servidor. */
    private void show(JSONObject response) {
        if (debug) {
            gui.appendOutput("<- " + JsonUtils.summarize(response));
        }
        JSONObject payload = Message.payload(response);
        if (Message.TYPE_ERROR.equals(Message.type(response))) {
            gui.appendOutput("[!] Error " + payload.optString("code") + ": " + payload.optString("message"));
            return;
        }
        BufferedImage image = null;
        try {
            image = ImageCodec.decode(payload.optString("image", ""));
        } catch (IOException e) {
            gui.appendOutput("[!] La imagen recibida no se pudo decodificar: " + e.getMessage());
        }
        String name = payload.optString("name");
        String detail = String.format(Locale.ROOT, "Imagen %s  |  %.1f KB recibidos por UDP",
                payload.optString("imageId"), payload.optInt("imageBytes") / 1024.0);
        gui.showImage(CardRenderer.captionCard(image, "¡Hola, " + name + "!", detail));
        gui.appendOutput("[OK] " + payload.optString("message") + " (" + detail + ")");
        gui.appendOutput(">> Escribe otro nombre o cierra la ventana.");
    }

    @Override
    public void onClose() {
        if (requester != null) {
            requester.close();
        }
        System.exit(0);
    }
}
