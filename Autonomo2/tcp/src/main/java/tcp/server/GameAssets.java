package tcp.server;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import common.util.ImageCodec;
import common.util.Log;

/**
 * Imágenes que envía el servidor, cargadas una sola vez al iniciar y guardadas ya
 * codificadas en Base64 (así cada envío no vuelve a leer el disco).
 *
 * <ul>
 *   <li>{@code img/game/welcome.jpg}: bienvenida.</li>
 *   <li>{@code img/game/win.jpg}: felicitaciones (victoria).</li>
 *   <li>{@code img/game/lose.jpg}: derrota (se acabó el tiempo).</li>
 *   <li>{@code img/characters/<id>.jpg}: imagen asociada a cada personaje.</li>
 * </ul>
 *
 * <p>Si falta alguna imagen, el servidor sigue funcionando y envía el mensaje sin imagen;
 * el cliente muestra en su lugar una tarjeta con el texto.</p>
 */
public final class GameAssets {

    private static final String TAG = "TCP-SERVIDOR";

    /** Formato de todas las imágenes del juego. */
    public static final String FORMAT = "jpg";

    private final String welcome;
    private final String win;
    private final String lose;
    private final Map<String, String> characterImages;

    private GameAssets(String welcome, String win, String lose, Map<String, String> characterImages) {
        this.welcome = welcome;
        this.win = win;
        this.lose = lose;
        this.characterImages = Map.copyOf(characterImages);
    }

    /**
     * Carga todas las imágenes.
     *
     * @param baseDir carpeta raíz del proyecto
     * @param catalog personajes (cada uno indica su imagen)
     * @return imágenes listas para enviarse
     */
    public static GameAssets load(Path baseDir, CharacterCatalog catalog) {
        Map<String, String> images = new HashMap<>();
        for (MovieCharacter character : catalog.all()) {
            String encoded = encode(character.image());
            if (encoded != null) {
                images.put(character.id(), encoded);
            }
        }
        return new GameAssets(
                encode(baseDir.resolve("img/game/welcome.jpg")),
                encode(baseDir.resolve("img/game/win.jpg")),
                encode(baseDir.resolve("img/game/lose.jpg")),
                images);
    }

    private static String encode(Path file) {
        try {
            return ImageCodec.encodeFile(file);
        } catch (IOException e) {
            Log.error(TAG, "No se pudo leer la imagen " + file + " (se enviará sin imagen): " + e.getMessage());
            return null;
        }
    }

    /** @return imagen de bienvenida en Base64, o {@code null} */
    public String welcome() {
        return welcome;
    }

    /** @return imagen de felicitaciones en Base64, o {@code null} */
    public String win() {
        return win;
    }

    /** @return imagen de derrota en Base64, o {@code null} */
    public String lose() {
        return lose;
    }

    /**
     * @param character personaje
     * @return imagen asociada al personaje en Base64, o {@code null}
     */
    public String imageFor(MovieCharacter character) {
        return characterImages.get(character.id());
    }
}
