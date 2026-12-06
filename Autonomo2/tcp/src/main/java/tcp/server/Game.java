package tcp.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Estado de una partida (solo lógica: no lee ni escribe en la red).
 *
 * <p>Reglas: el jugador tiene {@code durationMillis} (60 s) para acertar {@code target}
 * (3) frases de personajes distintos. Puede pedir otra frase del mismo personaje
 * ({@link #revealNextClue()}, hasta 4) o cambiar de personaje ({@link #skipCharacter()}).
 * Cada acierto suma puntos según {@link Scoring}; al acertar se pasa automáticamente al
 * siguiente personaje.</p>
 *
 * <p>El tiempo se mide con {@link System#nanoTime()}, que no cambia si se ajusta el reloj
 * del sistema durante la partida.</p>
 */
public final class Game {

    /** Estado de la partida. */
    public enum Status {
        /** En curso. */
        PLAYING,
        /** El jugador acertó las frases necesarias a tiempo. */
        WON,
        /** Se acabó el tiempo. */
        LOST
    }

    /**
     * Resultado de un intento.
     *
     * @param correct      si la respuesta fue correcta
     * @param character    personaje al que se le respondió
     * @param attempts     intentos usados en ese personaje (incluido este)
     * @param pointsEarned puntos ganados con este intento (0 si fue incorrecto)
     * @param won          si con este acierto se ganó la partida
     */
    public record GuessOutcome(boolean correct, MovieCharacter character, int attempts,
                               int pointsEarned, boolean won) {
    }

    private final List<MovieCharacter> pool;
    private final Random random;
    private final long durationMillis;
    private final int target;
    private final Set<String> used = new HashSet<>();

    private long startNanos;
    private MovieCharacter current;
    private int clueIndex;
    private int attempts;
    private int correctCount;
    private int points;
    private int bonus;
    private int round;
    private Status status = Status.PLAYING;

    /**
     * Crea una partida (el tiempo empieza a correr con {@link #start()}).
     *
     * @param catalog        personajes disponibles
     * @param random         generador aleatorio para elegir personajes
     * @param durationMillis duración de la partida en milisegundos
     * @param target         frases que hay que acertar para ganar
     */
    public Game(CharacterCatalog catalog, Random random, long durationMillis, int target) {
        this.pool = new ArrayList<>(catalog.all());
        this.random = random;
        this.durationMillis = durationMillis;
        this.target = target;
    }

    /** Inicia el temporizador y elige el primer personaje. */
    public void start() {
        startNanos = System.nanoTime();
        nextCharacter();
    }

    /** @return milisegundos restantes (0 si se acabó el tiempo) */
    public long remainingMillis() {
        long elapsed = (System.nanoTime() - startNanos) / 1_000_000;
        return Math.max(0, durationMillis - elapsed);
    }

    /** @return {@code true} si la partida sigue en curso pero ya no queda tiempo */
    public boolean isTimeUp() {
        return status == Status.PLAYING && remainingMillis() == 0;
    }

    /** @return personaje actual */
    public MovieCharacter current() {
        return current;
    }

    /** @return frase actual del personaje */
    public String currentQuote() {
        return current.quotes().get(clueIndex);
    }

    /** @return número de la frase actual (1 a 4) */
    public int clueNumber() {
        return clueIndex + 1;
    }

    /** @return {@code true} si aún quedan frases del personaje actual */
    public boolean hasMoreClues() {
        return clueIndex + 1 < current.quotes().size();
    }

    /**
     * Muestra la siguiente frase del mismo personaje (comando {@code more}).
     *
     * @throws IllegalStateException si ya se mostraron las 4 frases
     */
    public void revealNextClue() {
        if (!hasMoreClues()) {
            throw new IllegalStateException("No quedan más frases de este personaje");
        }
        clueIndex++;
    }

    /** Cambia a un personaje nuevo sin sumar puntos (comando {@code next}). */
    public void skipCharacter() {
        nextCharacter();
    }

    /**
     * Evalúa un intento de respuesta.
     *
     * @param answer respuesta escrita por el jugador
     * @return resultado del intento
     */
    public GuessOutcome guess(String answer) {
        attempts++;
        MovieCharacter answered = current;
        if (!answered.matches(answer)) {
            return new GuessOutcome(false, answered, attempts, 0, false);
        }
        int earned = Scoring.pointsForCorrect(attempts, clueNumber());
        points += earned;
        correctCount++;
        int usedAttempts = attempts;
        boolean won = correctCount >= target;
        if (!won) {
            nextCharacter();
        }
        return new GuessOutcome(true, answered, usedAttempts, earned, won);
    }

    /**
     * Cierra la partida.
     *
     * @param won {@code true} si se ganó (se suma el bono por tiempo sobrante)
     * @return bono sumado (0 si se perdió)
     */
    public int finish(boolean won) {
        bonus = won ? Scoring.winBonus(remainingMillis()) : 0;
        points += bonus;
        status = won ? Status.WON : Status.LOST;
        return bonus;
    }

    /** Elige un personaje que no haya salido en esta partida (si se agotan, se reinicia la lista). */
    private void nextCharacter() {
        List<MovieCharacter> candidates = new ArrayList<>();
        for (MovieCharacter character : pool) {
            if (!used.contains(character.id())) {
                candidates.add(character);
            }
        }
        if (candidates.isEmpty()) {
            used.clear();
            for (MovieCharacter character : pool) {
                if (current == null || !character.id().equals(current.id()) || pool.size() == 1) {
                    candidates.add(character);
                }
            }
        }
        current = candidates.get(random.nextInt(candidates.size()));
        used.add(current.id());
        clueIndex = 0;
        attempts = 0;
        round++;
    }

    /** @return aciertos logrados */
    public int correctCount() {
        return correctCount;
    }

    /** @return aciertos necesarios para ganar */
    public int target() {
        return target;
    }

    /** @return puntos acumulados (incluye el bono si ya terminó) */
    public int points() {
        return points;
    }

    /** @return bono por tiempo sobrante (0 mientras se juega o si se perdió) */
    public int bonus() {
        return bonus;
    }

    /** @return número de personaje dentro de la partida (1, 2, 3...) */
    public int round() {
        return round;
    }

    /** @return intentos usados en el personaje actual */
    public int attempts() {
        return attempts;
    }

    /** @return estado de la partida */
    public Status status() {
        return status;
    }

    /** @return duración total de la partida en milisegundos */
    public long durationMillis() {
        return durationMillis;
    }
}
