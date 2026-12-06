package tcp.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import common.util.Log;
import common.util.TextUtils;

/**
 * Conjunto de personajes que mantiene el servidor, leído de {@code data/characters.json}.
 *
 * <p>Formato de cada personaje en el archivo:</p>
 * <pre>
 * {
 *   "id": "gandalf",
 *   "name": "Gandalf",
 *   "film": "El Señor de los Anillos",
 *   "image": "img/characters/gandalf.jpg",
 *   "aliases": ["gandalf", "gandalf el gris", "mithrandir"],
 *   "quotes": ["frase 1", "frase 2", "frase 3", "frase 4"]
 * }
 * </pre>
 *
 * <p>Al cargar se valida cada personaje: debe tener exactamente 4 frases y una imagen
 * existente. Los personajes inválidos se omiten con un aviso en el registro.</p>
 */
public final class CharacterCatalog {

    private static final String TAG = "TCP-SERVIDOR";

    private final List<MovieCharacter> characters;

    private CharacterCatalog(List<MovieCharacter> characters) {
        this.characters = List.copyOf(characters);
    }

    /**
     * Lee y valida el archivo de personajes.
     *
     * @param file    ruta de characters.json
     * @param baseDir carpeta desde la que se resuelven las rutas de las imágenes
     * @return catálogo con los personajes válidos
     * @throws IOException si el archivo no existe, no es JSON válido o no tiene personajes válidos
     */
    public static CharacterCatalog load(Path file, Path baseDir) throws IOException {
        if (!Files.exists(file)) {
            throw new IOException("No se encuentra el archivo de personajes: " + file.toAbsolutePath());
        }
        JSONArray array;
        try {
            array = new JSONObject(Files.readString(file, StandardCharsets.UTF_8)).getJSONArray("characters");
        } catch (JSONException e) {
            throw new IOException("El archivo " + file + " no tiene el formato esperado: " + e.getMessage(), e);
        }

        List<MovieCharacter> valid = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            try {
                valid.add(parse(array.getJSONObject(i), baseDir));
            } catch (JSONException | IllegalArgumentException e) {
                Log.error(TAG, "Personaje #" + (i + 1) + " omitido: " + e.getMessage());
            }
        }
        if (valid.isEmpty()) {
            throw new IOException("El archivo " + file + " no contiene personajes válidos.");
        }
        return new CharacterCatalog(valid);
    }

    private static MovieCharacter parse(JSONObject json, Path baseDir) {
        String id = json.getString("id");
        String name = json.getString("name");
        String film = json.optString("film", "");
        Path image = baseDir.resolve(json.getString("image")).normalize();
        if (!Files.isRegularFile(image)) {
            throw new IllegalArgumentException(name + ": no existe la imagen " + image);
        }

        JSONArray quotesJson = json.getJSONArray("quotes");
        List<String> quotes = new ArrayList<>();
        for (int i = 0; i < quotesJson.length(); i++) {
            String quote = quotesJson.getString(i).trim();
            if (!quote.isEmpty()) {
                quotes.add(quote);
            }
        }
        if (quotes.size() != MovieCharacter.QUOTES_PER_CHARACTER) {
            throw new IllegalArgumentException(name + ": debe tener exactamente "
                    + MovieCharacter.QUOTES_PER_CHARACTER + " frases y tiene " + quotes.size());
        }

        // El nombre siempre cuenta como respuesta válida, además de los alias.
        Set<String> aliases = new LinkedHashSet<>();
        aliases.add(TextUtils.normalize(name));
        JSONArray aliasesJson = json.optJSONArray("aliases");
        if (aliasesJson != null) {
            for (int i = 0; i < aliasesJson.length(); i++) {
                String alias = TextUtils.normalize(aliasesJson.getString(i));
                if (!alias.isEmpty()) {
                    aliases.add(alias);
                }
            }
        }
        return new MovieCharacter(id, name, film, image, List.copyOf(aliases), List.copyOf(quotes));
    }

    /** @return personajes válidos (lista inmutable) */
    public List<MovieCharacter> all() {
        return characters;
    }

    /** @return cantidad de personajes válidos */
    public int size() {
        return characters.size();
    }
}
