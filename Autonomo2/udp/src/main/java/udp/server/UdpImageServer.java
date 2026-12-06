package udp.server;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import org.json.JSONObject;

import common.net.JsonUtils;
import common.protocol.ErrorCode;
import common.protocol.Message;
import common.protocol.ProtocolException;
import common.util.ImageCodec;
import common.util.Log;
import common.util.TextUtils;

/**
 * Servidor UDP (versión reducida): recibe un nombre y responde con una imagen asociada.
 *
 * <p><b>Ejecución:</b> {@code gradlew :udp:runServer} (puerto 8080) o
 * {@code gradlew :udp:runServer -Pport=9000}.</p>
 *
 * <p><b>Intercambio</b> (un datagrama de ida y uno de vuelta, sin conexión):</p>
 * <pre>
 *  cliente -> servidor: {"header":{"protocol":"QLD","version":1,"type":"name","seq":1},
 *                        "payload":{"name":"JJ"}}
 *  servidor -> cliente: {"header":{...,"type":"image","seq":1,"replyTo":1},
 *                        "payload":{"name":"JJ","message":"...","imageId":"avatar-3",
 *                                   "imageFormat":"jpg","imageBytes":21500,"image":"&lt;Base64&gt;"}}
 * </pre>
 *
 * <p><b>Imagen asociada al nombre:</b> se elige con una suma de verificación (CRC32) del
 * nombre normalizado, por lo que el mismo nombre recibe siempre la misma imagen.</p>
 *
 * <p><b>Límite de tamaño:</b> un datagrama UDP sobre IPv4 admite como máximo 65 507 bytes
 * de datos. Si la respuesta no cabe, el servidor vuelve a comprimir la imagen (menor
 * calidad JPEG y menor tamaño) hasta que quepa; si aun así no cabe, responde con el error
 * {@code MESSAGE_TOO_LARGE}.</p>
 *
 * <p>El servidor no guarda estado entre datagramas: cada solicitud se atiende por separado.</p>
 */
public final class UdpImageServer {

    private static final String TAG = "UDP-SERVIDOR";

    /** Puerto por defecto exigido por el enunciado. */
    public static final int DEFAULT_PORT = 8080;

    /** Máximo de datos en un datagrama UDP sobre IPv4 (65 535 - 8 de UDP - 20 de IP). */
    public static final int MAX_DATAGRAM_BYTES = 65_507;

    /** Las solicitudes son pequeñas; algo más grande se rechaza. */
    public static final int MAX_REQUEST_BYTES = 4_096;

    /** Tipo de la solicitud del cliente. */
    public static final String TYPE_NAME = "name";

    /** Tipo de la respuesta del servidor. */
    public static final String TYPE_IMAGE = "image";

    private static final int MAX_NAME_CHARS = 30;

    private final List<Avatar> avatars;
    private int seq;

    /** Imagen disponible para responder. */
    private record Avatar(String id, BufferedImage image, byte[] originalBytes) {
    }

    private UdpImageServer(List<Avatar> avatars) {
        this.avatars = avatars;
    }

