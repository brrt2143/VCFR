# Lectura contextual de VCFR

Rama de desarrollo `feature/lectura-contextual`, creada desde `412455f`, la última entrega preparada. El trabajo se desarrolla en una copia de trabajo independiente.

## Decisiones

- El modo de lectura local controla la narración y recibe la confirmación de fin de cada párrafo. MPRIS expone metadatos y estado del reproductor externo, insuficientes para asegurar la finalización de un párrafo.
- El índice conserva el texto y el capítulo de los índices anteriores y añade referencias a las notas.
- Las explicaciones utilizan una instantánea de un único párrafo completado. El permiso para un destino externo se solicita por envío.
- Android mantiene su función de compañero para texto compartido y controles multimedia.

## Estado al 30 de noviembre de 2026

Implementación de escritorio completa en esta rama. La guía [demo/lectura-contextual.md](demo/lectura-contextual.md) contiene el EPUB reproducible, la configuración del servidor local y el ensayo manual.

| Área | Implementación y verificación |
| --- | --- |
| Índice EPUB | Referencias semánticas EPUB3, archivos separados y notas EPUB2 con enlace de retorno. Se conservan los índices anteriores. El arranque con `--book` crea una caché de nuevo formato. |
| Audio | Dos voces eSpeak NG independientes y tres modos de notas. La prueba con mpv real y salida nula confirmó que la posición queda fija en pausa y vuelve a avanzar en el mismo flujo. |
| Explicación | Una prueba integrada envió un único párrafo completado por HTTP a un servidor de prueba local y reanudó el fragmento interrumpido. Las pruebas cubren denegación de consentimiento, cancelación, redirecciones, problemas de conexión y tiempo máximo. |
| Inferencia real | Prueba aislada con llama-server local, CPU y LFM2.5-1.2B-Instruct-Q8_0. El modelo explicó un párrafo sintético en español en 3,23 segundos tras cargar. Se cerró el servidor de prueba. |
| Compatibilidad | Pasaron 71 pruebas Python, sin omisiones, además del analizador Android y las 13 comprobaciones de escritura Markdown. Compilación de módulos Python y enlaces internos de la documentación verificados. |

## Reanudar la validación manual

Desde esta copia de trabajo ejecuta `python3 -m unittest vcfr/test_*.py` y `sh android/tools/test-command-parser.sh`. Para la validación manual sigue el recorrido de la demo. Quedan pendientes:

- Abrir la ventana real de Tk en GNOME y probar la lectura junto a Readest y el arranque desde Calibre. El entorno de desarrollo no ofrecía una pantalla accesible.
- Escuchar ambas voces en altavoces y auriculares y emitir las órdenes mediante el micrófono físico. Comprobar la pausa en mitad de una frase y el retorno después de cancelar.
- Compilar el APK con Gradle 8.7, JDK 17 y Android SDK 35. Comprobar texto compartido, el mensaje de alcance y los comandos en un teléfono Android. El compañero móvil conserva las funciones de captura y control multimedia.
- Probar servicios reales de OpenRouter y Hermes con un párrafo autorizado. La integración HTTP y la inferencia local sí se probaron; estas cuentas y sus credenciales no se utilizaron.

Las ramas de entrega y publicación conservan las referencias previas. Los cambios se registraron únicamente en la rama de desarrollo local.

### Segunda pasada de validación manual

El 30 de noviembre se repitieron las 71 pruebas Python y el guion Java de Android con éxito. Se instaló el ZIP del complemento en un perfil temporal de Calibre y se invocó su acción real sobre una biblioteca de prueba con selección programática. La copia del EPUB coincidió byte a byte con el original. El proceso de VCFR iniciado por Qt indexó los dos párrafos y la nota de la demo. Tk llegó a la apertura de la ventana y falló al conectar con la pantalla `:0`. La selección mediante clic y la sesión real con Readest siguen pendientes.

El servidor de audio rechazó la conexión. El entorno Android dispone de platform-tools y Java 27, sin Gradle 8.7 ni la plataforma y herramientas de compilación 35. No había conexión con ADB ni con la API local de Hermes en el puerto 8642, y esta sesión carecía de una clave OpenRouter configurada. Las pruebas físicas, la compilación del APK y las consultas a las dos cuentas permanecen pendientes.

### Reanudación desde 2f19582

Git confirmó que desde la implementación `9ce0ec8` solo se había modificado este registro. Las 18 referencias de entrega y publicación coincidían con las referencias previamente verificadas. Se recuperó la siguiente tarea desde este documento. Las pruebas ya cerradas conservan su resultado anterior.

