package common.util;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Conversión de imágenes para enviarlas dentro de mensajes JSON.
 *
 * <p>JSON solo transporta texto, por eso las imágenes viajan codificadas en Base64
 * (cada 3 bytes de la imagen se convierten en 4 caracteres de texto).</p>
 */
public final class ImageCodec {

    private ImageCodec() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Lee un archivo de imagen y lo devuelve codificado en Base64, sin decodificarlo
     * (el servidor no necesita dibujar la imagen, solo enviarla).
     *
     * @param file ruta del archivo
     * @return contenido del archivo en Base64
     * @throws IOException si el archivo no existe o no se puede leer
     */
    public static String encodeFile(Path file) throws IOException {
        return Base64.getEncoder().encodeToString(Files.readAllBytes(file));
    }

    /**
     * Convierte bytes a Base64.
     *
     * @param bytes bytes de la imagen
     * @return texto Base64
     */
    public static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * Decodifica una imagen recibida en Base64.
     *
     * @param base64 texto Base64 recibido en el payload
     * @return imagen lista para mostrarse
     * @throws IOException si el texto no es Base64 válido o no contiene una imagen
     */
    public static BufferedImage decode(String base64) throws IOException {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new IOException("La imagen recibida no está en Base64 válido", e);
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("Los datos recibidos no corresponden a un formato de imagen conocido");
        }
        return image;
    }

    /**
     * Lee una imagen desde un archivo.
     *
     * @param file ruta del archivo
     * @return imagen leída
     * @throws IOException si el archivo no existe o no es una imagen
     */
    public static BufferedImage read(Path file) throws IOException {
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException("El archivo no es una imagen válida: " + file);
        }
        return image;
    }

    /**
     * Codifica una imagen como JPEG con la calidad indicada. Se usa en UDP para que la
     * respuesta quepa en un solo datagrama.
     *
     * @param image   imagen original
     * @param quality calidad entre 0.0 y 1.0
     * @return bytes JPEG
     * @throws IOException si no hay un codificador JPEG disponible
     */
    public static byte[] toJpeg(BufferedImage image, float quality) throws IOException {
        // JPEG no admite transparencia: se dibuja sobre un lienzo RGB.
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            throw new IOException("No hay un codificador JPEG disponible");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(Math.max(0.05f, Math.min(1f, quality)));
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /**
     * Escala una imagen al ancho indicado conservando la proporción.
     *
     * @param image imagen original
     * @param width nuevo ancho en píxeles
     * @return imagen escalada
     */
    public static BufferedImage scaleToWidth(BufferedImage image, int width) {
        int height = Math.max(1, Math.round(image.getHeight() * (width / (float) image.getWidth())));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        return scaled;
    }
}
