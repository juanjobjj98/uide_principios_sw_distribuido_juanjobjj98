package tcp.server;

import java.nio.file.Path;
import java.util.List;

import common.util.TextUtils;

/**
 * Personaje de película con sus 4 frases (pistas) y su imagen asociada.
 *
 * @param id      identificador corto (también nombra la imagen)
 * @param name    nombre que se muestra al revelar la respuesta
 * @param film    película o saga
 * @param image   ruta de la imagen asociada
 * @param aliases nombres aceptados como respuesta correcta (ya normalizados)
 * @param quotes  exactamente {@value #QUOTES_PER_CHARACTER} frases, de la más difícil a la más fácil
 */
public record MovieCharacter(String id, String name, String film, Path image,
                             List<String> aliases, List<String> quotes) {

    /** Cantidad de frases por personaje que exige el enunciado. */
    public static final int QUOTES_PER_CHARACTER = 4;

    /** Longitud mínima de un alias para tolerar un error de tipeo. */
    private static final int MIN_LENGTH_FOR_TYPO = 6;

    /**
     * Indica si la respuesta del jugador corresponde a este personaje.
     *
     * <p>Se comparan las versiones normalizadas (sin tildes, mayúsculas, signos ni
     * artículos iniciales) y la versión compacta sin espacios ("t800" = "t-800"). Para
     * nombres de 6 o más letras se acepta un error de tipeo (distancia de Levenshtein 1),
     * por ejemplo "Forest Gump".</p>
     *
     * @param answer respuesta escrita por el jugador
     * @return {@code true} si la respuesta es correcta
     */
    public boolean matches(String answer) {
        String normalized = TextUtils.normalize(answer);
        if (normalized.isEmpty()) {
            return false;
        }
        String compact = normalized.replace(" ", "");
        for (String alias : aliases) {
            String aliasCompact = alias.replace(" ", "");
            if (alias.equals(normalized) || aliasCompact.equals(compact)) {
                return true;
            }
            if (aliasCompact.length() >= MIN_LENGTH_FOR_TYPO
                    && TextUtils.levenshtein(aliasCompact, compact) <= 1) {
                return true;
            }
        }
        return false;
    }
}