- Se prepararon en aislamiento Gradle 8.7 y un JDK 17, verificando sus SHA-256. Se ejecutó `assembleDebug` con el código de Android de la rama. El fallo se produjo antes de compilar Java, al resolver dependencias: falta aceptar la licencia de Platform 35 y Build Tools 34. No se generó APK. En esta máquina queda una copia de las herramientas en `.cache/validacion-android`, fuera de Git, para la revisión interactiva solicitada por el usuario.
- El backend LFM2.5 local arrancó para probar el gateway real de Hermes. El gateway devolvió código 1 por falta de acceso a sockets Unix antes de abrir su servidor HTTP. Ningún párrafo se envió. Se cerraron ambos procesos.
- Pantalla, audio, teléfono y credencial OpenRouter siguen sin estar disponibles en esta sesión. Los criterios y las condiciones de reanudación están en [TASKS.json](TASKS.json), [BLOCKERS.md](BLOCKERS.md) y [HANDOFF.md](HANDOFF.md).

### Compilación tras la instalación interactiva del SDK

Con el SDK instalado por el usuario, se corrigió un conflicto de rutas de preferencias del entorno temporal de Gradle. `assembleDebug` completó las 31 tareas con Gradle 8.7 y JDK 17. El APK contiene `org.vcfr.android` 0.1.0, con API mínima 29 y objetivo 35. `apksigner verify --verbose` confirmó firma v2 con un firmante. SHA-256: `00d4927489b8304b1f9a7034afbb6eb8bb36b49494362770202b254e076f03a1`. El código fuente Android compilado coincide con el de esta rama.

La siguiente comprobación Android es física. El daemon ADB arrancó y `devices -l` devolvió una lista vacía. No se instaló el APK en ningún teléfono. Las demás validaciones abiertas están en BLOCKERS.md.

El ensayo físico alcanzó la detección USB del Redmi (2717:ff48). La terminal reportó «no permissions». Se verificó la regla Xiaomi de android-udev, el grupo adbusers y la etiqueta uaccess. La instalación aún espera acceso USB y, si Android la solicita, autorización de depuración.

### Voz en el Redmi y APK 0.1.1

El usuario probó la versión inicial en el Redmi. Los controles táctiles respondieron y ninguna orden de voz funcionó. La app dependía del reconocedor local del sistema y ocultaba su error al cerrar el micrófono. Ante «ayuda», el usuario no observó ningún cambio en la pantalla de esa versión. El diagnóstico exacto del proveedor del teléfono sigue sin confirmarse.

La actualización incorpora el modelo español Vosk, selecciona un vocabulario de órdenes y cambia a dictado libre para guardar la siguiente frase. Las variantes nativas siguen disponibles. La guía Android documenta la reutilización del adaptador, el empaquetado y la prueba acústica para MarginOCR.

Se verificaron 71 pruebas Python y las pruebas Java. Con el modelo real y voz sintetizada, el analizador identificó ocho órdenes y rechazó una frase ajena. Gradle compiló el APK 0.1.1. El manifiesto pide micrófono, el modelo empaquetado coincide con el ZIP original y el certificado coincide con el de la versión anterior. El APK y su SHA-256 figuran en HANDOFF.md y TASKS.json, respectivamente.

ADB no enumeró dispositivos en esta sesión. Sigue pendiente instalar la actualización en el Redmi y pronunciar «ayuda» ante su micrófono.

### Android 0.2.0 · Subrayado y explicación de frases

El usuario confirmó que 0.1.1 responde en el Redmi. La versión 0.2.0 añade selección por posición en el EPUB, subrayado persistente en la copia de lectura, exportación automática con recuperación de escrituras parciales al Markdown y explicación voluntaria de la frase seleccionada. Cada consulta muestra el texto, el destino, el modelo y el idioma antes del envío. El original se conserva; la copia EPUB con marcas se puede abrir en otros lectores.

Las seis suites Java pasaron. La prueba integrada reabrió el EPUB anotado de la demo y comprobó que el reintento de Markdown conserva una sola cita. Se comprobó también la reapertura de «En un lugar…» en la copia de Don Quijote del repositorio. El cliente HTTP se probó contra un servidor local. Vosk interpretó 11 órdenes sintetizadas y el analizador rechazó un control. Las 71 pruebas Python pasaron al repetir la suite; en la primera ejecución la posición de pausa de mpv varió 1,2 ms con audio nulo.

Gradle compiló `org.vcfr.android` con código 3. APK de depuración en `.cache/validacion-android/VCFR-0.2.1-debug.apk`, SHA-256 `9fbd9a73e632de15f909d9bed70d0587a2fc786b3c0d28a6701723f0a2eed672`, misma firma que 0.1.1 y 0.2.0. APK verificado con `apksigner verify --verbose` (v2 scheme). ADB no enumeró dispositivos en esta sesión. Pendientes el recorrido en pantalla, la escritura por SAF en la bóveda real y la explicación con el proveedor elegido por el usuario.

