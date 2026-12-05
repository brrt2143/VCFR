# VCFR para Android

Esta carpeta contiene la app Android nativa complementaria de VCFR. El control por voz, el subrayado de EPUB y la captura en Markdown funcionan en el teléfono sin conexión. Para pedir una explicación, elige un proveedor de IA y autoriza el envío de la frase.

Desde Android 10 puedes compartir texto y usar **Español (incluido en VCFR)**. Esta opción reconoce órdenes y dictado con el modelo Vosk que viene en el APK. También puedes seleccionar español de México, español de España, inglés, francés o portugués mediante el reconocedor local del sistema. Esas opciones requieren Android 12 o superior, un servicio de reconocimiento local y el idioma instalado en el teléfono.

## Capturas, voz y reproducción

- Recibe texto que el usuario comparte desde Readest, ReadEra, Kindle u otra app y permite guardarlo como cita en Markdown.
- Guarda las capturas en una nota Markdown elegida por el usuario mediante el selector de documentos de Android: puede abrir un archivo existente o crear uno nuevo (nombre sugerido «VCFR-Capturas.md») junto a su bóveda Obsidian, si el proveedor de archivos permite escribir en él. El filtro pide Markdown y texto plano para que los `.md` aparezcan aunque el proveedor los declare con otro tipo MIME.
- Compartir de nuevo suma el texto al borrador en lugar de sobrescribirlo; cancelar la selección nunca borra lo pendiente y, si guarda sin nota elegida, el guardado continúa solo al volver del selector.
- El guardado solo añade al final de la nota: cierra la línea anterior, deja un bloque con cabecera, fecha y fuente, bloquea el doble guardado por toques repetidos y conserva el texto si la nota fue movida o el permiso se revocó, para reintentarlo tras volver a elegir el archivo.
- Puede controlar pausa, reproducción y pista anterior/siguiente de reproductores que publican una sesión multimedia Android. Android requiere que la persona habilite explícitamente el acceso de notificaciones para consultar esas sesiones.
- Ofrece órdenes cerradas en español, inglés, francés y portugués. La escucha comienza al tocar el botón y se detiene cuando VCFR pasa al fondo. Di cada orden y deja una pausa breve al terminar.
- La opción «dicta una nota» guarda la siguiente frase reconocida como una nota Markdown.

## Subrayar y explicar una frase

Toca **Abrir un EPUB…** y elige un libro sin DRM. Toca el nombre del capítulo para cambiarlo. Las flechas recorren las frases y **Frase … de …** abre una lista para elegir una. Puedes seleccionar también parte de la frase visible. Elige o crea una nota Markdown para recibir las citas.

- **«Subraya esta frase»** marca esa aparición de la frase dentro de la copia del EPUB que guarda VCFR y la añade automáticamente a la nota Markdown elegida. Con los controles táctiles, pulsa **Subrayar y guardar en Markdown**. Para conservar el libro anotado fuera de la app, pulsa **Guardar una copia del EPUB subrayado…**.
- **«Explica esta frase»** o **«Explícame esto»** abre una consulta sobre la selección. Revisa la frase, el destino, el modelo y el idioma, y confirma el envío. La respuesta se muestra en VCFR. Puedes pedir una explicación sin subrayar la frase.

Si compartes una frase desde otra app con el mismo EPUB abierto en VCFR, la app busca la coincidencia exacta. Si aparece más de una vez, elige la aparición que deseas subrayar. También puedes seleccionar texto en el borrador compartido y pulsar **Explicar selección del borrador**. Para OpenRouter introduce el identificador de modelo y la clave de tu cuenta. Para Hermes u otro servidor compatible con OpenAI, indica la URL completa de `chat/completions`. La app recuerda la URL, el idioma y el modelo. La clave se introduce en cada solicitud. Los destinos remotos requieren HTTPS. Para un servidor local puedes usar HTTP en `127.0.0.1` y conectar con el equipo por USB siguiendo la demo.

