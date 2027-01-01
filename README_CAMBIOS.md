# Vexa: la IA escribe menos, 2.13.20 (01-01-2027)

- **Planes cortos.** Cada paso es una línea (`tap Alarma`) en vez de un bloque de datos. En cuatro planes de ejemplo, un 47 % menos de texto que escribir. Las aprobaciones son las mismas: Vexa convierte cada línea en el paso de siempre.
- Las órdenes que ya salieron bien se le recuerdan a la IA también en esa forma corta.
- **Respuestas más cortas:** una frase al terminar, sin repetir los pasos. Hasta tres si le pides información.
- Se le pide que piense menos en los pasos sencillos. Cuánto caso hace depende del modelo.

# Vexa: más rápida, 2.13.19 (01-01-2027)

- **La IA recibe la pantalla más corta.** Cada botón va en una sola línea con sus textos y ya no se envían la barra de estado ni la de navegación. En un Android simulado, un 39 % menos de texto en Ajustes y un 27 % menos en el Reloj; en Contactos, Chrome y Calendario casi no cambia.
- **Hace más de una vez:** planea varios pasos juntos, no mira la pantalla antes de abrir una app y no comenta cada paso. Sigue avisando antes de pedirte permiso y cuando necesita algo de ti.
- Los botones delicados (enviar, pagar, borrar…) y los de tu lista de «preguntar siempre» van siempre aparte, para que la aprobación vea justo lo que se toca.

# Vexa: su propio identificador, 2.13.18 (31-12-2026)

