package common.gui;

import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Cuadrícula de imágenes.
 *
 * <p><b>Origen:</b> código base del curso (ASU SER321, <i>Assignment 3 Starter</i>,
 * clase {@code PicturePanel}). Es una máquina de estados de Moore: ver {@link States}.</p>
 *
 * <p><b>Métodos de interés (igual que en el código base):</b></p>
 * <ul>
 *   <li>{@link #newGame(int)}: reinicia el tablero con una cuadrícula de dimensión x dimensión.</li>
 *   <li>{@link #insertImage(String, int, int)}: inserta una imagen leída de un archivo.</li>
 * </ul>
 *
 * <p><b>Modificaciones para el AA2:</b> se agregó
 * {@link #insertImage(BufferedImage, int, int)} para mostrar imágenes recibidas por la
 * red (Base64 dentro del JSON) sin escribirlas en disco, y se simplificó la validación de
 * coordenadas.</p>
 */
public class PicturePanel extends JPanel {

    // Necesario porque JPanel es Serializable.
    private static final long serialVersionUID = 1L;

    /**
     * Excepción que se lanza cuando se indican coordenadas fuera de la cuadrícula.
     */
    public static class InvalidCoordinateException extends Exception {
        // Necesario porque Exception es Serializable.
        private static final long serialVersionUID = 3L;

        /** Filas reales de la cuadrícula. */
        public final int actualRows;
        /** Columnas reales de la cuadrícula. */
        public final int actualColumns;
        /** Fila solicitada. */
        public final int attemptedRow;
        /** Columna solicitada. */
        public final int attemptedColumn;

        /**
         * @param height filas de la cuadrícula
         * @param width  columnas de la cuadrícula
         * @param row    fila solicitada
         * @param column columna solicitada
         */
        public InvalidCoordinateException(int height, int width, int row, int column) {
            actualRows = height;
            actualColumns = width;
            attemptedRow = row;
            attemptedColumn = column;
        }

        @Override
        public String toString() {
            return "El tablero es de " + actualRows + "x" + actualColumns
                    + ". Coordenada inválida: (" + attemptedRow + ", " + attemptedColumn + ")";
        }
    }

    /** Estados del panel. */
    private enum States {
        /** No se ha iniciado una partida. */
        NotStarted,
        /** Partida iniciada, pero sin imágenes (aún no se conoce el tamaño de las celdas). */
        InGameNoImage,
        /** Partida completamente inicializada. */
        InGameWithImage
    }

    private JLabel[][] labels;
    private States state;

    /**
     * Constructor.
     */
    public PicturePanel() {
        setLayout(new FlowLayout());
        setSize(500, 500);
        labels = new JLabel[0][0];
        state = States.NotStarted;
    }

    /**
     * Inicia una partida nueva. Reinicia el estado y limpia el tablero.
     *
     * @param dimension cantidad de filas y columnas
     */
    public void newGame(int dimension) {
        removeAll();
        setLayout(new GridLayout(dimension, dimension));
        labels = new JLabel[dimension][dimension];
        for (int row = 0; row < dimension; ++row) {
            for (int col = 0; col < dimension; ++col) {
                labels[row][col] = new JLabel();
                add(labels[row][col]);
            }
        }
        state = States.InGameNoImage;
        revalidate();
        repaint();
    }

    /**
     * Ajusta el tamaño de todas las celdas según la primera imagen insertada.
     *
     * @param width  ancho de la primera imagen
     * @param height alto de la primera imagen
     */
    private void handleFirstImage(int width, int height) {
        if (state == States.InGameNoImage) {
            setSize(labels.length * width, labels.length * height);
            for (JLabel[] row : labels) {
                for (JLabel label : row) {
                    label.setSize(width, height);
                }
            }
            state = States.InGameWithImage;
        }
    }

    /**
     * Inserta una imagen leída de un archivo en la posición (fila, columna).
     *
     * @param fname ruta del archivo de imagen
     * @param row   fila
     * @param col   columna
     * @return {@code true} si el archivo existe y se insertó
     * @throws IOException                si el archivo no se puede leer
     * @throws InvalidCoordinateException si la coordenada está fuera del tablero
     */
    public boolean insertImage(String fname, int row, int col) throws IOException, InvalidCoordinateException {
        checkCoordinate(row, col);
        File file = new File(fname);
        if (!file.exists()) {
            return false;
        }
        BufferedImage img = ImageIO.read(file);
        if (img == null) {
            return false;
        }
        return insertImage(img, row, col);
    }

    /**
     * Inserta una imagen ya cargada en memoria en la posición (fila, columna).
     * Modificación del AA2: se usa para las imágenes que llegan por la red.
     *
     * @param img imagen a mostrar
     * @param row fila
     * @param col columna
     * @return {@code true} si se insertó
     * @throws InvalidCoordinateException si la coordenada está fuera del tablero
     */
    public boolean insertImage(BufferedImage img, int row, int col) throws InvalidCoordinateException {
        checkCoordinate(row, col);
        ImageIcon icon = new ImageIcon(img);
        handleFirstImage(icon.getIconWidth(), icon.getIconHeight());
        labels[row][col].setIcon(icon);
        revalidate();
        repaint();
        return true;
    }

    private void checkCoordinate(int row, int col) throws InvalidCoordinateException {
        int rows = labels.length;
        int cols = rows == 0 ? 0 : labels[0].length;
        if (row < 0 || col < 0 || row >= rows || col >= cols) {
            throw new InvalidCoordinateException(rows, cols, row, col);
        }
    }
}