    /**
     * Punto de entrada.
     *
     * @param args {@code [puerto]} (8080 si no se indica)
     */
    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0].trim());
            } catch (NumberFormatException e) {
                Log.error(TAG, "Puerto inválido \"" + args[0] + "\"; se usa " + DEFAULT_PORT + ".");
            }
        }
        List<Avatar> avatars;
        try {
            avatars = loadAvatars(Path.of("img", "udp"));
        } catch (IOException e) {
            Log.error(TAG, e.getMessage());
            System.exit(1);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> Log.info(TAG, "Servidor detenido.")));
        new UdpImageServer(avatars).serve(port);
    }

    private static List<Avatar> loadAvatars(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            throw new IOException("No se encuentra la carpeta de imágenes " + folder.toAbsolutePath()
                    + ". Ejecuta el servidor desde la carpeta del proyecto (gradlew :udp:runServer).");
        }
        List<Avatar> list = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".jpg")).sorted().toList()) {
                String name = file.getFileName().toString();
                list.add(new Avatar(name.substring(0, name.lastIndexOf('.')), ImageCodec.read(file),
                        Files.readAllBytes(file)));
            }
        }
        if (list.isEmpty()) {
            throw new IOException("La carpeta " + folder + " no tiene imágenes .jpg.");
        }
        return list;
    }

    /** Recibe datagramas indefinidamente y responde cada uno. */
    private void serve(int port) {
        try (DatagramSocket socket = new DatagramSocket(port)) {
            Log.info(TAG, "Servidor UDP escuchando en el puerto " + port + " (" + avatars.size() + " imágenes disponibles).");
            Log.info(TAG, "Esperando datagramas... (Ctrl+C para detener)");
            // Un byte más que el máximo permite detectar solicitudes demasiado grandes.
            byte[] buffer = new byte[MAX_REQUEST_BYTES + 1];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                handle(socket, packet);
            }
        } catch (BindException e) {
            Log.error(TAG, "El puerto UDP " + port + " ya está en uso. Usa -Pport=<otro>.");
            System.exit(2);
        } catch (IOException e) {
            Log.error(TAG, "Error del socket UDP: " + e.getMessage());
            System.exit(3);
        }
    }

    /** Procesa un datagrama y envía la respuesta (o un error) al remitente. */
    private void handle(DatagramSocket socket, DatagramPacket packet) {
        SocketAddress client = packet.getSocketAddress();
        byte[] data = Arrays.copyOf(packet.getData(), packet.getLength());
        JSONObject response;
        try {
            if (data.length > MAX_REQUEST_BYTES) {
                throw new ProtocolException(ErrorCode.MESSAGE_TOO_LARGE,
                        "La solicitud supera " + MAX_REQUEST_BYTES + " bytes.");
            }
            JSONObject request = Message.parse(data);
            Log.info(TAG, client + " <- (" + data.length + " bytes) " + JsonUtils.summarize(request));
            response = respond(request);
        } catch (ProtocolException e) {
            Log.info(TAG, client + " <- (" + data.length + " bytes, inválido) "
                    + TextUtils.truncate(new String(data, StandardCharsets.UTF_8), 80));
            response = Message.error(++seq, e.replyTo(), e.code(), e.getMessage(), e.requestType());
        } catch (RuntimeException e) {
            Log.error(TAG, "Error inesperado: " + e);
            response = Message.error(++seq, null, ErrorCode.INTERNAL_ERROR, null, null);
        }
        byte[] bytes = JsonUtils.toByteArray(response);
        try {
            socket.send(new DatagramPacket(bytes, bytes.length, client));
            Log.info(TAG, client + " -> (" + bytes.length + " bytes) " + JsonUtils.summarize(response));
        } catch (IOException e) {
            Log.error(TAG, "No se pudo responder a " + client + ": " + e.getMessage());
        }
    }

    /** Construye la respuesta "image" para una solicitud válida. */
    private JSONObject respond(JSONObject request) throws ProtocolException {
        String type = Message.type(request);
        int requestSeq = Message.seq(request);
        if (!TYPE_NAME.equals(type)) {
            throw new ProtocolException(ErrorCode.UNKNOWN_TYPE,
                    "Tipo de mensaje desconocido: \"" + type + "\". El servidor UDP solo acepta \"" + TYPE_NAME + "\".",
                    requestSeq, type);
        }
        String name = Message.requireText(request, "name", MAX_NAME_CHARS);
        Avatar avatar = avatars.get(imageIndexFor(name));

        JSONObject payload = new JSONObject()
                .put("name", name)
                .put("message", "¡Hola, " + name + "! Esta es la imagen asociada a tu nombre.")
                .put("imageId", avatar.id())
                .put("imageFormat", "jpg");
        return fitInDatagram(payload, avatar, requestSeq);
    }

    /**
     * Elige la imagen asociada a un nombre: CRC32 del nombre normalizado (sin mayúsculas,
     * tildes ni espacios extra) módulo la cantidad de imágenes. CRC32 reparte mejor los
     * nombres cortos que {@code String.hashCode()}.
     *
     * @param name nombre recibido
     * @return índice de la imagen
     */
    private int imageIndexFor(String name) {
        CRC32 crc = new CRC32();
        crc.update(TextUtils.normalize(name).getBytes(StandardCharsets.UTF_8));
        return (int) (crc.getValue() % avatars.size());
    }

    /**
     * Arma la respuesta con la imagen original y, si no cabe en un datagrama, la vuelve a
     * comprimir con menor calidad y tamaño.
     */
    private JSONObject fitInDatagram(JSONObject payload, Avatar avatar, int replyTo) throws ProtocolException {
        int responseSeq = ++seq;
        byte[] imageBytes = avatar.originalBytes();
        float[] qualities = {0.80f, 0.65f, 0.50f, 0.35f};
        int width = avatar.image().getWidth();
        for (int attempt = 0; ; attempt++) {
            payload.put("imageBytes", imageBytes.length).put("image", ImageCodec.encode(imageBytes));
            JSONObject response = Message.build(TYPE_IMAGE, responseSeq, replyTo, payload);
            if (JsonUtils.toByteArray(response).length <= MAX_DATAGRAM_BYTES) {
                return response;
            }
            if (attempt >= qualities.length * 2) {
                throw new ProtocolException(ErrorCode.MESSAGE_TOO_LARGE,
                        "La imagen no cabe en un datagrama UDP.", replyTo, TYPE_NAME);
            }
            // Primero se baja la calidad; después también el tamaño.
            float quality = qualities[attempt % qualities.length];
            if (attempt >= qualities.length) {
                width = Math.max(120, (int) (width * 0.8));
            }
            try {
                imageBytes = ImageCodec.toJpeg(ImageCodec.scaleToWidth(avatar.image(), width), quality);
                Log.info(TAG, "Imagen recomprimida para caber en el datagrama: " + imageBytes.length + " bytes.");
            } catch (IOException e) {
                throw new ProtocolException(ErrorCode.INTERNAL_ERROR, "No se pudo comprimir la imagen.", replyTo, TYPE_NAME);
            }
        }
    }
}