- **Vexa y Buddy pueden estar en el mismo móvil.** Vexa tiene ya su identificador (`app.vexa.assistant`), sus conexiones internas (8865 en vez de 8765, y las demás) y su ayudante en segundo plano, así que ninguna estorba a la otra. Activa la accesibilidad solo en una.
- **Las actualizaciones son las de Vexa:** antes miraba las de Buddy y podía ofrecer Buddy 3.1.1.
- **Desde la 2.13.17 o anterior hay que mudarse una vez:** la nueva se instala al lado. Copia en la vieja, recuperar en la nueva ([pasos](docs/GUIDE.md#updating)).
- La IA sigue sin poder tocar por órdenes del móvil ni a Vexa ni a Buddy.
- Desde Termux ahora es `ssh vexa`.
- **Recuperar una copia** abre ya la carpeta Descargas/Buddy. Antes salía «Recientes», donde la copia podía no aparecer.
- **Las órdenes sin IA entienden mejor:** se saltan las palabras que sobran («Vexa, a ver, quiero que me abras esta aplicación, YouTube, por favor»), el nombre mal oído («Becsa», «Texas»…) y los nombres de apps como se dicen («you tube», «guasap», «Chrome»). «No abras YouTube» sigue sin abrir nada, y si el nombre puede ser de dos apps, decide la IA.

# Vexa: el límite gratis de OpenCode, 2.13.17 (31-12-2026)

- **Arreglado:** las órdenes como «abre el Reloj y pon una alarma» fallaban con «Free usage limit reached» aunque quedara cupo. Iban en el modo ligero, que los modelos gratis de OpenCode rechazan. Ahora solo se usa con tus propios servicios y con modelos en el móvil.
- Cuando OpenCode llega a su límite gratis, el chat explica de quién es el límite y cómo seguir con otro agente gratuito (modo Auto).
- **Antigravity se instala otra vez:** el instalador de Google ya no admite el Linux de Vexa (Alpine). Ahora lo instala y actualiza Vexa (`linux/buddy-agy`), en móvil y en BlissOS, y usa su nuevo inicio de sesión.
- Si Google pide verificar la cuenta al entrar en Antigravity, Vexa lo explica y abre la página, en vez de mostrar un enlace cortado.
- **Modo insistente sin tope:** sigue hasta terminar la tarea. Antes paraba a los 40 pasos o a los 5 intentos. Si falla la conexión o no avanza, espera y vuelve (hasta 30 minutos entre intentos). Para cuando termina, cuando necesita algo tuyo, si rechazas una tarjeta, con Detener o al apagarlo.
- **Vídeo:** [Vexa pone una alarma](docs/video/vexa-alarm.mp4) con el modelo gratis de OpenCode, en un Android 13 simulado.
- Vexa no puede ampliar ese límite: lo pone OpenCode y no dice cuánto da.
- Sin probar en un C33.

# Vexa: el nombre nuevo, 2.13.15 (31-12-2026)

- Buddy se llama ahora **Vexa** en la app, los idiomas, los agentes, la web y la documentación.
- Se activa diciendo «Vexa», también con pronunciación española («Bexa», «Vixa»). Puedes elegir otra palabra en Ajustes → Voz. Las órdenes que empiezan por «Buddy» se siguen entendiendo.
- La carpeta `Downloads/Buddy` y los nombres internos no cambian, para no perder tus datos.
- Los APK se firman siempre con la misma clave (secreto `BUDDY_KEYSTORE`), así que cada uno se instala encima del anterior.
- Documentación, capturas e icono con el diseño nuevo.
- Sin probar en un C33.

# Vexa: motor directo, sin Linux (30-12-2026)

- Un chat que usa un servicio con tu clave (Ajustes → Agentes y modelos: Google AI Studio, OpenRouter, Groq…) ya no arranca Linux ni ningún agente: Vexa habla con el servicio y maneja el móvil él mismo.
- **Más rápido:** hace cada acción en cuanto el modelo termina de escribirla, abre la conexión mientras hablas y, si pides algo de la pantalla, la manda ya con el mensaje.
- **Mismos permisos:** aprobaciones, permisos por app, herramientas apagadas, pausa y Detener funcionan igual. Si un paso cambia la pantalla, no toca con números de la pantalla anterior.
- **Elegirlo:** Ajustes → Agentes y modelos → Sin Linux → Usarlo en los chats nuevos. Al empezar de cero, elige "Sin Linux" y no se descarga nada.
- **Sigue usando Linux:** programar, los equipos, y Claude Code, Codex y los demás agentes con suscripción. La clave del servicio va aparte de esas suscripciones.
- **Menos espera por movimiento** (con cualquier agente): la burbuja y el panel solo se apartan si estorban al dedo, y Vexa espera menos a que la pantalla se quede quieta.
- **Dónde se va el tiempo:** al acabar una tarea, el motor directo escribe en el chat cuánto tardó el modelo y cuánto el móvil.
- Probado con un servicio simulado; sin probar en un C33 ni medir con un modelo real.

# Vexa: órdenes sencillas al momento, sin IA (30-12-2026)

- Volumen, música, linterna, temporizador, inicio, atrás, recientes, notificaciones, captura de pantalla y "abre X" los hace Vexa por sí mismo: no arranca ningún agente y no gasta plan.
- Solo si la frase entera es esa orden; "sube el volumen y manda un mensaje" va al agente. No escribe, envía, compra ni borra nada.
- El agente se entera de lo hecho con tu siguiente mensaje. No se usa con el móvil bloqueado, en segundo plano, en equipos ni en voz en vivo.
- Interruptor: Ajustes → Voz → Órdenes sencillas sin la IA. Sin probar en un C33.

# Vexa: actúa mientras hablas (30-12-2026)

- **Abre la app antes de que acabes la frase:** con "abre YouTube y busca…", YouTube se abre en cuanto se reconoce el nombre. Si otra app empieza igual ("YouTube Music"), espera a la frase completa.
- **Órdenes cortas sin espera larga:** "sube el volumen" se envía a los 0,8 s de estar completa, si la pausa está en Auto.
- **Dónde:** al hablarle a la burbuja y en voz en vivo por teléfono. No en el micrófono del cuadro de texto (ahí envías tú) ni con Parakeet (no muestra palabras mientras hablas).
- **Permisos:** solo se adelanta abrir la app. Enviar, comprar y borrar siguen pidiendo permiso.
- **Interruptor:** Ajustes → Voz → Actuar mientras hablo (activado por defecto).
- Lógica probada en `tests/run.sh`. Sin probar en un C33 y sin medir el tiempo ganado.

# Vexa pregunta antes de repartir una tarea, 2.13.14 (29-12-2026)

- Sin configurar ningún equipo, pides una tarea; si tiene partes que pueden hacerse a la vez, Vexa puede proponer repartirla entre agentes. Sale una tarjeta con el plan y solo se reparte si dices que sí; si no, la hace un solo agente.
- Que lo proponga depende del modelo; puedes pedírselo: «repártelo entre agentes». Los modelos pequeños del teléfono no reparten sin equipo.
- Sin probar en el teléfono.

# Ratón en cada miniatura del equipo, 2.13.13 (28-12-2026)

- En la pestaña **Pantallas** del equipo, cada miniatura muestra el ratón donde su agente tocó por última vez.
- Los toques de agentes en segundo plano ya no sacan el ratón en tu pantalla.
- Sin probar en el teléfono.

# Memoria: datos sobre ti y atajos, 2.13.12 (28-12-2026)

- **Datos sobre ti:** «recuerda que…» (o «apunta que…») lo guarda la app, y «olvida lo de…» lo borra. Vexa los tiene en cuenta en cada chat. No guarda contraseñas ni números largos. Solo cuenta tu mensaje: una web o pantalla no puede añadir datos.
- **Atajos aprendidos:** si una tarea de 2 a 12 pasos sale bien y vuelves a pedir exactamente lo mismo, el agente recibe los pasos para hacerlos de una vez. Se borran si dices que estuvo mal o la app se actualiza.
- Se ven y borran en Ajustes → Memoria; van en la copia de seguridad. No en incógnito.
- Probado en el ordenador; sin probar en el teléfono. Cuánto acelera, sin medir.

# Cuenta propia de Vexa, 2.13.10 (27-12-2026)

- **Ajustes → Cuenta de Vexa:** un correo creado solo para Vexa y la lista de webs que permites.
- En esas webs, el navegador de Vexa puede registrarse o entrar solo (`browser_account_fill`). La app escribe la contraseña, distinta en cada web, cifrada en el teléfono; la IA no la recibe (se oculta en el texto de las páginas y no hay captura si está a la vista).
- **En cualquier app:** `account_fill` rellena en las apps que marques y, en Chrome, Brave o Edge, en tus webs permitidas (mira la barra de direcciones).
- Solo con https; nunca en bancos, pagos o apuestas (lista por nombres, no exhaustiva) ni en ayudantes o reglas de notificaciones. Con captcha, teléfono o DNI, se para y te avisa.
- Las contraseñas no van en la copia de seguridad: si desinstalas Vexa se pierden (usa «he olvidado la contraseña»).
- Probadas las reglas en el ordenador; sin probar en el teléfono ni en webs reales.

# Vexa para realme C33: ratón, apertura de apps y accesibilidad (24-12-2026)

- **Ratón:** la misma imagen (mismos bytes), ahora en su proporción original (64×67), con un borde oscuro suave para verse sobre fondos claros. Se compone una vez; quieto no consume CPU. El vértice marca el punto exacto, también en los bordes.
- **Abrir apps:** los mensajes que no piden abrir nada ya no consultan la lista de apps; los nombres se leen una vez en segundo plano; la espera mínima tras abrir baja de 0,85 s a 0,65 s.
- **Accesibilidad:** botones del panel de 48 dp, nombres para TalkBack en minimizar/cerrar, y el panel táctil permite mover el puntero desde el menú de acciones.
- **Órdenes cortas** ("sube el volumen", "activa el wifi", "abre X"): se pide esfuerzo bajo al modelo, si lo admite y no has elegido otro. No se aplica si hay que escribir, enviar, llamar, comprar o borrar. Velocidad ganada sin medir.
- **Menos vueltas al modelo:** las instrucciones ya no le piden releer la pantalla después de cada acción (las acciones ya la devuelven) y le piden agrupar pasos con `do_steps`. Ahorro sin medir.
- **Juegos con Godot:** instrucciones para que escriba el proyecto, lo guarde en Descargas y lo importe en Godot, en vez de negarse. Sin probar con Godot.
- **`save_project`:** herramienta nueva que crea un juego o proyecto como .zip en Descargas sin Linux.
- **Editor visual de Godot:** ya no se dice "no ha cambiado nada" tras cada toque en apps que dibujan su pantalla; se puede escribir en sus cuadros de texto (Android 13); las instrucciones ya no le desvían del editor. Sin probar con Godot.
- **Memoria de fallos:** herramienta `lessons` (sin Linux), hasta 30 notas cortas que cada chat recibe; incluida en la copia de seguridad. Para verlas o borrarlas, pídeselo a Vexa.
- **Aspecto Cristal:** toda la app, el panel, el muñeco y el icono con el estilo del ratón (hielo, brillo cian, borde azul oscuro). Es el aspecto por defecto; los colores anteriores siguen en Ajustes → apariencia.
- **Ver mejor la pantalla:** las capturas llevan números (`tap mark`), admiten zoom por zonas y, en apps que dibujan su pantalla, los textos e iconos se detectan solos. Sin probar en Godot.
- **Modelos de solo texto:** donde no hay texto legible (Godot, juegos), `read_screen` entrega textos e iconos numerados, ordenados por zonas y filas, con zoom por zonas y aviso de lo que aparece o desaparece tras tocar. Si hay un proveedor de visión o el modelo descargado, añade una descripción. Sin probar en Godot.
- **«Vexa»:** interruptor en los ajustes de voz (apagado por defecto). Con la pantalla encendida y desbloqueada, escucha la frase con un detector local (sherpa-onnx, modelo en inglés) y empieza a escuchar la orden. En pruebas de ordenador con voces sintéticas: 80/80 en inglés, 6/18 en voces españolas, 0 activaciones falsas en 192 frases. Sin probar en un teléfono; batería sin medir. Solo en el APK de `build.sh` (no en Gradle).
- **NVIDIA:** servicio ya preparado en «Añadir conexión»; sin un modelo elegido usa uno de las familias que admiten herramientas. Sin probar contra NVIDIA.
- **Firma fija:** con el secreto `BUDDY_KEYSTORE` del repositorio, cada APK se firma con la misma clave y actualiza al anterior.
- **Medidas:** `tests/device.sh` registra tiempos (`BuddyPerf`). Son de emulador, no de un C33. No se ha probado en el teléfono.

# Vexa: optimización de velocidad (22-12-2026)

Misma aplicación, misma interfaz, mismas funciones y mismo cerebro de IA. Solo cambia cómo se ejecutan y esperan las acciones.

## Estado de la comprobación (léelo primero)

| Comprobación | Estado |
|---|---|
| Lógica nueva (esperas, cola, detección de cambios, trayectoria del dedo): `tests/run.sh` | **21 de 21 pruebas pasan** |
| Recursos (`aapt2 compile`) | Correcto |
| Java con el `android.jar` API 23 de Ubuntu | Mismo número de errores antes y después (319, por APIs más nuevas y ML Kit que ese jar no tiene). En líneas cambiadas solo quedan 2: `isShowingHintText()` (API 26), que el código original ya usaba |
| **Compilación completa del APK** | **NO realizada.** El entorno bloquea los servidores de Google |
| **Prueba en un Realme C33** | **NO realizada** |
| Medición de velocidad real | **No hay.** Las cifras de abajo son esperas del código, no tiempos medidos |

Por tanto, considera los cambios **implementados pero sin validar en el teléfono**. No se incluye APK.

## Cambios

| Acción | Antes (espera fija en el código) | Ahora |
|---|---|---|
| Tras cada gesto | 250 ms | Sin pausa fija: se espera a los eventos de accesibilidad |
| Antes de cada gesto | 120 ms siempre | Solo si la burbuja de Vexa está en el camino del dedo |
| Pulsación | 60 ms de contacto | 40 ms |
| Pulsación larga | 700 ms | Umbral del teléfono + 150 ms |
| Scroll | 400 ms + comprobación | Termina cuando la lista deja de moverse |
| Atrás / Inicio / Recientes | 500 ms | Cambio de pantalla + 200 ms de calma |
| Abrir app | 1500 ms | De 0,9 s (ya abierta) hasta unos 5 s (arranque lento) |
| Abrir enlace | 1500 ms | De 1 a 3,5 s según responda la pantalla |
| Escribir | 150 o 300 ms | En cuanto el campo muestra el texto (mínimo 60 ms; 150 ms en web) |
| `wait_for` y rutinas | Sondeo cada 250-300 ms | Despierta con el evento |

Además:

- **Eventos bajo demanda:** los eventos de contenido se activan solo mientras un agente actúa y se apagan tras 30 s sin actividad, para no gastar batería.
- **Cola de acciones:** una acción cada vez por pantalla, por orden de llegada. Antes dos llamadas paralelas podían cancelar un gesto. Si aparece una tarjeta de aprobación o pulsas Stop, las que esperan salen de la cola.
- **`do_steps`:** espera hasta 1,5 s a que aparezca el texto del paso siguiente y a que un campo tenga el foco.
- **Hilo principal:** la respuesta de los gestos llega por un hilo propio; LiveVision consulta la accesibilidad fuera de su bloqueo.
- **LiveVision:** compara píxeles antes de crear la imagen y el JPEG; no captura con la pantalla apagada. La cadencia del modelo de visión no cambia.
- **Búsquedas:** el campo con foco se busca antes de recorrer los árboles, y solo cuando hace falta; los nombres de apps se guardan en memoria.

- **Cursor:** se desliza hasta cada punto (150 ms, sin retrasar el toque) y sigue los deslizamientos y el scroll. No aparece en la pantalla oculta del modo en segundo plano.

Archivos nuevos: `UiSignal.java`, `ActionQueue.java`, `FrameDiff.java`, `StrokeHit.java`, `tests/`.
Modificados: `Tools.java`, `BuddyService.java`, `LiveVision.java`, `ScreenCapture.java`, `Bubble.java`, `CursorOverlay.java`, `.github/workflows/build.yml` (añade las pruebas).

## Automatizaciones
Ajustes → Automatizaciones. Disparadores: hora y días, cargador, nivel de batería, auriculares (cable o Bluetooth), Wi‑Fi
y abrir una app. Acciones: avisar, abrir una app, poner música o pedírselo a Vexa (máximo 10 veces al día cada una, con 10 minutos entre
ellas). Solo se vigila lo que usan las automatizaciones activadas, y los agentes no pueden tocar esa pantalla. Al restaurar
una copia llegan apagadas. Con el teléfono bloqueado, «abrir una app» deja un aviso para tocar.

También se crean hablando («cuando conecte los auriculares pon esta canción en Spotify»): Vexa enseña una tarjeta y solo
la guarda si la aceptas.

## Modo insistente
Interruptor en las opciones de cada chat (apagado por defecto). El modelo recibe la orden de probar al menos cinco maneras;
si aun así responde que no puede, Vexa lo manda a intentarlo otra vez, hasta 5 veces y 40 pasos por tarea. No insiste si
denegaste o no contestaste una tarjeta, si pulsaste Detener, ni en reglas de notificaciones o equipos. Sin probar en el
teléfono ni con un modelo real.

## Aviso al terminar
Si el chat no está delante al acabar un trabajo, sale una notificación con sonido (canal «Tareas terminadas»). Antes solo
salía con el teléfono bloqueado, en tareas largas o programadas, y sin sonido. Si la voz del teléfono no funciona, lo dice.
Sin probar en BlissOS.

## Cada orden se hace según la dices
`LiveOrder.java` (qué orden está ya completa) + `VoiceControl.java`: al hablarle a la burbuja, Vexa sigue escuchando y hace
cada cosa en cuanto la siguiente empieza o hay 0,35 s de pausa: abrir, entrar o pulsar algo por su nombre, escribir (0,9 s de
pausa), bajar, subir, atrás, inicio, volumen. Sin modelo, pero por las mismas herramientas, permisos y aprobaciones. Lo que no
es una de esas órdenes, o no está en la pantalla, va al modelo. Acaba con "ya está", un toque o 8 s callado. Ajustes → Voz.

Entre orden y orden no se relee la pantalla: la siguiente espera solo a que se vaya la ventana de la anterior (0,7 s como mucho)
y a que esté quieta (`Tools.quick/ready`). Bajar y subir usa la orden propia de la lista si la tiene, y si no el dedo. Y tras una
acción del modelo, un aviso claro de Android (otra ventana, la lista se movió, cambió un texto) vale sin releerlo todo.

## La respuesta se prepara mientras hablas
`Ahead.java` + `Direct.prepare`: en cada pausa de 0,35 s el modelo recibe lo dicho hasta ahí (4 intentos como mucho). Su
respuesta queda retenida: nada se enseña ni se hace hasta que el mensaje se envía y dice lo mismo; si no, se tira. La
pantalla no se manda. Solo con el motor directo. El chat dice cuánto tardó desde la última palabra. Ajustes → Voz lo apaga.

## Pensar el siguiente movimiento

Ajustes → Agentes y modelos → Sin Linux → "Pensar el siguiente movimiento". **Apagado** hasta que se active.

- Mientras el móvil hace un movimiento, el modelo ya piensa el siguiente (`DirectCore.Guess`). Si llega la pantalla antes que la
  respuesta, sale también la petición normal y vale la primera de las dos que pueda actuar.
- Se adelanta con todo: tocar, escribir, interruptores, enviar, comprar, borrar. Lo único que se mira es que lo que nombra esté
  en la pantalla real, una sola vez (`DirectCore.fits`). Las aprobaciones de Vexa siguen preguntando igual.
- **Riesgo**, escrito también debajo del interruptor: actúa sin que el modelo haya visto la pantalla, así que puede pulsar lo que
  no era, apagar algo ya encendido o enviar, comprar o borrar por error. Con las aprobaciones quitadas nada lo frena.
- No se rinde aunque falle. Solo para si el servicio dice que está al límite (el tiempo que pida) o si no admite esas preguntas.
- Gasta hasta el doble de peticiones. Al acabar, el chat dice cuántas veces pensó por delante y cuántas acertó.
- Solo en el motor directo. Las reglas de notificaciones no lo usan.

## Corrector de lo dictado
`Spelling.java` corrige lo que dictas en español e inglés, en el móvil y sin modelo: tildes, mayúsculas, signos y nombres
como WhatsApp. No quita palabras y deja lo dudoso. Pausa → Deshacer recupera lo que se oyó. Ajustes → Voz lo apaga.
Pruebas: `tests/SpellingTests.java`. Sin probar en el teléfono.

## Memoria
Por cada mensaje respondido guarda la petición, los pasos que funcionaron, los que fallaron, la respuesta, las apps usadas
con su versión y si dijiste que estaba mal (500 como mucho; no guarda lo tecleado ni números largos, ni chats de incógnito).
Ante una tarea parecida se la enseña al modelo: los fallos valen 30 días y dejan de valer si la app se actualiza; las
entradas de más de 180 días se borran. La búsqueda entiende plurales y acentos. Ajustes → Memoria permite ver y borrar
entrada por entrada, o borrarlo todo. Sin probar en el teléfono.

## Puntero y onda de voz

- El puntero es una flecha negra normal con borde blanco (`CursorOverlay.java`); la punta es el punto exacto que se toca.
- La onda al hablar (`VoiceWaves.java`) es una huella de voz de un solo color: lo que oye el micrófono entra por el centro y
  se aleja hacia los lados. En silencio es una línea de puntos.

## Dos manos a la vez

- Herramienta `hands`: agrandar, encoger y girar con dos dedos, mover la página con dos dedos, y trazos (uno o dos, curvos) para
  dibujar o mantener un sitio mientras se toca otro. Cuentas en `TwoHands.java`; los dos dedos van en un solo gesto.
- La segunda mano es un puntero blanco que solo sale mientras trabajan las dos.
- Por voz, sin modelo: "agranda", "aleja", "gira a la izquierda", "gira 30 grados", con "un poco" o "mucho". Se hace en el centro
  de la pantalla, o donde esté el puntero si se acaba de mover con el panel.
- Pasa por las mismas comprobaciones que un toque. No funciona en la pantalla oculta del modo en segundo plano.

## Visión: lo que dices se busca también en la imagen

- **Por el nombre, aunque la app no lo diga** (`Sight.java`, `Tools.tapHeard`): si Android no da el nombre, Vexa lee la
  pantalla y toca ahí. Aguanta los fallos de lectura ("Tra bajo", "Iuego").
- **Por el sitio o el color**: "el segundo", "el último chat", "arriba a la derecha", "el botón rojo", "el segundo comprar".
  "Aquí" es donde acabas de poner el puntero. Si hay más de uno que encaja, no toca ninguno y le pregunta al modelo.
- **Comprar, enviar, borrar…** en un botón que solo está dibujado pide permiso igual que los demás.
- **Más rápido** (`native/vision/vision.cpp`): las filas con icono y dos textos ya no se leen una a una otra vez. Una pantalla de
  ajustes de 720×1600 pasó de 8,4 s a 0,4 s en el ordenador de pruebas.

## Interfaz de cristal líquido

Toda la interfaz (inicio, chat, ajustes, hojas, burbuja, menú circular) usa `Glass.java`: paneles transparentes con luz
en el borde, un fondo de luz a través del agua y una gota que se desliza hasta lo elegido en la barra, los selectores y
los interruptores. Sustituye al aspecto anterior de circuitos (`Hud.java`) y funciona con todos los colores, superficies y
los modos claro y oscuro. No hay desenfoque en vivo: el fondo se pinta una vez y se reutiliza, para no gastar
velocidad en el C33. Al arrastrar la burbuja hacia la ✕, las dos se unen como dos gotas en vez de soltar rayos.

Vexa ya no tiene cara: es un núcleo de luz con anillos (`Core.java`), en el color elegido. Los anillos giran mientras
trabaja, se abren al arrastrarlo, se cierran en rojo sobre la ✕ y en pausa se ve ámbar con dos barras. El icono de la app y
el de las notificaciones son el mismo dibujo.

Las proporciones del borde y el movimiento de la gota siguen GlassKit (MIT, © 2026 Jungherz GmbH). Visto en capturas
hechas en el ordenador; sin probar en el teléfono.

## Compilar el APK con GitHub Actions

1. Los cambios están en la rama `main`.
2. En la pestaña **Actions**, abre *Build Vexa APK* y espera a que termine (o usa *Run workflow*).
3. Descarga el artefacto `Vexa-RealmeC33-Android13-arm64-APK`.

Si falla, copia el error del registro.

**Antes de instalar:** GitHub firma siempre con la misma clave, guardada en el secreto `BUDDY_KEYSTORE` del repositorio. Así cada APK nuevo se instala encima del anterior sin perder los datos. Los APK de antes del 31-12-2026 llevaban otra clave: la primera vez hay que hacer una copia (Ajustes → Copia de seguridad), desinstalar e instalar el nuevo.

## Qué probar en el teléfono
- Crea una automatización «Conecte auriculares → Abrir una app» y otra a una hora con «Avisarme».

1. Pulsar, pulsación larga, deslizar y hacer scroll en Ajustes.
2. Abrir una app que esté cerrada y leer la pantalla.
3. Escribir en un campo de una app y en una página web.
4. Una secuencia `do_steps` de varios pasos.
5. Pulsar Stop y tocar la pantalla mientras Vexa trabaja.
6. Modo Live con LiveVision.

Si alguna app se lee "a medio cargar", sube `QUIET_MS` en `Tools.java` (ahora 120 ms).


## Modo Rayo, caminos aprendidos y menos espera

- **Modo Rayo** (`DirectCore.fast`, `Brief.java`; Ajustes → motor directo, encendido): el modelo no piensa antes de un toque sencillo
  y recibe las herramientas en pocas palabras (unos 17.600 caracteres → 7.900). Prueba `none`, `minimal` y `low` hasta dar con lo
  mínimo que admite el modelo y lo recuerda. Tras un paso que falla vuelve a pensar; a los tres fallos o 15 pasos, ya hasta el final.
  Una pregunta, un nivel elegido a mano en el chat y las reglas de notificaciones no lo usan.
- **Caminos aprendidos** (`Paths.java`, `Learned.java`, `Tools.runPath`; encendido): una orden que salió bien se repite sin el modelo,
  buscando cada botón por su texto y con las mismas aprobaciones. Si lo escrito venía en la orden y esta nombra la app, vale con otras
  palabras («busca X en YouTube»). No aprende preguntas, lo que cambia («el último», «hoy»), ni lo que envía, compra o borra. Un
  interruptor solo se toca si está como la otra vez. Si la pantalla no encaja, sigue el modelo desde ahí. «No, mal» o Parar lo olvidan.
- **Menos espera** (`Tools.shown`): entre pasos ya conocidos sigue en cuanto el siguiente botón está quieto en la pantalla.
- **Petición de respaldo** (`DirectCore.second`, con el Modo Rayo): si el servicio no da señales en mucho más de lo que suele tardar ese
  modelo (4 s sin datos; luego, entre 1,5 y 8 s según su ritmo), se le pregunta otra vez y vale la primera respuesta que llegue. Como mucho
  una por cada cuatro pasos. No se usa con un modelo del propio móvil.
- **Codex con el plan gratis de ChatGPT** (`codex_default` en `linux/buddy-run`): en «Predeterminado» usa Luna, porque el modelo que Codex
  elige por su cuenta puede no estar en ese plan (se quedaba sin contestar). Un modelo elegido a mano se respeta; los planes de pago, igual.

## Los agentes de Linux (OpenCode, Codex…), más rápidos

Ajustes → Agentes y modelos → «Más rápido con cualquier agente»; los tres vienen encendidos.

- **Caminos aprendidos con cualquier agente** (`Direct.byItself`, `Learned.Track`): también aprende de lo que hacen los agentes de Linux y lo
  repite sin arrancarlos; si no encaja, el agente sigue desde ahí.
- **Arranque adelantado** (`Ready.java`, `buddy-run ready`): OpenCode y Codex se abren al empezar a hablar y esperan el mensaje. OpenCode deja
  además su servidor caliente: en un PC, de 0,94 a 0,06 s hasta preguntar al modelo. No gasta peticiones antes; con menos de 700 MB libres, tras
  60 s o si el mensaje no llega, se cierra. No vale para el primer mensaje de un chat nuevo.
- **Modo ligero automático** (`Lite.auto`, `Lite.order`): una orden solo del móvil va a OpenCode con instrucciones cortas y pocas herramientas. No
  se usa con herramientas de Linux, equipos ni servidores MCP propios, ni si el usuario eligió el modo a mano.
- Prueba nueva: `tests/agents.sh` instala el Linux de Vexa y el OpenCode real en un Android simulado.

## Planes completos, atajos directos y toques más ligeros

- **Plan completo con desvíos** (`Tools.doSteps`, `Plan.java`): el modelo manda la tarea entera de una vez (hasta 40 pasos, de una app a otra) y
  Vexa la hace sola. Lo que puede salir o no va como `if`, `unless` u `optional`. Si un botón no está a la vista, baja a buscarlo. Se para si
  algo falla, si el usuario dice algo o a los 4 minutos, y dice qué pasos quedan. Enviar, comprar y borrar preguntan igual que antes.
- **Atajos directos** (`Places.java`): `open_app` va directo a una página de Ajustes (`page`) o a los resultados de una búsqueda (`search`:
  YouTube, YouTube Music, Spotify, Maps, Play Store, Netflix, navegadores). «Abre los ajustes de bluetooth» y «busca gatos en YouTube» se hacen
  sin el modelo. El chat de un contacto no tiene atajo: haría falta permiso para leer los contactos.
- **Toques más ligeros**: las ventanas se piden una vez por toque, la lista de botones se guarda aparte y se lee una sola vez, no se espera a que
  la burbuja vuelva a su sitio, ni se busca en la pantalla nueva el botón de la anterior.

- **Menos espera tras cada toque** (`Tools.arrives`, `Tools.awaitRest`): en un plan sigue en cuanto aparece y se queda quieto el siguiente botón, sin
  esperar además a que la pantalla calle. Cuando la IA va a leer la pantalla sí se espera a que calle (que se lea igual dos veces no basta: una lista a medio cargar también lo hace). Si el botón no está
  y nada se mueve, baja a buscarlo enseguida en vez de esperar 1,5 s.

## Corregirlo mientras trabaja

`Correct.java`, `Correction.java`; Ajustes → Voz → «Corregirlo mientras trabaja» (encendido). Tras pedirle una tarea hablando, sigue escuchando.

- A la primera palabra («no…», «espera», una orden o su nombre) se queda quieto; un plan a medias se para entre dos pasos.
- Lo que sigue lo hace Vexa mismo si es una orden sencilla («métete en Ana», «vuelve», «escribe…»), y el agente se entera antes de su siguiente paso;
  el que tenía pensado ya no se hace. Con un modelo directo, lo que estaba pensando se descarta y se le pregunta de nuevo al momento.
- «Para» termina la tarea. «Aquí» es donde esté el puntero de Vexa.
- Solo con el reconocimiento de voz del móvil (los otros mandan el audio a un servicio); no escucha mientras suena música, se lee una respuesta o
  hay una tarjeta esperando, con el móvil bloqueado, ni más de 10 minutos.

## Codex termina las tareas del móvil

Codex 0.180 esconde al modelo las herramientas MCP («deferred»): Luna no veía ninguna de las 44 del móvil, abría la app o la web y se paraba.
Con `mcp_servers.phone.omit_tools_from=["deferred"]` las lee todas, y sus instrucciones dicen cómo llamarlas y que siga hasta acabar.
Además, si el móvil tardaba más de un segundo en contestar, Codex empezaba sin ninguna herramienta: `required=true` hace que las espere.
