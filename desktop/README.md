# Buddy Desktop (Linux)

Port de escritorio Linux del proyecto [Buddy Android](../README.md), manteniendo la identidad de Buddy (morado/azul) y reutilizando su enfoque de asistente con chat, voz, visión y acciones controladas por el usuario.

> **Estado:** versión inicial funcional (MVP de escritorio). No es un emulador Android ni una web app: es una aplicación GTK4/libadwaita nativa para Linux.

## Memoria y agentes (fase 2)

- **Sobre ti:** «recuerda que mi madre es Ana», «olvida lo de mi madre».
- **Errores:** si una orden falla, o dices «eso está mal», no la repite igual.
- **Atajos:** una orden que sale bien se aprende; la siguiente vez la hace en menos pasos.
- **Ver o borrar:** `/memoria` y `/memoria borrar` en el chat; `buddy --memory` y `buddy --forget-all` en la terminal.
  Todo se guarda en `~/.local/share/buddy/memory/`. No guarda contraseñas ni números largos.
- **Agentes:** si la orden tiene partes independientes en aplicaciones distintas, pregunta «¿Divido la tarea?». Si dices
  que sí, hasta 4 agentes trabajan a la vez, cada uno en su ventana (mitades o cuadrícula). El ratón es uno solo, así
  que se turnan para actuar y piensan en paralelo. Necesita `zenity`.

## Órdenes: Buddy usa el ratón y el teclado (fase 1)

Escribe `/do abre el editor de texto y escribe hola` en el chat, o desde una terminal:

```bash
cd desktop
sudo apt install python3-gi gir1.2-atspi-2.0 at-spi2-core xdotool x11-utils imagemagick zenity
npm i -g opencode-ai          # el cerebro
./scripts/buddy "abre el editor de texto y escribe hola"
./scripts/buddy -m opencode/big-pickle "…"   # otro modelo (ver: opencode models)
```

- Solo en sesión **X11** (no Wayland todavía). Firefox y Chrome pueden no mostrar sus elementos a la accesibilidad; entonces Buddy usa capturas, y eso pide un modelo que admita imágenes.
- El agente solo tiene las herramientas de Buddy: ni terminal ni archivos.
- Pide permiso (ventana de zenity) antes de pulsar enviar, borrar, comprar, instalar…, de pulsar Intro en chats y de escribir en una terminal. No escribe contraseñas. No cubre todo: un clic sin nombre en una captura no se puede comprobar. No lo dejes solo con cosas delicadas. Se para con Ctrl+C.
- Probado: las herramientas en una pantalla X11 virtual con una app GTK de prueba, y la conexión con OpenCode 1.19. **Sin probar** con un modelo real ni en un escritorio real.

## Qué incluye

- **Ventana de escritorio + modo flotante** (ventana compacta always-on-top best-effort).
- **Chat con proveedores/modelos configurables**:
  - OpenAI-compatible (`/chat/completions`) para OpenAI, OpenRouter, LM Studio, servidores locales, etc.
  - Ollama (`/api/chat`).
- **Voz**:
  - Entrada de voz: grabación real con `arecord`/`pw-record`/`ffmpeg` y transcripción configurable (endpoint OpenAI-compatible o comando local).
  - Respuestas habladas: `spd-say` / `espeak-ng` / comando configurable.
- **Captura de pantalla con autorización del usuario** antes de capturar.
- **VisionEngine independiente** (`buddy_desktop/vision/engine.py`):
  - Orquesta captura/lectura de imagen, interpretación y almacenamiento.
- **VisionClient** (`buddy_desktop/vision/client.py`):
  - Cliente de proveedores visuales compatibles (imagen + prompt).
- **VisionMemory** (`buddy_desktop/vision/memory.py`):
  - Guarda observaciones visuales recientes en disco y las inyecta como contexto.
- **Envío de descripción visual al modelo principal de texto**:
  - La descripción generada por VisionEngine se guarda como contexto pendiente y se envía al modelo de chat en el siguiente turno.
- **Contexto de escritorio por accesibilidad/APIs Linux**:
  - AT-SPI (`gi.repository.Atspi`) para enumerar ventanas/apps.
  - Fallbacks: `wmctrl`, `xprop`, `xdotool`.
- **Acciones de escritorio con confirmación**:
  - Abrir URL (`xdg-open`/`gio open`) con confirmación.
  - Abrir app/comando con confirmación.
  - Ejecutar comando shell (`/run ...`) solo si se habilita explícitamente y con confirmación.
- **Configuración** de proveedor/modelo, voz, visión y acciones.
- **Historial de conversaciones** en SQLite local.

## Estructura

```text
desktop/
  buddy_desktop/
    app.py                    # UI GTK4/libadwaita (ventana, chat, flotante, settings)
    core/
      config.py               # configuración local
      chat.py                 # prompt/contexto + llamada al modelo principal
      history.py              # historial SQLite
    providers/
      base.py
      openai_compat.py        # chat + visión OpenAI-compatible
      ollama.py               # chat + visión Ollama
      registry.py
    voice/
      stt.py                  # grabación real + transcripción configurable
      tts.py                  # TTS real (spd-say/espeak/comando)
    vision/
      engine.py               # VisionEngine
      client.py               # VisionClient
      memory.py               # VisionMemory
    desktop_integration/
      screenshot.py           # captura de pantalla (scrot/grim/gnome-screenshot/etc.)
      accessibility.py        # AT-SPI / wmctrl / xprop
      actions.py              # abrir URL/app/comando con confirmación desde UI
  scripts/
    build-deb.sh
    build-appimage.sh
  packaging/
    buddy-desktop.desktop
```

