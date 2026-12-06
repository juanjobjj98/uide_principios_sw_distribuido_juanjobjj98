package common.gui;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Compone las "tarjetas" que muestra el cliente: la imagen recibida del servidor con un
 * texto encima (la frase del personaje en TCP o el saludo con el nombre en UDP).
 *
 * <p>El servidor envía la imagen y el texto por separado dentro del JSON; el cliente los
 * une aquí. Así el servidor no necesita fuentes ni dibujar texto (puede ejecutarse en una
 * máquina virtual o en la nube sin entorno gráfico).</p>
 */
public final class CardRenderer {

    private static final Color BADGE_COLOR = new Color(0xE5, 0x3E, 0x3E);

    private CardRenderer() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Tarjeta de pista: imagen + franja oscura inferior con la frase entre comillas
     * angulares + etiqueta superior (por ejemplo, "PISTA 2 DE 4").
     *
     * @param background imagen asociada al personaje
     * @param quote      frase del personaje
     * @param badge      texto de la etiqueta superior
     * @return imagen compuesta del tamaño del panel
     */
    public static BufferedImage quoteCard(BufferedImage background, String quote, String badge) {
        BufferedImage card = baseImage(background);
        Graphics2D g = card.createGraphics();
        enableQuality(g);
        int w = card.getWidth();
        int h = card.getHeight();

        // Franja inferior degradada para que el texto se lea sobre cualquier fondo.
        int bandTop = (int) (h * 0.38);
        g.setPaint(new GradientPaint(0, bandTop, new Color(0, 0, 0, 0), 0, bandTop + 70, new Color(0, 0, 0, 200)));
        g.fillRect(0, bandTop, w, h - bandTop);

        drawBadge(g, badge, 14, 14);

        String text = "«" + quote + "»";
        drawWrappedCentered(g, text, new Rectangle(28, bandTop + 40, w - 56, h - bandTop - 56), Font.BOLD, 30, 16,
                Color.WHITE);
        g.dispose();
        return card;
    }

    /**
     * Tarjeta con título y subtítulo centrados (se usa en UDP para el saludo con el nombre).
     *
     * @param background imagen de fondo
     * @param title      título grande
     * @param subtitle   texto secundario (puede ser {@code null})
     * @return imagen compuesta del tamaño del panel
     */
    public static BufferedImage captionCard(BufferedImage background, String title, String subtitle) {
        BufferedImage card = baseImage(background);
        Graphics2D g = card.createGraphics();
        enableQuality(g);
        int w = card.getWidth();
        int h = card.getHeight();

        int bandHeight = subtitle == null ? 92 : 124;
        int bandTop = (h - bandHeight) / 2;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.72f));
        g.setColor(Color.BLACK);
        g.fillRoundRect(24, bandTop, w - 48, bandHeight, 26, 26);
        g.setComposite(AlphaComposite.SrcOver);

        drawWrappedCentered(g, title, new Rectangle(40, bandTop + 10, w - 80, 70), Font.BOLD, 38, 18, Color.WHITE);
        if (subtitle != null) {
            drawWrappedCentered(g, subtitle, new Rectangle(40, bandTop + 78, w - 80, 36), Font.PLAIN, 18, 12,
                    new Color(0xFF, 0xE0, 0x8A));
        }
        g.dispose();
        return card;
    }

    /** Copia la imagen al tamaño del panel usando GridMaker.resize (código base). */
    private static BufferedImage baseImage(BufferedImage background) {
        BufferedImage source = background;
        if (source == null) {
            source = new BufferedImage(ClientGui.IMAGE_WIDTH, ClientGui.IMAGE_HEIGHT, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = source.createGraphics();
            g.setPaint(new GradientPaint(0, 0, new Color(0x23, 0x25, 0x3A), 0, ClientGui.IMAGE_HEIGHT,
                    new Color(0x0D, 0x0E, 0x16)));
            g.fillRect(0, 0, ClientGui.IMAGE_WIDTH, ClientGui.IMAGE_HEIGHT);
            g.dispose();
        }
        return GridMaker.resize(source, ClientGui.IMAGE_WIDTH, ClientGui.IMAGE_HEIGHT);
    }

    private static void enableQuality(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    private static void drawBadge(Graphics2D g, String badge, int x, int y) {
        if (badge == null || badge.isBlank()) {
            return;
        }
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        FontMetrics fm = g.getFontMetrics();
        int width = fm.stringWidth(badge) + 22;
        int height = fm.getHeight() + 8;
        g.setColor(BADGE_COLOR);
        g.fillRoundRect(x, y, width, height, height, height);
        g.setColor(Color.WHITE);
        g.drawString(badge, x + 11, y + 4 + fm.getAscent());
    }

    /**
     * Dibuja un texto centrado y repartido en varias líneas. Si no cabe, reduce el tamaño
     * de la fuente hasta {@code minSize}.
     */
    private static void drawWrappedCentered(Graphics2D g, String text, Rectangle box, int style,
                                            int maxSize, int minSize, Color textColor) {
        for (int size = maxSize; size >= minSize; size -= 2) {
            Font font = new Font(Font.SANS_SERIF, style, size);
            FontMetrics fm = g.getFontMetrics(font);
            List<String> lines = wrap(text, fm, box.width);
            int totalHeight = lines.size() * fm.getHeight();
            if (totalHeight <= box.height || size - 2 < minSize) {
                g.setFont(font);
                int y = box.y + Math.max(0, (box.height - totalHeight) / 2) + fm.getAscent();
                for (String line : lines) {
                    int x = box.x + (box.width - fm.stringWidth(line)) / 2;
                    g.setColor(new Color(0, 0, 0, 170));
                    g.drawString(line, x + 2, y + 2);
                    g.setColor(textColor);
                    g.drawString(line, x, y);
                    y += fm.getHeight();
                }
                return;
            }
        }
    }

    /** Reparte el texto en líneas que no superen el ancho indicado. */
    private static List<String> wrap(String text, FontMetrics fm, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(candidate) <= maxWidth || line.length() == 0) {
                line.setLength(0);
                line.append(candidate);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    /** Rectángulo simple (evita depender de java.awt.Rectangle en las firmas). */
    private record Rectangle(int x, int y, int width, int height) {
    }
}
