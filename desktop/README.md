# Vexa para Linux

Le pides algo, hablando o escribiendo, y lo hace con el ratón y el teclado, como la [Vexa del móvil](../README.md).

## Instalar

En Ubuntu 24.04 a 26.04, Debian 13 o parecidos, con el `.deb` de la última ejecución buena de
[Build Vexa Desktop (Linux)](../../../actions/workflows/build-desktop.yml) (artefacto `Vexa-Linux-deb`):

```bash
sudo apt install ./vexa_*_all.deb
vexa
```

O desde el código, con las dependencias de [`scripts/build-deb.sh`](scripts/build-deb.sh): `./scripts/vexa`.

Funciona en **X11** y en **GNOME con Wayland** (lo normal en Ubuntu). En Wayland hay que darle permiso una vez: activa
«Usar la pantalla» al abrirla, cierra la sesión y vuelve a entrar. Eso enciende un complemento de GNOME
([`packaging/gnome-shell`](packaging/gnome-shell)) que ve las ventanas y mueve el ratón y el teclado solo mientras Vexa está
abierta; en ese rato, otro programa tuyo también podría usarlo. En otros escritorios con Wayland (KDE…) entra en una sesión X11.

Si OpenCode no se descarga, `vexa-cli instalar` dice por qué.

## Qué hace

- **Burbuja animada**: respira en reposo y se duerme si no la usas; gira al trabajar, dibuja tu voz al escucharte, hace ondas al
  hablar o pulsar, se pone ámbar si te pregunta, verde al acabar y roja si falla. Sin animaciones si las tienes quitadas en el sistema.
- **Cristal**: las ventanas siguen el diseño de [GlassKit](https://github.com/JUNGHERZ/GlassKit) (MIT), llevado a GTK con el cian de Vexa.
- **Atajo**: Ctrl + Alt + V la llama desde cualquier sitio, también si estaba cerrada (en GNOME). Se cambia en Ajustes, donde
  también puedes hacer que escuche al pulsarlo. En otros escritorios, pon un atajo que ejecute `vexa --call`.
- **Pasos**: encima de cada respuesta queda lo que hizo, paso a paso, y dónde falló.
- **Voz propia**: lee las respuestas sin internet con [Supertonic 3](https://huggingface.co/Supertone/supertonic-3) (MIT), de mujer o
  de hombre. La primera vez descarga unos 130 MB. Actívalo en Ajustes.
- **Se actualiza sola**: avisa de una versión nueva y la instala con un botón; el sistema te pide la contraseña.
- **Rápida**: OpenCode se queda encendido mientras la usas (unos 500 MB de memoria) y se apaga a los 10 minutos. Con menos de
  1,5 GB libres arranca en cada orden, unos 3 segundos más.
- **Burbuja**: siempre a la vista. Dice qué está haciendo y tiene un botón para pararla. Al pulsarla se abre el chat.
- **Quién hace las órdenes**: la primera vez eliges OpenCode (gratis y sin cuenta) o Claude Code (con tu cuenta) y el modelo, y
  Vexa lo descarga. Se cambia en Ajustes. También vale tu propia API o un Ollama de tu ordenador: se elige debajo del chat.
- **Planes cortos**: manda varios pasos de una vez y recibe la pantalla al acabar, así tarda y gasta menos.
- **Sin IA**: subir el volumen, abrir una aplicación, pausar la música, ver el escritorio o hacer una captura, al momento.
- **Permisos**: pregunta antes de enviar, publicar, comprar, borrar o instalar, y antes de escribir en una terminal. No escribe
  contraseñas. Una orden puede tener un clic que Vexa no sepa reconocer: no la dejes sola con cosas delicadas.
- **Corregir**: escribe mientras trabaja y te hace caso en el siguiente paso.
- **Insistir**: sigue hasta terminar, aunque el agente se canse o falle.
- **Voz**: el micrófono entiende español (o inglés, francés y alemán) sin internet. En Ajustes, «Di «Vexa» para llamarla» la deja
  escuchando: «Vexa, abre la calculadora». La primera vez descarga unos 130 MB.
- **Tareas programadas**: «cada día a las 8 abre el correo». Vexa tiene que estar abierta; en Ajustes puede abrirse al encender.
- **Memoria**: «recuerda que mi madre es Ana», «olvida lo de mi madre», `/memoria`, `/memoria borrar`. Aprende las órdenes que salen
  bien y los errores.
- **Varios agentes**: si la orden tiene partes en aplicaciones distintas, pregunta si las reparte. Hasta cuatro, cada uno en su ventana.

Desde la terminal: `vexa "abre la calculadora"` se lo pide a la ventana, y `vexa-cli "…"` lo hace sin ella.

## Lo que aún no es igual que en el móvil

- Wayland fuera de GNOME (KDE y otros): no puede usar el ordenador.
- No está Codex ni las automatizaciones que no son por hora (al enchufar, al llegar un aviso…).
- La palabra para llamarla es siempre «Vexa».
- Chrome, Edge, Brave y las aplicaciones hechas con Electron solo cuentan lo que muestran si los abre Vexa. Si ya estaban
  abiertos, pregunta si los cierra y los abre otra vez con tus pestañas; si no, lee la imagen, que es más lento y falla más.

## Dónde guarda las cosas

`~/.config/buddy-desktop` (ajustes, también las claves que pongas), `~/.local/share/buddy-desktop` (chats, tareas, voz, OpenCode) y
`~/.local/share/buddy/memory` (memoria). Es el nombre antiguo de Vexa.

## Para desarrollar

Para publicar una versión: cámbiala en `pyproject.toml` y `buddy_desktop/__init__.py`, y sube la etiqueta `linux-v<versión>`.

| Prueba | Qué comprueba |
|---|---|
| `PYTHONPATH=. python3 -m unittest discover -s tests` | Planes, órdenes sin IA, tareas, permisos, memoria |
| `tests/desktop.sh` | La ventana de verdad en un escritorio virtual, con un modelo de mentira (`ENGINE=api` o `claude`) |
| `python3 tests/voice.py` | La voz sin internet, con grabaciones en vez de micrófono |
| `tests/film.sh "orden" carpeta` | Graba una orden real con el modelo gratis de OpenCode |

[Probar Vexa en un Linux de GitHub](../../../actions/workflows/demo-linux.yml) hace lo último en una máquina de GitHub.

`scripts/build-deb.sh` y `scripts/build-appimage.sh` hacen los paquetes. La AppImage usa el Python y el GTK 4 del sistema.

## Licencia

Apache-2.0, como el resto del proyecto. Ver [LICENSE](../LICENSE).
