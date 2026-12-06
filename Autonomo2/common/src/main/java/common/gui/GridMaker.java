package common.gui;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.imageio.ImageIO;

/**
 * Utilidades de imágenes: recortar, redimensionar y dividir una imagen en una cuadrícula.
 *
 * <p><b>Origen:</b> código base del curso (ASU SER321, <i>Assignment 3 Starter</i>,
 * clase {@code GridMaker}).</p>
 *
 * <p><b>Uso en el AA2:</b> el cliente usa {@link #resize(BufferedImage, int, int)} para
 * ajustar cada imagen recibida al tamaño del {@link PicturePanel} antes de dibujar la
 * frase encima (ver {@link CardRenderer}).</p>
 *
 * <p><b>Uso por consola (igual que en el código base):</b>
 * {@code gradlew :common:Maker --args="<imagen> <tamaño>"} genera las celdas
 * {@code <imagen>_<fila>_<columna>.jpg} junto a la imagen original.</p>
 *
 * <p><b>Modificaciones:</b> {@code resize} usa interpolación bilineal (la versión base
 * usaba vecino más cercano y la imagen se veía pixelada) y {@code main} vuelve a leer los
 * argumentos de la línea de comandos y valida el tamaño.</p>
 */
public class GridMaker {

    /**
     * Recorta una región de la imagen. Crea una sola celda de la cuadrícula.
     * Fuente: https://javapointers.com/java/java-core/crop-image-java/
     *
     * @param bufferedImage imagen a recortar
     * @param x             coordenada x de la esquina superior izquierda
     * @param y             coordenada y de la esquina superior izquierda
     * @param width         ancho de la región
     * @param height        alto de la región
     * @return imagen recortada
     */
    public static BufferedImage cropImage(BufferedImage bufferedImage, int x, int y, int width, int height) {
        return bufferedImage.getSubimage(x, y, width, height);
    }

    /**
     * Redimensiona una imagen a un tamaño exacto.
     *
     * @param image  imagen a redimensionar
     * @param width  ancho de la imagen resultante
     * @param height alto de la imagen resultante
     * @return imagen redimensionada, o {@code null} si el tamaño no es válido
     */
    public static BufferedImage resize(BufferedImage image, int width, int height) {
        if (width < 1 || height < 1) {
            return null;
        }
        BufferedImage resizedImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = resizedImage.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        return resizedImage;
    }

    /**
     * Divide una imagen en una cuadrícula de N x N y guarda cada celda como JPG.
     *
     * @param args {@code <imagen a dividir> <tamaño N>}
     * @throws IOException si la imagen no se puede leer o escribir
     */
    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.out.println("Uso: gradlew :common:Maker --args=\"<imagen a dividir> <tamano>\"");
            return;
        }
        File file = new File(args[0]);
        if (!file.exists()) {
            System.err.println("No se encuentra el archivo: " + file.getAbsolutePath());
            System.exit(-1);
        }
        int dimension;
        try {
            dimension = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            System.err.println("El tamano debe ser un entero: " + args[1]);
            return;
        }
        if (dimension < 1) {
            System.err.println("El tamano debe ser mayor que cero.");
            return;
        }
        FancyPath path = new FancyPath(file);

        // Lee la imagen y la ajusta para que sea divisible exactamente entre la dimensión.
        BufferedImage img = ImageIO.read(file);
        int divisibleHeight = img.getHeight() - (img.getHeight() % dimension);
        int divisibleWidth = img.getWidth() - (img.getWidth() % dimension);
        img = resize(img, divisibleWidth, divisibleHeight);

        int cellHeight = divisibleHeight / dimension;
        int cellWidth = divisibleWidth / dimension;

        String oldFilename = path.getFilename();
        for (int r = 0; r < dimension; ++r) {
            for (int c = 0; c < dimension; ++c) {
                BufferedImage output = cropImage(img, c * cellWidth, r * cellHeight, cellWidth, cellHeight);
                path.setFilename(oldFilename + "_" + r + "_" + c);
                path.setExtension("jpg");
                ImageIO.write(output, "jpg", new File(path.toString()));
            }
        }
        System.out.println("Dimension de la imagen: " + new Dimension(img.getWidth(), img.getHeight()));
        System.out.println("Dimension de cada celda: " + new Dimension(cellWidth, cellHeight));
    }

    /**
     * Separa una ruta de archivo en carpeta, nombre y extensión para poder modificarla.
     */
    public static class FancyPath {
        private final String folderPath;
        private String filename;
        private String extension;

        /**
         * @param file archivo cuya ruta se analiza
         */
        public FancyPath(File file) {
            String absolutePath = file.getAbsolutePath();
            int lastSeparator = Math.max(absolutePath.lastIndexOf('/'), absolutePath.lastIndexOf('\\'));
            folderPath = absolutePath.substring(0, lastSeparator + 1);
            String filenameWithExt = absolutePath.substring(lastSeparator + 1);
            int lastPeriod = filenameWithExt.lastIndexOf('.');
            if (lastPeriod > 0) {
                filename = filenameWithExt.substring(0, lastPeriod);
                extension = filenameWithExt.substring(lastPeriod + 1);
            } else {
                filename = filenameWithExt;
                extension = "";
            }
        }

        /** @return nombre del archivo sin extensión */
        public String getFilename() {
            return filename;
        }

        /** @param newFilename nombre nuevo sin extensión */
        public void setFilename(String newFilename) {
            filename = newFilename;
        }

        /** @return extensión del archivo */
        public String getExtension() {
            return extension;
        }

        /** @param newExtension extensión nueva */
        public void setExtension(String newExtension) {
            extension = newExtension;
        }

        /** @return ruta completa reconstruida */
        @Override
        public String toString() {
            return folderPath + filename + "." + extension;
        }
    }
}
