package common.gui;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Interfaz gráfica del cliente: cuadrícula de imágenes arriba y, debajo, la barra de
 * estado, el cuadro de entrada, el botón Enviar y el área de salida.
 *
 * <p><b>Origen:</b> código base del curso (ASU SER321, <i>Assignment 3 Starter</i>,
 * clase {@code ClientGui}).</p>
 *
 * <p><b>Métodos de interés:</b></p>
 * <ul>
 *   <li>{@link #show()}: muestra la ventana.</li>
 *   <li>{@link #newGame(int)}: reinicia la cuadrícula (dimensión x dimensión).</li>
 *   <li>{@link #insertImage(String, int, int)} e {@link #insertImage(BufferedImage, int, int)}: insertan imágenes.</li>
 *   <li>{@link #showImage(BufferedImage)}: muestra una sola imagen (cuadrícula de 1x1).</li>
 *   <li>{@link #appendOutput(String)}: agrega texto al área de salida.</li>
 *   <li>{@link #submitClicked()}: manejador del botón Enviar (entrega el texto a la lógica de red).</li>
 * </ul>
 *
 * <p><b>Modificaciones para el AA2:</b></p>
 * <ul>
 *   <li>La clase implementa {@link OutputPanel.EventHandlers}. En el código base el
 *       constructor hacía {@code (EventHandlers) this} sin implementar la interfaz, lo que
 *       provocaba un {@code ClassCastException} al ejecutar.</li>
 *   <li>La lógica de red se conecta mediante {@link InputListener}: la GUI no sabe si el
 *       texto viaja por TCP o por UDP.</li>
 *   <li>Se usa {@link JFrame} en lugar de {@code JDialog} para que la ventana aparezca en
 *       la barra de tareas y, al cerrarla, el cliente cierre su conexión.</li>
 *   <li>Todos los métodos públicos se pueden llamar desde cualquier hilo (por ejemplo, el
 *       hilo que lee del socket): internamente se ejecutan en el hilo de Swing (EDT).</li>
 * </ul>
 */
public class ClientGui implements OutputPanel.EventHandlers {

    /** Ancho con el que se muestran las imágenes del juego. */
    public static final int IMAGE_WIDTH = 560;

    /** Alto con el que se muestran las imágenes del juego (proporción 16:9). */
    public static final int IMAGE_HEIGHT = 315;

    /**
     * Recibe lo que el usuario escribe y el cierre de la ventana. Aquí se conecta la
     * lógica de red del cliente.
     */
    public interface InputListener {
        /**
         * El usuario envió un texto (botón Enviar o tecla Enter).
         *
         * @param text texto sin espacios al inicio ni al final
         */
        void onInput(String text);

        /** El usuario cerró la ventana. */
        default void onClose() {
        }
    }

    private final JFrame frame;
    private final PicturePanel picturePanel;
    private final OutputPanel outputPanel;
    private volatile InputListener listener;

    /**
     * Construye la ventana (no la muestra: hay que llamar a {@link #show()}).
     *
     * @param title título de la ventana
     */
    public ClientGui(String title) {
        frame = new JFrame(title);
        frame.setLayout(new GridBagLayout());
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                InputListener current = listener;
                if (current != null) {
                    current.onClose();
                }
                frame.dispose();
            }
        });

        // Parte superior: cuadrícula de imágenes con tamaño fijo para que la ventana no salte.
        picturePanel = new PicturePanel();
        picturePanel.setPreferredSize(new Dimension(IMAGE_WIDTH, IMAGE_HEIGHT));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weighty = 0;
        frame.add(picturePanel, c);

        // Parte inferior: estado, entrada, botón y área de salida.
        outputPanel = new OutputPanel();
        outputPanel.addEventHandlers(this);
        c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 1;
        c.weighty = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.BOTH;
        frame.add(outputPanel, c);

        frame.setMinimumSize(new Dimension(IMAGE_WIDTH + 40, IMAGE_HEIGHT + 300));
    }

    /**
     * Conecta la lógica que procesa lo que el usuario escribe.
     *
     * @param inputListener receptor de entradas
     */
    public void setInputListener(InputListener inputListener) {
        this.listener = inputListener;
    }

    /** Muestra la ventana centrada en la pantalla. */
    public void show() {
        onEdt(() -> {
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            outputPanel.focusInput();
        });
    }

    /**
     * Reinicia la cuadrícula de imágenes.
     *
     * @param dimension la cuadrícula será de dimensión x dimensión
     */
    public void newGame(int dimension) {
        onEdt(() -> picturePanel.newGame(dimension));
    }

    /**
     * Inserta una imagen leída de un archivo (comportamiento del código base).
     *
     * @param filename ruta relativa a la carpeta del proyecto
     * @param row      fila
     * @param col      columna
     * @return {@code true} si se insertó
     * @throws IOException si el archivo no se puede leer
     */
    public boolean insertImage(String filename, int row, int col) throws IOException {
        String error;
        try {
            if (picturePanel.insertImage(filename, row, col)) {
                return true;
            }
            error = "Archivo no encontrado: \"" + filename + "\"";
        } catch (PicturePanel.InvalidCoordinateException e) {
            error = e.toString();
        }
        appendOutput(error);
        return false;
    }

    /**
     * Inserta una imagen en memoria (por ejemplo, recibida por la red).
     *
     * @param image imagen
     * @param row   fila
     * @param col   columna
     */
    public void insertImage(BufferedImage image, int row, int col) {
        onEdt(() -> {
            try {
                picturePanel.insertImage(image, row, col);
            } catch (PicturePanel.InvalidCoordinateException e) {
                outputPanel.appendOutput(e.toString());
            }
        });
    }

    /**
     * Muestra una sola imagen ocupando todo el panel (cuadrícula de 1x1).
     *
     * @param image imagen a mostrar
     */
    public void showImage(BufferedImage image) {
        onEdt(() -> {
            picturePanel.newGame(1);
            try {
                picturePanel.insertImage(image, 0, 0);
            } catch (PicturePanel.InvalidCoordinateException e) {
                outputPanel.appendOutput(e.toString());
            }
        });
    }

    /**
     * Agrega una línea al área de salida.
     *
     * @param message texto
     */
    public void appendOutput(String message) {
        onEdt(() -> outputPanel.appendOutput(message));
    }

    /**
     * Cambia la barra de estado.
     *
     * @param text texto de estado
     */
    public void setStatus(String text) {
        onEdt(() -> outputPanel.setStatus(text));
    }

    /**
     * Habilita o deshabilita la entrada del usuario.
     *
     * @param enabled {@code true} para permitir escribir
     */
    public void setInputEnabled(boolean enabled) {
        onEdt(() -> outputPanel.setInputEnabled(enabled));
    }

    /**
     * Cambia el título de la ventana.
     *
     * @param title título nuevo
     */
    public void setTitle(String title) {
        onEdt(() -> frame.setTitle(title));
    }

    /** Cierra la ventana. */
    public void close() {
        onEdt(frame::dispose);
    }

    /**
     * Manejador del botón Enviar: toma el texto, lo muestra como eco en la salida y lo
     * entrega a la lógica de red mediante {@link InputListener}.
     */
    @Override
    public void submitClicked() {
        String input = outputPanel.getInputText().trim();
        if (input.isEmpty()) {
            return;
        }
        outputPanel.setInputText("");
        outputPanel.appendOutput("> " + input);
        InputListener current = listener;
        if (current != null) {
            current.onInput(input);
        }
    }

    /**
     * Se ejecuta con cada tecla. Se conserva por compatibilidad con el código base; el
     * juego no necesita reaccionar antes de que el usuario envíe el texto.
     *
     * @param input texto actual del cuadro de entrada
     */
    @Override
    public void inputUpdated(String input) {
        // Sin uso en este juego.
    }

    /** Ejecuta la acción en el hilo de Swing (EDT), que es el único que debe tocar la GUI. */
    private static void onEdt(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
        } else {
            SwingUtilities.invokeLater(action);
        }
    }
}
