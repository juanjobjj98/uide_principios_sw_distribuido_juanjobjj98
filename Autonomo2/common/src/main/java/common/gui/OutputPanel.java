package common.gui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;

/**
 * Panel con el cuadro de entrada, el botón de envío y el área de salida.
 *
 * <p><b>Origen:</b> código base del curso (ASU SER321, <i>Assignment 3 Starter</i>,
 * clase {@code OutputPanel}).</p>
 *
 * <p><b>Métodos de interés (igual que en el código base):</b></p>
 * <ul>
 *   <li>{@link #getInputText()} / {@link #setInputText(String)}: leer o cambiar el texto de entrada.</li>
 *   <li>{@link #addEventHandlers(EventHandlers)}: registrar observadores de eventos.</li>
 *   <li>{@link #appendOutput(String)}: agregar una línea al área de salida.</li>
 * </ul>
 *
 * <p><b>Modificaciones para el AA2:</b> la tecla Enter también envía; barra de estado
 * (jugador, puntos, aciertos y tiempo); área de salida de solo lectura con
 * autodesplazamiento y fuente monoespaciada (el marcador se ve alineado); métodos para
 * habilitar o deshabilitar la entrada y textos en español.</p>
 */
public class OutputPanel extends JPanel {

    // Necesario porque JPanel es Serializable.
    private static final long serialVersionUID = 2L;

    /**
     * Observador de los eventos del panel (patrón Observer, igual que en el código base).
     */
    public interface EventHandlers {
        /** Se ejecuta con cada tecla soltada en el cuadro de entrada. */
        void inputUpdated(String input);

        /** Se ejecuta al presionar el botón Enviar o la tecla Enter. */
        void submitClicked();
    }

    private final JLabel status;
    private final JTextField input;
    private final JButton submit;
    private final JTextArea area;
    private final List<EventHandlers> handlers = new ArrayList<>();

    /**
     * Construye el panel: estado (fila 0), entrada + botón (fila 1) y salida (fila 2).
     */
    public OutputPanel() {
        setLayout(new GridBagLayout());

        // Fila 0: barra de estado (puntos, aciertos y tiempo restante).
        status = new JLabel(" ");
        status.setFont(status.getFont().deriveFont(Font.BOLD, 14f));
        status.setForeground(new Color(0x1F, 0x3A, 0x68));
        status.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        add(status, c);

        // Fila 1: cuadro de entrada.
        input = new JTextField();
        input.setFont(input.getFont().deriveFont(15f));
        input.addKeyListener(new KeyAdapter() {
            @Override
            public void keyReleased(KeyEvent e) {
                for (EventHandlers handler : handlers) {
                    handler.inputUpdated(input.getText());
                }
            }
        });
        // Modificación: Enter envía igual que el botón.
        input.addActionListener(e -> fireSubmit());
        c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.gridy = 1;
        c.weightx = 0.85;
        c.insets = new Insets(2, 4, 2, 2);
        add(input, c);

        // Fila 1: botón de envío.
        submit = new JButton("Enviar");
        submit.addActionListener(e -> fireSubmit());
        c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 1;
        c.gridy = 1;
        c.insets = new Insets(2, 2, 2, 4);
        add(submit, c);

        // Fila 2: área de salida desplazable.
        area = new JTextArea(12, 56);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JScrollPane pane = new JScrollPane(area);
        pane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
        c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 2;
        c.weightx = 1;
        c.weighty = 1;
        c.insets = new Insets(2, 4, 4, 4);
        add(pane, c);
    }

    private void fireSubmit() {
        for (EventHandlers handler : handlers) {
            handler.submitClicked();
        }
    }

    /**
     * Texto actual del cuadro de entrada.
     *
     * @return texto escrito por el usuario
     */
    public String getInputText() {
        return input.getText();
    }

    /**
     * Cambia el texto del cuadro de entrada.
     *
     * @param newText texto nuevo
     */
    public void setInputText(String newText) {
        input.setText(newText);
    }

    /**
     * Registra un observador de eventos.
     *
     * @param handlerObj observador
     */
    public void addEventHandlers(EventHandlers handlerObj) {
        handlers.add(handlerObj);
    }

    /**
     * Agrega una línea al área de salida y desplaza la vista hasta el final.
     *
     * @param message texto a mostrar
     */
    public void appendOutput(String message) {
        area.append(message + "\n");
        area.setCaretPosition(area.getDocument().getLength());
    }

    /**
     * Cambia el texto de la barra de estado.
     *
     * @param text texto de estado
     */
    public void setStatus(String text) {
        status.setText(text == null || text.isEmpty() ? " " : text);
    }

    /**
     * Habilita o deshabilita la entrada (por ejemplo, cuando la conexión se cerró).
     *
     * @param enabled {@code true} para permitir escribir y enviar
     */
    public void setInputEnabled(boolean enabled) {
        input.setEnabled(enabled);
        submit.setEnabled(enabled);
        if (enabled) {
            input.requestFocusInWindow();
        }
    }

    /** Pone el foco del teclado en el cuadro de entrada. */
    public void focusInput() {
        input.requestFocusInWindow();
    }
}
