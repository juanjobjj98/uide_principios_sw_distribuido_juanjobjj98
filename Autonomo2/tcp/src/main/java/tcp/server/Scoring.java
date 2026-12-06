package tcp.server;

/**
 * Fórmula de puntuación (más intentos = menos puntos).
 *
 * <p>Por cada frase acertada:</p>
 * <pre>
 *   puntos = max(1, 10 - 3 x (intentos - 1) - 2 x (pistas vistas - 1))
 * </pre>
 * <ul>
 *   <li>Acertar al primer intento con la primera frase vale 10 puntos.</li>
 *   <li>Cada intento fallido en esa frase resta 3 puntos.</li>
 *   <li>Cada pista extra pedida con {@code more} resta 2 puntos.</li>
 *   <li>Un acierto nunca vale menos de 1 punto.</li>
 * </ul>
 * <p>Al ganar se suma un bono de 1 punto por cada 5 segundos que sobren.</p>
 */
public final class Scoring {

    /** Puntos por acertar al primer intento con la primera frase. */
    public static final int BASE_POINTS = 10;

    /** Puntos que resta cada intento fallido en la misma frase. */
    public static final int PENALTY_PER_FAILED_ATTEMPT = 3;

    /** Puntos que resta cada pista extra (more). */
    public static final int PENALTY_PER_EXTRA_CLUE = 2;

    /** Puntos mínimos por un acierto. */
    public static final int MIN_POINTS = 1;

    /** Segundos sobrantes que equivalen a 1 punto de bono al ganar. */
    public static final int SECONDS_PER_BONUS_POINT = 5;

    private Scoring() {
        // Solo métodos estáticos.
    }

    /**
     * Puntos por acertar un personaje.
     *
     * @param attempts   intentos usados en ese personaje, contando el acierto (1 o más)
     * @param cluesShown frases vistas de ese personaje (1 a 4)
     * @return puntos obtenidos
     */
    public static int pointsForCorrect(int attempts, int cluesShown) {
        int points = BASE_POINTS
                - PENALTY_PER_FAILED_ATTEMPT * Math.max(0, attempts - 1)
                - PENALTY_PER_EXTRA_CLUE * Math.max(0, cluesShown - 1);
        return Math.max(MIN_POINTS, points);
    }

    /**
     * Bono por ganar antes de que termine el tiempo.
     *
     * @param remainingMillis milisegundos que sobraron
     * @return puntos de bono
     */
    public static int winBonus(long remainingMillis) {
        return (int) (Math.max(0, remainingMillis) / 1000 / SECONDS_PER_BONUS_POINT);
    }
}
