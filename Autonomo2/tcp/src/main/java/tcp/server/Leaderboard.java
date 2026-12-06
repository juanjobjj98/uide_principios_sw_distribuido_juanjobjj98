package tcp.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import common.util.Log;
import common.util.TextUtils;

/**
 * Marcador persistente de jugadores, guardado en {@code data/leaderboard.json}.
 *
 * <p>Por cada jugador se guarda su mejor puntaje, el puntaje acumulado, las partidas
 * jugadas y las victorias. El orden es: mejor puntaje, luego victorias y luego nombre.</p>
 *
 * <p><b>Persistencia:</b> después de cada partida el archivo se reescribe de forma
 * segura (primero en un archivo temporal y luego se reemplaza el original), de modo que
 * una caída a mitad de la escritura no deja el marcador dañado. Si al iniciar el archivo
 * está dañado, se respalda con otro nombre y se empieza un marcador vacío.</p>
 *
 * <p><b>Concurrencia:</b> los métodos públicos son {@code synchronized} porque varias
 * sesiones (hilos) pueden terminar partidas al mismo tiempo.</p>
 */
public final class Leaderboard {

    private static final String TAG = "TCP-SERVIDOR";

    /**
     * Registro de un jugador.
     *
     * @param name        nombre mostrado
     * @param bestScore   mejor puntaje en una partida
     * @param totalScore  suma de puntos de todas sus partidas
     * @param gamesPlayed partidas terminadas
     * @param wins        partidas ganadas
     * @param lastPlayed  fecha y hora (UTC) de la última partida
     */
    public record Entry(String name, int bestScore, int totalScore, int gamesPlayed, int wins, String lastPlayed) {
    }

    /**
     * Resultado de registrar una partida.
     *
     * @param entry     registro actualizado del jugador
     * @param rank      posición del jugador en el marcador (1 = primero)
     * @param newRecord si el puntaje de esta partida es su nuevo mejor puntaje
     */
    public record Result(Entry entry, int rank, boolean newRecord) {
    }

    private static final Comparator<Entry> ORDER = Comparator
            .comparingInt(Entry::bestScore).reversed()
            .thenComparing(Comparator.comparingInt(Entry::wins).reversed())
            .thenComparing(e -> e.name().toLowerCase());

    private final Path file;
    /** Clave: nombre normalizado (no distingue mayúsculas ni tildes). */
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    private Leaderboard(Path file) {
        this.file = file;
    }

    /**
     * Abre el marcador desde el archivo (o crea uno vacío si no existe).
     *
     * @param file ruta del archivo JSON
     * @return marcador cargado
     */
    public static Leaderboard open(Path file) {
        Leaderboard board = new Leaderboard(file);
        if (!Files.exists(file)) {
            Log.info(TAG, "Marcador nuevo: se creará " + file + " al terminar la primera partida.");
            return board;
        }
        try {
            JSONArray players = new JSONObject(Files.readString(file, StandardCharsets.UTF_8)).getJSONArray("players");
            for (int i = 0; i < players.length(); i++) {
                JSONObject p = players.getJSONObject(i);
                Entry entry = new Entry(p.getString("name"), p.getInt("bestScore"), p.optInt("totalScore"),
                        p.optInt("gamesPlayed"), p.optInt("wins"), p.optString("lastPlayed", ""));
                board.entries.put(TextUtils.normalize(entry.name()), entry);
            }
            Log.info(TAG, "Marcador cargado desde " + file + " (" + board.entries.size() + " jugadores).");
        } catch (IOException | JSONException e) {
            Path backup = file.resolveSibling(file.getFileName() + ".danado-" + System.currentTimeMillis());
            try {
                Files.move(file, backup);
                Log.error(TAG, "El marcador estaba dañado; se respaldó en " + backup + " y se inicia vacío.");
            } catch (IOException moveError) {
                Log.error(TAG, "No se pudo leer ni respaldar el marcador: " + moveError.getMessage());
            }
            board.entries.clear();
        }
        return board;
    }

    /**
     * Registra el resultado de una partida y guarda el archivo.
     *
     * @param name   nombre del jugador
     * @param points puntos obtenidos en la partida
     * @param won    si ganó la partida
     * @return registro actualizado, posición y si es nuevo récord personal
     */
    public synchronized Result record(String name, int points, boolean won) {
        String key = TextUtils.normalize(name);
        Entry previous = entries.get(key);
        boolean newRecord = previous == null || points > previous.bestScore();
        Entry updated = new Entry(
                name,
                previous == null ? points : Math.max(previous.bestScore(), points),
                (previous == null ? 0 : previous.totalScore()) + points,
                (previous == null ? 0 : previous.gamesPlayed()) + 1,
                (previous == null ? 0 : previous.wins()) + (won ? 1 : 0),
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString());
        entries.put(key, updated);
        save();
        return new Result(updated, rankOf(key), newRecord && points > 0);
    }

    /**
     * Mejores jugadores en formato JSON (para enviarlos en el payload).
     *
     * @param limit cantidad máxima de jugadores
     * @return arreglo con rank, name, bestScore, wins y gamesPlayed
     */
    public synchronized JSONArray topAsJson(int limit) {
        JSONArray array = new JSONArray();
        List<Entry> sorted = sorted();
        for (int i = 0; i < Math.min(limit, sorted.size()); i++) {
            Entry e = sorted.get(i);
            array.put(new JSONObject()
                    .put("rank", i + 1)
                    .put("name", e.name())
                    .put("bestScore", e.bestScore())
                    .put("wins", e.wins())
                    .put("gamesPlayed", e.gamesPlayed()));
        }
        return array;
    }

    /** @return cantidad de jugadores registrados */
    public synchronized int size() {
        return entries.size();
    }

    private List<Entry> sorted() {
        List<Entry> list = new ArrayList<>(entries.values());
        list.sort(ORDER);
        return list;
    }

    private int rankOf(String key) {
        List<Entry> list = sorted();
        Entry target = entries.get(key);
        return list.indexOf(target) + 1;
    }

    /**
     * Escribe primero en un archivo temporal y luego reemplaza el original. El JSON se arma
     * con las claves en un orden fijo y un jugador por línea para que el archivo sea fácil
     * de leer (por ejemplo, con {@code cat data/leaderboard.json}).
     */
    private void save() {
        StringBuilder json = new StringBuilder();
        json.append("{\n")
            .append("  \"version\": 1,\n")
            .append("  \"updated\": ").append(JSONObject.quote(Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()))
            .append(",\n")
            .append("  \"players\": [");
        List<Entry> list = sorted();
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            json.append(i == 0 ? "\n" : ",\n")
                .append("    {\"name\": ").append(JSONObject.quote(e.name()))
                .append(", \"bestScore\": ").append(e.bestScore())
                .append(", \"totalScore\": ").append(e.totalScore())
                .append(", \"gamesPlayed\": ").append(e.gamesPlayed())
                .append(", \"wins\": ").append(e.wins())
                .append(", \"lastPlayed\": ").append(JSONObject.quote(e.lastPlayed()))
                .append('}');
        }
        json.append(list.isEmpty() ? "]\n}\n" : "\n  ]\n}\n");
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            // El juego sigue funcionando con el marcador en memoria.
            Log.error(TAG, "No se pudo guardar el marcador en " + file + ": " + e.getMessage());
        }
    }
}