Readest comparte texto mediante Android. Ese texto por sí solo carece de la posición exacta y del permiso de escritura sobre el libro. Si quieres ver los subrayados de VCFR en Readest, abre allí el **EPUB anotado exportado**. Los enlaces a anotaciones de Readest identifican un libro y una nota que ya existe en su biblioteca. [Enlaces de Readest](https://github.com/readest/readest/blob/main/apps/readest-app/src/utils/deeplink.ts) · [Recepción de texto compartido en Android](https://developer.android.com/training/sharing/receive)

Con una sesión de Readest activa (oficial o la variante «Readest VCFR»), «Subraya esta frase» o el botón **Subrayar frase narrada en Readest** envían el comando del contrato VCFR → Readest: Readest localiza la frase que está narrando por su CFI, la guarda en su biblioteca y responde. VCFR solo confirma lo que Readest ya guardó y nunca busca el texto por su cuenta. Sin el parche VCFR en Readest (ver [PARCHE-READEST.md](../PARCHE-READEST.md)), la orden termina en el aviso de tiempo agotado y nada se escribe.

Las órdenes de notas al pie y «Explica el último párrafo» corresponden al lector de escritorio, que conoce el avance de su narración. [Recorrido de prueba con un EPUB original](../demo/lectura-contextual.md#probar-el-subrayado-y-la-explicación-en-android)

### Comprobar la voz en un teléfono

1. Abre VCFR, selecciona **Español (incluido en VCFR)**, toca **Activar micrófono mientras VCFR está abierto** y concede permiso para usar el micrófono. Espera a que aparezca **Escuchando en español**. En el primer uso la app prepara el modelo.
2. Di **«ayuda»**. Debe aparecer la lista de órdenes incluso sin un reproductor abierto. Puedes repetir esta prueba en modo avión para comprobar que el audio se procesa en el teléfono.
3. Para probar el control multimedia, reproduce audio en una app que ofrezca una sesión multimedia, concede a VCFR el acceso a notificaciones y selecciona el reproductor. Di **«pausa»** y luego **«continúa»**. Comprueba ambos cambios en el reproductor.
4. Elige una nota Markdown de prueba. Di **«dicta una nota»**, espera el aviso y di una frase. Abre la nota y comprueba que la frase aparece una sola vez.
5. Envía VCFR al fondo mientras escucha. Al regresar, comprueba que el micrófono requiere otra activación.

Si «ayuda» falla, anota la opción de idioma y el mensaje que aparece junto al micrófono o bajo la lista de órdenes. Comprueba el permiso de micrófono de VCFR en los ajustes de la aplicación. Si falla una de las voces del sistema, repite con **Español (incluido en VCFR)**.

## Alcance deliberado

Esta app móvil **todavía no transcribe por sí sola archivos de video ni extrae el audio interno de YouTube u otros reproductores**. Las funciones de lectura y anotación de EPUB conviven con el texto compartido, el dictado y los controles multimedia. La transcripción de archivos con Whisper local, marcas de tiempo y notas enlazadas queda como siguiente fase, después de elegir y probar un motor Android local que pueda compilarse desde sus fuentes en F-Droid. En equipos sin servicio de voz local de Android puedes usar el modelo español incluido, las funciones escritas y los botones multimedia.

Tampoco ofrece acceso universal a la pantalla, automatización por accesibilidad ni ejecución en segundo plano. El contenido compartido y el archivo de nota se procesan solo cuando la persona realiza la acción.

## Privacidad y permisos

- El permiso `INTERNET` permite consultar el proveedor de explicaciones elegido. Cada envío requiere tu confirmación. Los datos del libro que recibe el proveedor se limitan a la frase que aparece en la vista previa. Cancelar tras el envío descarta la respuesta, aunque el proveedor puede haber recibido la frase.
- `RECORD_AUDIO`: solo se solicita al activar el botón de escucha. El modelo español incluido recibe el audio en el propio teléfono. Para los idiomas del sistema VCFR usa el servicio de reconocimiento local de Android.
- Acceso a notificaciones: opcional y lo requiere Android para permitir consultar las sesiones de medios activas.
- El acceso a la nota se concede al elegir el archivo en el selector del sistema; VCFR no recorre ni indexa el almacenamiento.

Las opciones del sistema usan `SpeechRecognizer.createOnDeviceSpeechRecognizer` (API 31). Cuando falta el servicio local, el selector permite volver al español incluido.

## Compilar y probar

Requisitos: JDK 17, Gradle 8.7 y Android SDK Platform/Build Tools 35.

```bash
cd android
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Gradle descarga y verifica el ZIP del modelo al compilar. Si ya tienes el ZIP de escritorio, puedes reutilizarlo con el comando siguiente desde `android/`.

```bash
gradle assembleDebug -PvcfrSpanishModelZip="/ruta/vosk-model-small-es-0.42.zip"
```

Para probar el analizador y la escritura Markdown desde ese mismo directorio, ejecuta

```bash
./tools/test-command-parser.sh
```

La prueba acústica usa eSpeak NG, FFmpeg, un JDK y el paquete Python `vosk`. Con el modelo descomprimido en el equipo, ejecuta desde `android/`

```bash
python3 tools/test-spanish-speech.py "/ruta/vosk-model-small-es-0.42"
```

El ensayo usa la gramática y el analizador de la app sobre órdenes sintetizadas y una frase ajena al catálogo. La captura por micrófono se comprueba con la prueba en teléfono descrita arriba.

No se incluye un Gradle Wrapper binario; se evita añadir un JAR de herramienta generado al repositorio. F-Droid debe construir desde el código fuente con su entorno mantenido.

## Reutilizar el reconocimiento en MarginOCR

El adaptador Android [OfflineSpanishSpeech](app/src/main/java/org/vcfr/android/OfflineSpanishSpeech.java) entrega frases al terminar la intervención. MarginOCR podría usarlo para dictar una corrección mientras se revisa una cita. Para integrarlo, reutiliza el empaquetado del modelo y los avisos de terceros, solicita el micrófono al activar el dictado y libera el reconocimiento al salir de la pantalla. La transcripción debe llegar al editor para revisión antes de modificar la cita. El [analizador de órdenes](app/src/main/java/org/vcfr/android/CommandParser.java) contiene acciones propias de VCFR.

## F-Droid

El código de VCFR usa MIT. El APK incorpora el motor Vosk, el modelo español y JNA para cargar las bibliotecas nativas. La compilación para F-Droid deberá revisar el origen de esas bibliotecas nativas y del modelo. Consulta los [avisos de terceros](../THIRD-PARTY-NOTICES.md).

El archivo [`fdroid/org.vcfr.android.yml.example`](fdroid/org.vcfr.android.yml.example) es una plantilla. Antes de solicitar inclusión, publica una versión revisada en un tag, reemplaza el marcador `commit` de la plantilla por el SHA completo de ese tag y crea la propuesta de metadatos en `fdroiddata`. La inclusión no es automática: F-Droid revisa licencia, fuentes, dependencias, privacidad y compilación reproducible.

En esta rama no se genera ni se firma un APK de publicación. La comprobación debe completarse con JDK 17, Gradle/Android SDK 35 y después con el proceso de construcción de F-Droid.
