# ¿Quién lo dijo? Juego cliente-servidor con TCP/UDP y protocolo JSON

**Aprendizaje Autónomo 2, evaluación de las unidades 2 y 3**
Principios de sistemas de software distribuido (1-SOF-5A)
Autor: Juan José Reyes Dávila (`juanjobjj98`)

**Video de demostración:** PEGAR_AQUI_EL_ENLACE_DEL_VIDEO

---

## Contenido

1. [Descripción general](#1-descripción-general)
2. [Checklist de requisitos cumplidos](#2-checklist-de-requisitos-cumplidos)
3. [Estructura del proyecto](#3-estructura-del-proyecto)
4. [Requisitos previos](#4-requisitos-previos)
5. [Compilar y ejecutar con Gradle](#5-compilar-y-ejecutar-con-gradle)
6. [Cómo se juega](#6-cómo-se-juega)
7. [Sistema de puntos y marcador](#7-sistema-de-puntos-y-marcador)
8. [Protocolo JSON](#8-protocolo-json)
9. [Diagrama UML](#9-diagrama-uml)
10. [Robustez y manejo de errores](#10-robustez-y-manejo-de-errores)
11. [Decisiones de diseño](#11-decisiones-de-diseño)
12. [Código base y créditos](#12-código-base-y-créditos)

---

## 1. Descripción general

**¿Quién lo dijo?** es un juego cliente-servidor en Java. El servidor muestra la frase que dijo un personaje de película y el jugador debe adivinar quién la dijo.

- El **servidor TCP** mantiene 8 personajes. Cada uno tiene **4 frases (pistas)** y una **imagen asociada**. Por cada pista envía al cliente la imagen y la frase dentro de un mensaje JSON.
- El **cliente TCP** usa la interfaz gráfica del código base (`ClientGui`, `PicturePanel`, `OutputPanel` y `GridMaker`). Muestra la imagen con la frase dibujada encima, la barra de estado (puntos, aciertos y cuenta regresiva) y el área de mensajes.
- El jugador tiene **1 minuto para acertar 3 frases distintas**. Si lo logra, el servidor envía la imagen de **felicitaciones**; si se acaba el tiempo, envía la imagen de **derrota**. Luego pregunta si desea seguir jugando. Si la respuesta es no, cierra la conexión con ese cliente y queda disponible para aceptar uno nuevo.
- Hay **sistema de puntos** (más intentos y más pistas dan menos puntos) y un **marcador persistente** guardado en `data/leaderboard.json`.
- La **versión UDP** es reducida: el cliente envía su nombre en un datagrama y el servidor responde con una imagen asociada a ese nombre.

Toda la comunicación usa un protocolo propio en JSON, llamado **QLD** ("¿Quién Lo Dijo?"). Todos los mensajes tienen la misma estructura: encabezado (`header`) y contenido (`payload`).

## 2. Checklist de requisitos cumplidos

| Requisito del enunciado | Estado | Dónde se cumple |
|---|---|---|
| Cliente y servidor programados por el estudiante, comunicación TCP con protocolo personalizado en JSON | ✅ | `tcp/` y sección [8](#8-protocolo-json) |
| El servidor mantiene personajes con **4 frases** y **una imagen** cada uno | ✅ | `data/characters.json` e `img/characters/`; `CharacterCatalog` rechaza personajes que no tengan exactamente 4 frases |
| El servidor envía una **imagen con una frase** del personaje | ✅ | Mensaje `question` (campos `image` y `quote`) |
| El cliente muestra la imagen y la frase en la **interfaz gráfica proporcionada** | ✅ | `GameClient` + `ClientGui` / `PicturePanel` / `OutputPanel` |
| Comando `guess` (intento de respuesta) | ✅ | `guess <personaje>` o solo el nombre |
| Comando `more` (otra frase del mismo personaje, hasta 4) | ✅ | Error `NO_MORE_CLUES` si ya se vieron las 4 |
| Comando `next` (nuevo personaje) | ✅ | Cambia de personaje sin sumar puntos |
| Temporizador: 1 minuto para acertar 3 frases distintas | ✅ | `Game` y `ClientSession` (SO_TIMEOUT del socket) |
| Imagen de **felicitaciones** al ganar e imagen de **derrota** al perder | ✅ | `game_over` con `img/game/win.jpg` o `img/game/lose.jpg` |
| Al terminar, el servidor pregunta si desea seguir jugando; con "no" cierra la conexión y acepta un cliente nuevo | ✅ | `replay` → `bye` y cierre; el servidor sigue aceptando clientes |
| Versión UDP: el cliente envía su nombre y el servidor responde con una imagen | ✅ | `udp/` (sección [8.7](#87-protocolo-udp-versión-reducida)) |
| Carpetas separadas `tcp/` y `udp/` | ✅ | Más `common/` con el código compartido |
| Proyecto ejecutable con Gradle; cliente y servidor con `localhost` y `8080` por defecto | ✅ | Gradle Wrapper incluido (sección [5](#5-compilar-y-ejecutar-con-gradle)) |
| Protocolo JSON definido: tipos de mensaje, encabezados, payload y errores | ✅ | Sección [8](#8-protocolo-json) |
| Sistema de puntos según los intentos por frase (más intentos = menos puntos) | ✅ | `Scoring` (sección [7](#7-sistema-de-puntos-y-marcador)) |
| Marcador mostrado al inicio y al final de la partida | ✅ | Mensajes `greeting` y `game_over` (y comando `leaderboard`) |
| Marcador **persistente** (puntos extra) | ✅ | `data/leaderboard.json`, escritura segura con archivo temporal |
| Manejo de tiempos, errores y robustez | ✅ | Sección [10](#10-robustez-y-manejo-de-errores) |
| README con descripción, checklist, instrucciones, UML y protocolo | ✅ | Este documento |
| Diagrama UML principal | ✅ | `docs/uml-clases.png` (sección [9](#9-diagrama-uml)) |
| Imágenes del juego en `img/`, incluidas felicitación y derrota | ✅ | `img/game/`, `img/characters/`, `img/udp/` |
| Video de demostración | ✅ | Enlace al inicio de este documento |

## 3. Estructura del proyecto

```
Autonomo2/
├── README.md                     <- este documento
├── settings.gradle               <- declara los módulos common, tcp y udp
├── build.gradle                  <- configuración común y atajos tcpServer, tcpClient, udpServer, udpClient
├── gradlew / gradlew.bat         <- Gradle Wrapper (descarga Gradle 8.14.3 automáticamente)
├── gradle/wrapper/
├── common/                       <- código compartido por TCP y UDP
│   ├── build.gradle
│   └── src/main/java/common/
│       ├── gui/        ClientGui, PicturePanel, OutputPanel, GridMaker (código base) + CardRenderer
│       ├── net/        NetworkUtils, JsonUtils (enmarcado por longitud y conversión JSON)
│       ├── protocol/   Message (sobre header/payload), ErrorCode, ProtocolException
│       └── util/       TextUtils, ImageCodec, Log
├── tcp/                          <- implementación completa con TCP
│   ├── build.gradle              <- tareas runServer y runClient
│   └── src/main/java/tcp/
│       ├── protocol/   MessageType (tipos de mensaje TCP)
│       ├── server/     GameServer, ClientSession, Game, Scoring, CharacterCatalog,
│       │               MovieCharacter, Leaderboard, GameAssets, GameConfig
│       └── client/     GameClient, ServerConnection, CommandParser
├── udp/                          <- implementación reducida con UDP
│   ├── build.gradle              <- tareas runServer y runClient
│   └── src/main/java/udp/
│       ├── server/     UdpImageServer
│       └── client/     UdpImageClient, UdpRequester
├── img/                          <- imágenes del juego
│   ├── characters/     imagen asociada a cada personaje (8)
│   ├── game/           welcome.jpg, win.jpg (felicitaciones), lose.jpg (derrota)
│   └── udp/            imágenes que responde el servidor UDP (8)
├── data/
│   ├── characters.json           <- personajes, alias aceptados y sus 4 frases
│   └── leaderboard.json          <- marcador persistente (se crea al jugar)
└── docs/
    ├── uml-clases.png / .svg / .dot   <- diagrama UML principal
    ├── secuencia-tcp.png              <- secuencia del protocolo TCP
    └── secuencia-udp.png              <- secuencia del protocolo UDP
```

## 4. Requisitos previos

- **JDK 21** (por ejemplo, Eclipse Temurin 21 o Microsoft Build of OpenJDK 21). Para comprobarlo: `java -version`.
- **No hace falta instalar Gradle.** El Gradle Wrapper (`gradlew` / `gradlew.bat`) descarga Gradle 8.14.3 la primera vez. Se usa la serie 8.x porque el curso trabaja con Java 21. La dependencia `org.json` se descarga de Maven Central.
- Conexión a Internet solo en la primera compilación (descargas de Gradle y de `org.json`).

## 5. Compilar y ejecutar con Gradle

Todos los comandos se ejecutan **en la carpeta del proyecto** (`Autonomo2/`). En Linux o macOS se usa `./gradlew`; en Windows, `gradlew.bat` (en PowerShell: `.\gradlew.bat`).

> **PowerShell:** escribe entre comillas los parámetros que contienen puntos, por ejemplo `.\gradlew.bat :tcp:runClient "-Phost=192.168.1.20"`. Sin comillas, PowerShell puede cortar el argumento en el primer punto y Gradle recibiría `host=192`.

### 5.1 Compilar

```bash
./gradlew build            # Linux / macOS
.\gradlew.bat build        # Windows (PowerShell)
```

### 5.2 Versión TCP (completa)

Con los parámetros por defecto (`localhost` y puerto `8080`), en dos terminales:

```bash
./gradlew :tcp:runServer   # Terminal 1: servidor TCP en el puerto 8080
./gradlew :tcp:runClient   # Terminal 2: cliente TCP conectado a localhost:8080
```

Atajos equivalentes desde la raíz: `./gradlew tcpServer` y `./gradlew tcpClient`.

Con otros parámetros:

```bash
./gradlew :tcp:runServer -Pport=9000
./gradlew :tcp:runClient -Phost=192.168.1.20 -Pport=9000
```

Parámetros opcionales del servidor (útiles para pruebas; los valores por defecto cumplen el enunciado):

| Parámetro | Por defecto | Significado |
|---|---|---|
| `-Pseconds=60` | 60 | Duración de la partida en segundos |
| `-Ptarget=3` | 3 | Frases que hay que acertar para ganar |
| `-PmaxClients=5` | 5 | Clientes atendidos al mismo tiempo |

> Sugerencia: agregar `--console=plain` al comando del servidor deja el registro más limpio (sin la barra de progreso de Gradle).

### 5.3 Versión UDP (reducida)

```bash
./gradlew :udp:runServer   # Terminal 1: servidor UDP en el puerto 8080
./gradlew :udp:runClient   # Terminal 2: cliente UDP para localhost:8080
./gradlew :udp:runClient -Phost=192.168.1.20 -Pport=8080   # servidor en otro equipo
```

Atajos: `./gradlew udpServer` y `./gradlew udpClient`. TCP y UDP pueden usar el puerto 8080 al mismo tiempo porque son protocolos distintos.

### 5.4 Ejecución remota (servidor en otro sistema)

El servidor escucha en **todas las interfaces de red**. Al iniciar, muestra en el registro las direcciones IPv4 del equipo:

```
[21:30:05] [TCP-SERVIDOR] Servidor TCP escuchando en el puerto 8080 (todas las interfaces).
[21:30:05] [TCP-SERVIDOR] Direcciones IPv4 de este equipo: 172.24.80.5 (eth0)
```

1. En el sistema remoto (máquina virtual Linux, otro equipo o una instancia en la nube como AWS EC2), instalar JDK 21, clonar el repositorio y ejecutar `./gradlew :tcp:runServer` (o `:udp:runServer`).
2. En la máquina del cliente, indicar la IP del servidor con `-Phost`, por ejemplo `./gradlew :tcp:runClient -Phost=172.24.80.5` o, en PowerShell, `.\gradlew.bat :tcp:runClient "-Phost=172.24.80.5"`.
3. En la nube, el grupo de seguridad debe permitir la entrada al puerto **8080 TCP** y **8080 UDP**.

## 6. Cómo se juega

1. Al conectarse, el servidor envía la **bienvenida** con su imagen. El jugador escribe su **nombre**.
2. El servidor saluda y muestra el **marcador**. Con `start` comienza la partida y el temporizador de 60 s.
3. Se muestra la **imagen asociada** al personaje con la **frase** dibujada encima ("PISTA 1 DE 4").
4. El jugador escribe el nombre del personaje. No importan las mayúsculas, las tildes ni los signos, se aceptan alias (por ejemplo "Guasón" o "Joker", "Iron Man" o "Tony Stark") y se tolera un error de tipeo en nombres largos.
5. Al acertar se pasa automáticamente al siguiente personaje. Con **3 aciertos antes de 60 s** se gana.

| Escribe en el cliente | Mensaje que se envía | Acción |
|---|---|---|
| tu nombre (al inicio) | `name` | Identificarse |
| `start` (o `jugar`) | `start` | Iniciar la partida |
| `Darth Vader` o `guess Darth Vader` | `guess` | Intentar adivinar |
| `more` (o `mas`, `pista`) | `more` | Otra frase del mismo personaje (máximo 4) |
| `next` (o `siguiente`) | `next` | Cambiar a otro personaje |
| `leaderboard` (o `marcador`) | `leaderboard` | Ver el marcador |
| `si` / `no` (al terminar) | `replay` | Jugar otra vez o cerrar la sesión |
| `quit` (o `salir`) | `quit` | Terminar la sesión |
| `ayuda` | (local) | Mostrar los comandos |
| `/debug` | (local) | Mostrar u ocultar los JSON enviados y recibidos |
| `/<tipo>` y `/raw <texto>` | tipo inventado / texto sin JSON | Pruebas de manejo de errores (sección [10](#10-robustez-y-manejo-de-errores)) |

Cerrar la ventana también cierra la sesión de forma ordenada: el cliente envía `quit` antes de salir.

## 7. Sistema de puntos y marcador

**Puntos por frase acertada** (clase `Scoring`):

```
puntos = max(1, 10 - 3 x (intentos - 1) - 2 x (pistas vistas - 1))
```

| Situación al acertar | Intentos | Pistas vistas | Puntos |
|---|---|---|---|
| Al primer intento con la primera frase | 1 | 1 | **10** |
| Al segundo intento | 2 | 1 | **7** |
| Al tercer intento | 3 | 1 | **4** |
| Al primer intento después de pedir 1 pista (`more`) | 1 | 2 | **8** |
| Muchos intentos y pistas | 5 | 4 | **1** (mínimo) |

- `next` no suma ni resta puntos (solo cambia de personaje).
- **Bono de victoria:** +1 punto por cada 5 segundos que sobren al ganar (por ejemplo, 20 s sobrantes = +4).

**Marcador** (clase `Leaderboard`):

- Se muestra **al inicio** (mensaje `greeting`), **al final** de cada partida (`game_over`) y en cualquier momento con `leaderboard`.
- Por jugador guarda el mejor puntaje, el puntaje acumulado, las partidas jugadas y las victorias. El orden es: mejor puntaje, luego victorias y luego nombre.
- **Es persistente:** se guarda en `data/leaderboard.json` al terminar cada partida y se recupera al reiniciar el servidor. Para no dañar el archivo si el proceso se interrumpe, primero se escribe un archivo temporal y luego se reemplaza el original. Si al iniciar el archivo está dañado, se respalda con otro nombre y se empieza un marcador vacío.

```json
{
  "version": 1,
  "updated": "2026-12-05T02:10:41Z",
  "players": [
    {"name": "JJ", "bestScore": 41, "totalScore": 58, "gamesPlayed": 2, "wins": 1, "lastPlayed": "2026-12-05T02:10:41Z"}
  ]
}
```

## 8. Protocolo JSON

### 8.1 Transporte y enmarcado

| | TCP | UDP |
|---|---|---|
| Conexión | Sí (una por jugador) | No (cada mensaje es independiente) |
| Formato en la red | `[4 bytes: longitud big-endian][JSON en UTF-8]` | Un datagrama = un JSON en UTF-8 |
| Tamaño máximo | 8 MB por mensaje | 65 507 bytes por datagrama (límite de UDP sobre IPv4) |
| Pérdida de mensajes | TCP garantiza la entrega | El cliente espera 2 s y retransmite (máximo 3 intentos) |

TCP entrega un **flujo de bytes sin fronteras**, por eso cada mensaje se **enmarca por longitud explícita**. Primero se envía un entero de 4 bytes en orden de red con la cantidad de bytes del JSON y luego el JSON (`NetworkUtils.send` / `receive`). El receptor lee exactamente esa cantidad de bytes, repitiendo `read()` hasta completarla. Las imágenes viajan dentro del JSON codificadas en **Base64**.

### 8.2 Estructura de todos los mensajes

```json
{
  "header": {
    "protocol": "QLD",
    "version": 1,
    "type": "guess",
    "seq": 7,
    "replyTo": 6
  },
  "payload": {
    "answer": "Darth Vader"
  }
}
```

| Campo | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `header.protocol` | texto | sí | Siempre `"QLD"` |
| `header.version` | entero | sí | Versión del protocolo (`1`) |
| `header.type` | texto | sí | Tipo de mensaje; define los campos del payload |
| `header.seq` | entero ≥ 0 | sí | Número de secuencia del emisor (cada lado cuenta los suyos, desde 1) |
| `header.replyTo` | entero | en respuestas | `seq` del mensaje al que se responde. Los avisos que el servidor envía por iniciativa propia (`welcome` y el `game_over` por fin de tiempo) no lo llevan |
| `payload` | objeto | sí | Contenido propio del tipo; puede ser `{}` |

### 8.3 Mensajes TCP

**Cliente → servidor**

| `type` | Campos del `payload` | Estado en que es válido | Respuesta del servidor |
|---|---|---|---|
| `name` | `name`: texto de 1 a 20 caracteres (letras, números, espacio, `.`, `-`, `_`) | Esperando nombre | `greeting` |
| `start` | (vacío) | Listo para jugar | `question` |
| `guess` | `answer`: texto de 1 a 60 caracteres | Jugando | `guess_result` (+ `question` o `game_over` si acierta) |
| `more` | (vacío) | Jugando | `question` (misma figura, frase siguiente) o error `NO_MORE_CLUES` |
| `next` | (vacío) | Jugando | `question` (personaje nuevo) |
| `leaderboard` | (vacío) | Cualquiera | `leaderboard` |
| `replay` | `answer`: `"si"` o `"no"` | Partida terminada | `question` (si) o `bye` y cierre (no) |
| `quit` | (vacío) | Cualquiera | `bye` y cierre |

**Servidor → cliente**

| `type` | Campos del `payload` | Cuándo se envía |
|---|---|---|
| `welcome` | `message`, `prompt`, `rules` {`seconds`, `target`, `cluesPerCharacter`, `characters`}, `commands`, `image`, `imageFormat` | Al aceptar la conexión (primer mensaje) |
| `greeting` | `message`, `player`, `leaderboard` (lista), `prompt` | Respuesta a `name` |
| `question` | `message`, `quote`, `clue` (1 a 4), `totalClues` (4), `round`, `correctCount`, `target`, `points`, `remainingMs`, `image`, `imageFormat` | Respuesta a `start`, `more`, `next` y después de cada acierto |
| `guess_result` | `message`, `answer`, `correct`, `character` y `film` (si acertó), `correctCount`, `target`, `points`, `pointsEarned`, `attempts`, `remainingMs` | Respuesta a `guess` |
| `game_over` | `message`, `result` (`"win"` o `"lose"`), `rank`, `character` y `film` (si perdió), `correctCount`, `target`, `points`, `bonus`, `newRecord`, `prompt`, `leaderboard`, `image`, `imageFormat` | Al acertar la meta o al vencer el temporizador |
| `leaderboard` | `persistent`, `leaderboard`: lista de {`rank`, `name`, `bestScore`, `wins`, `gamesPlayed`} | Respuesta a `leaderboard` |
| `bye` | `message` | Respuesta a `replay` "no", a `quit` o por inactividad (5 min); después el servidor cierra el socket |
| `error` | `code`, `message`, `requestType` (si se conoce) | Ante cualquier mensaje inválido (sección 8.5) |

Estados de la sesión en el servidor (`ClientSession.State`):

```
WAITING_NAME --name--> READY --start--> PLAYING --(3 aciertos | fin del tiempo)--> GAME_OVER
                                           ^                                        |
                                           +------------- replay "si" --------------+
GAME_OVER --replay "no"--> CLOSED          (cualquier estado) --quit--> CLOSED
```

### 8.4 Ejemplos de mensajes TCP

Las imágenes en Base64 aparecen recortadas. Estos son mensajes reales capturados de una partida.

**1. Bienvenida** (servidor → cliente, sin `replyTo`):

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "welcome", "seq": 1},
  "payload": {
    "message": "Bienvenido a ¿Quién lo dijo? Adivina qué personaje de película dijo cada frase.",
    "prompt": "Escribe tu nombre para comenzar.",
    "rules": {"seconds": 60, "target": 3, "cluesPerCharacter": 4, "characters": 8},
    "commands": ["name", "start", "guess", "more", "next", "leaderboard", "replay", "quit"],
    "imageFormat": "jpg",
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

**2. Nombre y saludo con el marcador inicial:**

```json
{"header": {"protocol": "QLD", "version": 1, "type": "name", "seq": 1}, "payload": {"name": "JJ"}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "greeting", "seq": 2, "replyTo": 1},
  "payload": {
    "message": "¡Hola, JJ! Este es el marcador actual.",
    "player": "JJ",
    "prompt": "Escribe start para comenzar (tienes 60 segundos para adivinar 3 frases).",
    "leaderboard": []
  }
}
```

**3. Inicio de la partida: imagen y frase**

```json
{"header": {"protocol": "QLD", "version": 1, "type": "start", "seq": 2}, "payload": {}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "question", "seq": 3, "replyTo": 2},
  "payload": {
    "message": "¡Comienza la partida! Tienes 60 segundos para adivinar 3 frases.",
    "quote": "Encuentro tu falta de fe perturbadora.",
    "clue": 1,
    "totalClues": 4,
    "round": 1,
    "correctCount": 0,
    "target": 3,
    "points": 0,
    "remainingMs": 59995,
    "imageFormat": "jpg",
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

**4. Intento incorrecto:**

```json
{"header": {"protocol": "QLD", "version": 1, "type": "guess", "seq": 3}, "payload": {"answer": "Yoda"}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "guess_result", "seq": 4, "replyTo": 3},
  "payload": {
    "message": "Incorrecto (intento 1). Vuelve a intentar, escribe more para otra frase o next para cambiar de personaje.",
    "answer": "Yoda",
    "correct": false,
    "correctCount": 0,
    "target": 3,
    "points": 0,
    "pointsEarned": 0,
    "attempts": 1,
    "remainingMs": 59988
  }
}
```

**5. `more`: otra frase del mismo personaje** (`next` responde igual, con `clue: 1` y un personaje nuevo):

```json
{"header": {"protocol": "QLD", "version": 1, "type": "more", "seq": 4}, "payload": {}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "question", "seq": 5, "replyTo": 4},
  "payload": {
    "message": "Otra frase del mismo personaje.",
    "quote": "No conoces el poder del lado oscuro.",
    "clue": 2,
    "totalClues": 4,
    "round": 1,
    "correctCount": 0,
    "target": 3,
    "points": 0,
    "remainingMs": 59985,
    "imageFormat": "jpg",
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

**6. Acierto.** El servidor responde `guess_result` y, a continuación, el siguiente `question` (o `game_over` si era el tercer acierto):

```json
{"header": {"protocol": "QLD", "version": 1, "type": "guess", "seq": 6}, "payload": {"answer": "Mufasa"}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "guess_result", "seq": 7, "replyTo": 6},
  "payload": {
    "message": "¡Correcto! Era Mufasa, de «El Rey León». +10 puntos.",
    "answer": "Mufasa",
    "correct": true,
    "character": "Mufasa",
    "film": "El Rey León",
    "correctCount": 1,
    "target": 3,
    "points": 10,
    "pointsEarned": 10,
    "attempts": 1,
    "remainingMs": 59982
  }
}
```

**7. Victoria** (imagen de felicitaciones, puntos, marcador final y pregunta para seguir):

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "game_over", "seq": 12, "replyTo": 8},
  "payload": {
    "message": "¡Felicitaciones, JJ! Adivinaste 3 frases a tiempo. Bono por tiempo sobrante: +11.",
    "result": "win",
    "rank": 1,
    "correctCount": 3,
    "target": 3,
    "points": 41,
    "bonus": 11,
    "newRecord": true,
    "prompt": "¿Deseas jugar otra vez? Escribe si o no.",
    "leaderboard": [{"rank": 1, "name": "JJ", "bestScore": 41, "wins": 1, "gamesPlayed": 1}],
    "imageFormat": "jpg",
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

**8. Derrota por tiempo.** Lo envía el servidor por iniciativa propia, por eso no lleva `replyTo`. Revela de quién era la última frase:

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "game_over", "seq": 4},
  "payload": {
    "message": "¡Se acabó el tiempo! Lograste 0 de 3 aciertos.",
    "result": "lose",
    "rank": 1,
    "character": "Joker (Guasón)",
    "film": "Batman: El caballero de la noche",
    "correctCount": 0,
    "target": 3,
    "points": 0,
    "bonus": 0,
    "newRecord": false,
    "prompt": "¿Deseas jugar otra vez? Escribe si o no.",
    "leaderboard": [{"rank": 1, "name": "Luis", "bestScore": 0, "wins": 0, "gamesPlayed": 1}],
    "imageFormat": "jpg",
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

**9. No seguir jugando: despedida y cierre de la conexión.**

```json
{"header": {"protocol": "QLD", "version": 1, "type": "replay", "seq": 10}, "payload": {"answer": "no"}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "bye", "seq": 14, "replyTo": 10}, "payload": {"message": "Gracias por jugar, JJ. ¡Hasta pronto!"}}
```

Con `{"answer": "si"}` el servidor inicia otra partida y responde con un `question` nuevo.

**10. Marcador a pedido:**

```json
{"header": {"protocol": "QLD", "version": 1, "type": "leaderboard", "seq": 9}, "payload": {}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "leaderboard", "seq": 13, "replyTo": 9},
  "payload": {
    "persistent": true,
    "leaderboard": [{"rank": 1, "name": "JJ", "bestScore": 41, "wins": 1, "gamesPlayed": 1}]
  }
}
```

### 8.5 Mensajes de error

Todos los errores tienen `header.type = "error"`. El payload lleva `code`, `message` y, cuando se conoce, `requestType`. En `header.replyTo` va el `seq` del mensaje que causó el error, si se pudo leer. **Ningún error cierra la sesión**, salvo un enmarcado imposible (`MESSAGE_TOO_LARGE` en TCP), porque el flujo queda desincronizado, y `SERVER_BUSY`.

| `code` | Cuándo ocurre |
|---|---|
| `BAD_JSON` | El contenido recibido no es un objeto JSON válido |
| `BAD_ENVELOPE` | Falta `header` o `payload`, `protocol` no es `"QLD"`, o falta `type` o `seq` |
| `UNSUPPORTED_VERSION` | `header.version` distinta de 1 |
| `UNKNOWN_TYPE` | El tipo de mensaje no existe en el protocolo |
| `INVALID_STATE` | El tipo existe pero no es válido en ese momento (por ejemplo, `more` sin partida en curso) |
| `INVALID_FIELD` | Falta un campo del payload o su valor es inválido (nombre vacío o muy largo, `replay` distinto de si/no...) |
| `NO_MORE_CLUES` | Se pidió `more` después de ver las 4 frases del personaje |
| `MESSAGE_TOO_LARGE` | TCP: el encabezado indica más de 8 MB. UDP: la solicitud supera 4 KB o la respuesta no cabe en un datagrama |
| `SERVER_BUSY` | Se superó el máximo de clientes simultáneos; el servidor cierra esa conexión |
| `INTERNAL_ERROR` | Error inesperado del servidor (la sesión continúa) |

Ejemplos reales:

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 2}, "payload": {"code": "BAD_JSON", "message": "El mensaje no es un JSON válido: A JSONObject text must begin with '{' at 1 [character 2 line 1]"}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 6}, "payload": {"code": "BAD_ENVELOPE", "message": "Falta el objeto \"header\"."}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 3, "replyTo": 1}, "payload": {"code": "UNKNOWN_TYPE", "message": "Tipo de mensaje desconocido: \"hackear\". Tipos válidos: name, start, guess, more, next, leaderboard, replay, quit.", "requestType": "hackear"}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 4, "replyTo": 2}, "payload": {"code": "INVALID_STATE", "message": "Primero envía tu nombre.", "requestType": "more"}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 5, "replyTo": 3}, "payload": {"code": "INVALID_FIELD", "message": "El nombre solo puede tener letras, números, espacios, punto o guion (máximo 20 caracteres).", "requestType": "name"}}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 12, "replyTo": 9}, "payload": {"code": "NO_MORE_CLUES", "message": "Ya viste las 4 frases de este personaje. Adivina o escribe next para cambiar de personaje.", "requestType": "more"}}
```

### 8.6 Diagrama de secuencia (TCP)

![Secuencia del protocolo TCP](docs/secuencia-tcp.png)

### 8.7 Protocolo UDP (versión reducida)

Un intercambio = una solicitud `name` y una respuesta `image` (o `error`), cada una en **un solo datagrama**.

| Dirección | `type` | Campos del `payload` |
|---|---|---|
| cliente → servidor | `name` | `name`: texto de 1 a 30 caracteres |
| servidor → cliente | `image` | `name`, `message`, `imageId`, `imageFormat`, `imageBytes`, `image` (Base64) |
| servidor → cliente | `error` | `code`, `message`, `requestType` |

- **Imagen asociada al nombre:** el servidor calcula el CRC32 del nombre normalizado y elige una de las 8 imágenes de `img/udp/`. El mismo nombre recibe siempre la misma imagen. El cliente la muestra con el saludo dibujado encima.
- **Tamaño:** la respuesta completa debe caber en 65 507 bytes. Si no cabe, el servidor vuelve a comprimir la imagen (menor calidad JPEG y menor tamaño) hasta que quepa.
- **Pérdidas:** UDP no garantiza la entrega. El cliente espera **2 s** y, si no hay respuesta, reenvía la misma solicitud (mismo `seq`), con un máximo de **3 intentos** en total. Descarta las respuestas cuyo `replyTo` no coincide (respuestas tardías) y avisa si el destino responde "puerto inalcanzable".

```json
{"header": {"protocol": "QLD", "version": 1, "type": "name", "seq": 1}, "payload": {"name": "JJ"}}
```

```json
{
  "header": {"protocol": "QLD", "version": 1, "type": "image", "seq": 1, "replyTo": 1},
  "payload": {
    "message": "¡Hola, JJ! Esta es la imagen asociada a tu nombre.",
    "name": "JJ",
    "imageId": "avatar-4",
    "imageFormat": "jpg",
    "imageBytes": 26178,
    "image": "/9j/4AAQSkZJRgABAQAAAQAB...(Base64 recortado)"
  }
}
```

```json
{"header": {"protocol": "QLD", "version": 1, "type": "error", "seq": 2, "replyTo": 2}, "payload": {"code": "INVALID_FIELD", "message": "El campo payload.name es obligatorio y debe ser texto no vacío.", "requestType": "name"}}
```

![Secuencia del protocolo UDP](docs/secuencia-udp.png)

## 9. Diagrama UML

![Diagrama UML de clases](docs/uml-clases.png)

Versión vectorial: [`docs/uml-clases.svg`](docs/uml-clases.svg). Fuente para Graphviz: [`docs/uml-clases.dot`](docs/uml-clases.dot).

Lectura del diagrama:

- **Arriba, los clientes** (`tcp.client`, `udp.client`). Implementan `ClientGui.InputListener` para recibir lo que escribe el usuario en la GUI del código base.
- **Al medio, el código común**: la GUI adaptada (`common.gui`) y el enmarcado y el protocolo (`common.net`, `common.protocol`).
- **Abajo, los servidores.** `GameServer` acepta conexiones y crea una `ClientSession` (un hilo) por cliente. La sesión aplica las reglas con `Game` y `Scoring` y comparte el `Leaderboard` persistente, que está sincronizado.
- Las flechas gruesas verde y azul representan la comunicación por la red (TCP y UDP en el puerto 8080).

## 10. Robustez y manejo de errores

| Situación | Comportamiento |
|---|---|
| JSON mal formado, tipo desconocido, campo faltante o inválido, versión distinta | Respuesta `error` con su código; la sesión continúa |
| Comando en un estado incorrecto (por ejemplo, `more` antes de `start`) | `error` `INVALID_STATE` con una pista de qué hacer |
| Encabezado de longitud imposible (TCP) | `error` `MESSAGE_TOO_LARGE` y cierre (el flujo quedó desincronizado) |
| Lecturas parciales de TCP (imágenes grandes) | `NetworkUtils` repite `read()` hasta completar el mensaje |
| El jugador no responde y se acaba el tiempo | El servidor espera con `SO_TIMEOUT` igual al tiempo restante y envía `game_over` (derrota) sin esperar al cliente |
| Sesión inactiva fuera de partida (5 min) | `bye` por inactividad y cierre: la sesión no queda colgada |
| El cliente cierra la ventana | Envía `quit`; el servidor responde `bye` y libera el socket |
| El cliente se desconecta de golpe | El servidor registra la desconexión, termina esa sesión y sigue atendiendo a los demás |
| El servidor se cae durante la partida | El cliente lo informa y permite `reconectar` sin reiniciar la ventana |
| No hay servidor al iniciar el cliente | Mensaje claro (IP y puerto) y opción de `reconectar` |
| Demasiados clientes simultáneos | `error` `SERVER_BUSY` y cierre de esa conexión |
| Puerto ocupado al iniciar el servidor | Mensaje claro y sugerencia de usar `-Pport` |
| `data/leaderboard.json` dañado | Se respalda y se inicia un marcador vacío |
| Falta una imagen | Se registra el aviso y el mensaje se envía sin imagen; el cliente muestra una tarjeta con el texto |
| UDP: datagrama perdido o servidor apagado | Tiempo límite de 2 s, 3 intentos y mensaje final; la ventana no se congela (hilo aparte) |
| UDP: respuesta demasiado grande | Recompresión de la imagen hasta que quepa en un datagrama |

**Cómo probar el manejo de errores desde el cliente TCP:**

- `more` antes de `start` → `INVALID_STATE`.
- `/hackear` → envía un tipo inexistente → `UNKNOWN_TYPE`.
- `/raw esto no es json` → envía texto sin formato JSON → `BAD_JSON`.
- Después de ver las 4 frases, `more` → `NO_MORE_CLUES`.
- Al terminar la partida, responder `quizas` → `INVALID_FIELD` ("Responde si o no").
- `/debug` muestra en la ventana los JSON enviados y recibidos.

## 11. Decisiones de diseño

- **Un hilo por cliente** (`ExecutorService`, máximo 5 simultáneos y configurable). Cuando un jugador termina, el servidor sigue disponible para el siguiente, y un cliente lento no bloquea a los demás. El estado compartido (marcador) está sincronizado.
- **Temporizador sin hilos extra:** en lugar de un temporizador aparte, el servidor espera el siguiente mensaje solo durante el tiempo restante (`SO_TIMEOUT`). Únicamente el *primer byte* se espera con ese límite (`NetworkUtils.receive(socket, in, waitMs)`), así un vencimiento nunca deja un mensaje leído a medias.
- **El servidor es la autoridad:** valida estados, respuestas, puntos y tiempo. El cliente solo traduce lo que escribe el usuario y muestra lo que recibe; su cuenta regresiva se sincroniza con `remainingMs`.
- **Hilo lector en el cliente:** el servidor también envía avisos por iniciativa propia (bienvenida, fin del tiempo), por eso el cliente lee continuamente en un hilo y actualiza la GUI en el hilo de Swing (`invokeLater`).
- **El servidor no dibuja:** envía la imagen y la frase por separado y el cliente las compone (`CardRenderer`, usando `GridMaker.resize`). Así el servidor funciona en una máquina virtual o en la nube sin entorno gráfico (modo *headless*).
- **Mismo sobre JSON para TCP y UDP** (`Message`), con número de secuencia y `replyTo`. En UDP, `replyTo` permite descartar respuestas tardías de una retransmisión.

## 12. Código base y créditos

- **Interfaz gráfica:** `ClientGui`, `PicturePanel`, `OutputPanel` y `GridMaker` provienen del código base del curso (ASU SER 321, *Assignment 3 Starter*). Se adaptaron al paquete `common.gui`. Cada archivo documenta sus cambios; por ejemplo, `ClientGui` ahora implementa `OutputPanel.EventHandlers`, ya que en el código base hacía un *cast* que fallaba al ejecutar.
- **Utilidades de red:** `NetworkUtils` y `JsonUtils` provienen del archivo anexo *Starter-2-1* (`activity1`, paquete `taskone`). Se corrigió la lectura parcial de TCP y se fijó la codificación UTF-8.
- **Imágenes:** todas las de `img/` son originales, creadas para este proyecto: ambientaciones genéricas que no reproducen personajes, fotogramas ni logotipos de las películas.
- **Frases:** citas breves y conocidas de cada película, en español, usadas con fines educativos en el juego.
- **Librería:** [org.json](https://github.com/stleary/JSON-java) 20250517.