### Nueva entrega: subrayado contextual desde Readest
- Se añadió `readCurrentSentence()` a `MainActivity.java` para leer el texto de la frase actual desde la sesión multimedia de Readest (expuesta en `METADATA_KEY_TITLE`).
- `handleSpeech()` ahora intercepta «subraya esta frase» y, si Readest es la sesión activa, localiza la frase en el libro VCFR y genera un deep link `readest://book?cfi=...`.
- `findCFIInBook()` construye un ancla SHA-1 inequívoco con el texto de la frase y el capítulo. El libro debe estar abierto en VCFR antes de usar el comando.
- `openReadestAtCfi()` abre Readest en la posición indicada mediante un deep link `readest://book?cfi=...`.
- `BookReader.bookKey()` expone la clave SHA-256 del libro cargado actualmente.
- Los métodos `extractBookHash` y `readestBookHashes` se eliminaron; el hash no es necesario para el flujo de navegación.
- `bookFile(String)` en `BookReader.java` se hizo package-private para que MainActivity pueda acceder a la copia del libro.

### Android 0.2.2 · Subrayado contextual desde Readest — corrección de regresiones

Se corrigieron las cuatro regresiones detectadas en 0.2.1 y se añadieron pruebas de bordes:

- `onStop()` ya no apaga la escucha cuando Readest vuelve al primer plano. La escucha continúa activa hasta `onDestroy()`.
- `openReadestAtCfi()` usa `readest://book/{hash}/?cfi=...` con el hash real del libro, no un enlace genérico.
- `reader.highlight()` solo se llama cuando la búsqueda de la frase por Readest es satisfactoria; en los casos fallidos se respeta la selección previa de VCFR.
- `selectedSession` se comprueba por null antes de leer el paquete de la sesión multimedia.

Nuevas pruebas `HighlightSentenceEdgeCaseTest.java` que verifican que una orden sin sesión, sin ubicación confirmada o con frase ambigua termina sin modificar el EPUB ni el Markdown: 4 pruebas nuevas + 3 libres.

### Android 0.2.3 · La orden «subraya esta frase» pasa por el contrato con Readest

El flujo anterior leía `MediaMetadata.title` y buscaba ese texto en la copia
del libro de VCFR; el contrato VCFR → Readest lo prohíbe porque el título
multimedia no es una ubicación. La orden ahora sigue el contrato:

- `ReadestHighlightProtocol.java` (sin clases de Android, probado con javac)
  encapsula el comando `com.bilingify.readest.action.HIGHLIGHT_SPOKEN_SENTENCE`,
  la puerta de paquetes (`com.bilingify.readest` y la variante `.vcfr`, exactos),
  el `request_id` nuevo por petición, la interpretación del JSON del contrato y
  los mensajes de estado que nunca anuncian un guardado no confirmado.
- `MainActivity` envía el comando por `MediaController.sendCommand` con un
  `ResultReceiver`, guarda una petición en vuelo con tiempo máximo de 8 s
  (el mismo margen del contrato) e ignora respuestas tardías. Los errores del
  contrato (`unauthorized`, `no_book`, `no_location`, `timeout`, …) terminan
  siempre avisando «Nada se guardó». Para sesiones que no son Readest el comando
  sigue subrayando en el libro abierto de VCFR, como en 0.2.x.
- Se retiraron `findCFIInBook()`, `openReadestAtCfi()`, `readCurrentSentence()`
  y `sha1()`, y `BookReader.bookKey()` quedó sin usar y se eliminó: la ubicación
  la resuelve Readest con el CFI de `getSpokenSentence()` (mismo camino que
  Shift+M) y la persiste en su `config.json` con el parche documentado en
  [PARCHE-READEST.md](PARCHE-READEST.md).
- Nuevo botón «Subrayar frase narrada en Readest» para probar la orden sin
  micrófono.

Pruebas: `ReadestHighlightProtocolTest` (12 comprobaciones del cliente) y
`ReadestHighlightContractTest` (recorrido de contrato contra un Readest de
prueba fiel: dos frases idénticas con CFI distinto, la segunda subrayada una
sola vez al repetir la orden y el subrayado persiste tras reabrir el libro,
sobre un EPUB fixture con la frase repetida). Las ocho suites del guion
`android/tools/test-command-parser.sh` pasaron, igual que en la línea base.
APK 0.2.3 (código 6) compilado con Gradle 8.7 y JDK 17 del SDK local, firma
debug v2 verificada, SHA-256 `04a0819608ea53c7d0a42ec77ecbafb036473854f87850a577e6916ae8ccb774`.

El Redmi sí estaba conectado y autorizado en esta sesión
(`0273ab860404`, Android 12, con VCFR 0.2.0 y Readest oficial sin parche); la
instalación en el teléfono la hace el usuario según el contrato. Sin el APK
variante de Readest la orden real termina en el aviso de tiempo agotado, que es
el resultado honesto esperable. El parche de Readest se conserva en commits
locales; no se hizo push a `readest/readest`.

