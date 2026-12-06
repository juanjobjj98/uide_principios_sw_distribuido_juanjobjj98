package common.util;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Utilidades de texto compartidas por el cliente y el servidor.
 *
 * <p>Se usan sobre todo para comparar respuestas del jugador con los nombres de los
 * personajes sin que importen las mayúsculas, las tildes, los signos de puntuación ni
 * pequeños errores de tipeo.</p>
 */
public final class TextUtils {

    /** Artículos que se ignoran al inicio de una respuesta ("el Guasón" = "Guasón"). */
    private static final String[] LEADING_ARTICLES = {"el ", "la ", "los ", "las ", "the "};

    private TextUtils() {
        // Clase de utilidades: no se instancia.
    }

    /**
     * Normaliza un texto para compararlo: minúsculas, sin tildes, solo letras y dígitos
     * separados por un espacio y sin artículos iniciales.
     *
     * <p>Ejemplos: {@code "  ¡El Guasón! "} se convierte en {@code "guason"} y
     * {@code "T-800"} en {@code "t 800"}.</p>
     *
     * @param text texto original (puede ser {@code null})
     * @return texto normalizado; cadena vacía si {@code text} es {@code null}
     */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        // NFD separa cada letra de su tilde; luego se eliminan las marcas diacríticas.
        String noAccents = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String cleaned = noAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{Alnum}]+", " ")
                .trim();
        for (String article : LEADING_ARTICLES) {
            if (cleaned.startsWith(article) && cleaned.length() > article.length()) {
                cleaned = cleaned.substring(article.length());
                break;
            }
        }
        return cleaned;
    }

    /**
     * Versión compacta de {@link #normalize(String)} sin espacios, para que
     * "t 800", "t-800" y "t800" se consideren iguales.
     *
     * @param text texto original
     * @return texto normalizado y sin espacios
     */
    public static String compact(String text) {
        return normalize(text).replace(" ", "");
    }

    /**
     * Distancia de Levenshtein: cantidad mínima de inserciones, eliminaciones o
     * sustituciones de un carácter para convertir {@code a} en {@code b}.
     *
     * @param a primera cadena
     * @param b segunda cadena
     * @return distancia de edición entre ambas cadenas
     */
    public static int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    /**
     * Recorta un texto largo para mostrarlo en el registro.
     *
     * @param text     texto original
     * @param maxChars máximo de caracteres a conservar
     * @return el texto original o su versión recortada terminada en "..."
     */
    public static String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, Math.max(0, maxChars - 3)) + "...";
    }
}