## Reutilización desde Android

Se reutilizó la **arquitectura y conceptos** del proyecto original (asistente Buddy, enfoque de herramientas/confirmación, voz, visión, prompts/contexto, configuración por proveedor). Los componentes dependientes de Android se adaptaron:

| Android original | Port Linux |
|---|---|
| MediaProjection / captura Android | `scrot` / `grim` / `gnome-screenshot` / `spectacle` / ImageMagick (`screenshot.py`) |
| AccessibilityService | AT-SPI2 (`gi.repository.Atspi`) + `wmctrl`/`xprop`/`xdotool` (`accessibility.py`) |
| Servicios/permisos Android | procesos locales Linux + confirmación en UI |
| Almacenamiento Android | XDG config/data/cache (`~/.config/buddy-desktop`, `~/.local/share/buddy-desktop`) |

El proyecto Android original no se modifica/break por esta adición: el port vive en `desktop/`.

## Requisitos

### Runtime (recomendado)
- Linux x86_64
- Python 3.10+
- GTK4 + libadwaita + PyGObject
- `python3-requests`

En Debian/Ubuntu:
```bash
sudo apt install python3 python3-gi gir1.2-gtk-4.0 gir1.2-adw-1 python3-requests \
  alsa-utils speech-dispatcher scrot wmctrl xdotool
```

Para Wayland también puede usar `grim` / portal según el entorno.

## Ejecutar desde código

```bash
cd desktop
python3 -m buddy_desktop
# o
./scripts/buddy-desktop
```

## Configuración

La configuración se guarda en:
- `~/.config/buddy-desktop/config.json`
- Historial: `~/.local/share/buddy-desktop/history.db`
- Memoria visual: `~/.local/share/buddy-desktop/vision/memory.json`

### Proveedor de chat (ejemplos)

**Ollama local**
- Type: `ollama`
- Base URL: `http://127.0.0.1:11434`
- Model: `llama3.2` (o el que tengas)

**OpenAI-compatible**
- Type: `openai_compatible`
- Base URL: `https://api.openai.com/v1` (o LM Studio/OpenRouter/etc.)
- API key: tu clave (si aplica)
- Model: `gpt-4o-mini` / el modelo compatible

### Voz (STT)

La app graba audio real con comando configurable (por defecto `arecord`). Para transcribir:
- modo `openai_compatible`: configura endpoint/model/key STT (Whisper compatible), o
- modo `command`: configura `stt_transcribe_command` con `{input}` que imprima texto a stdout.

Ejemplo de transcripción local (si tienes whisper.cpp instalado):
```bash
whisper-cli -m /ruta/model.bin -f {input} -nt
```

### TTS

Por defecto usa:
```bash
spd-say -- {text}
```
Puedes cambiarlo en Settings (por ejemplo `espeak-ng {text}`).

## Acciones de escritorio

- `Open URL` / `Open app`: pide confirmación antes de ejecutar.
- En chat: `/open https://...` o `/open firefox`.
- `/run <comando>`: requiere habilitar "Allow /run shell commands" y confirmar.

## Empaquetado

### DEB
```bash
cd desktop
./scripts/build-deb.sh
# salida: desktop/build/deb/buddy-desktop_<version>_amd64.deb
```

### AppImage
```bash
cd desktop
./scripts/build-appimage.sh
# salida: desktop/build/appimage/Buddy-Desktop-<version>-x86_64.AppImage
```

> Nota AppImage: esta AppImage empaqueta la app Python y usa el runtime del sistema (`python3` + PyGObject/GTK4). Es la opción más robusta para GTK/PyGObject sin bundlear todo el stack gráfico.

## Qué se probó realmente

Pruebas ejecutadas en este entorno Linux (x86_64):

- ✅ `python3 -m py_compile` sobre todos los módulos del paquete (`desktop/buddy_desktop`).
- ✅ Smoke test de imports GTK4/libadwaita (`gi.repository.Gtk/Adw`) y carga de módulos `BuddyApp/BuddyWindow`.
- ✅ Smoke test funcional de lógica no-GUI:
  - Config cargada y proveedores activos.
  - Historial SQLite (crear conversación, guardar/leer mensajes).
  - VisionMemory (guardar/leer observación visual).
  - Factory de proveedores.
- ✅ **Accesibilidad de escritorio real (AT-SPI)**: `windows_as_dicts()` detectó una ventana real (`Lite Terminal`, toolkit GTK, role frame) y `desktop_context_summary()` devolvió contexto.
- ✅ **Captura de pantalla real**: `capture_screen()` capturó pantalla con `scrot` en X11 (`DISPLAY=:0.0`) y generó PNG real en caché (`~223 KB`).
- ✅ **TTS real**: `spd-say --wait "Buddy test"` devolvió código de salida 0.
- ✅ **Construcción de paquetes**: generación de `.deb` y `.AppImage` con los scripts incluidos.

No probado en esta ejecución automatizada:
- ❌ Respuesta real de modelo (no hay API key/servidor de modelo configurado en el entorno para una llamada end-to-end).
- ❌ Flujo GUI interactivo completo con clicks manuales (se validó import/arranque de módulos y backend GTK).
- ❌ Transcripción STT end-to-end con proveedor externo (requiere endpoint/key o comando de transcripción instalado).

## Seguridad

- La captura de pantalla pide autorización en la UI.
- Las acciones de escritorio piden confirmación (por defecto).
- `/run` está deshabilitado por defecto.
- Las claves/configuración se guardan localmente en el perfil del usuario.

## Licencia

Apache-2.0 (igual que el proyecto principal). Ver [LICENSE](../LICENSE).
