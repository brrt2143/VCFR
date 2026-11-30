# VCFR para Android

Esta carpeta contiene la app Android nativa complementaria de VCFR. El objetivo es ofrecer control por voz y captura de lectura en teléfonos sin exigir una cuenta, servidor de IA, telemetría ni permiso de Internet.

La captura desde Compartir requiere Android 10 o superior. Las órdenes habladas requieren Android 12 o superior y reconocimiento local disponible.

## Qué incluye esta primera versión

- Recibe texto que el usuario comparte desde Readest, ReadEra, Kindle u otra app y permite guardarlo como cita en Markdown.
- Guarda las capturas en una nota Markdown elegida por el usuario mediante el selector de documentos de Android: puede abrir un archivo existente o crear uno nuevo (nombre sugerido «VCFR-Capturas.md») junto a su bóveda Obsidian, si el proveedor de archivos permite escribir en él. El filtro pide Markdown y texto plano para que los `.md` aparezcan aunque el proveedor los declare con otro tipo MIME.
- Compartir de nuevo suma el texto al borrador en lugar de sobrescribirlo; cancelar la selección nunca borra lo pendiente y, si guarda sin nota elegida, el guardado continúa solo al volver del selector.
- El guardado solo añade al final de la nota: cierra la línea anterior, deja un bloque con cabecera, fecha y fuente, bloquea el doble guardado por toques repetidos y conserva el texto si la nota fue movida o el permiso se revocó, para reintentarlo tras volver a elegir el archivo.
- Puede controlar pausa, reproducción y pista anterior/siguiente de reproductores que publican una sesión multimedia Android. Android requiere que la persona habilite explícitamente el acceso de notificaciones para consultar esas sesiones.
- Ofrece órdenes cerradas en español, inglés, francés y portugués. La escucha comienza al tocar el botón, usa `createOnDeviceSpeechRecognizer`, se detiene cuando VCFR pasa al fondo y no usa palabra de activación.
- La opción «dicta una nota» guarda la siguiente frase reconocida como una nota Markdown.

## Notas al pie y explicación del último párrafo

El lector de escritorio de VCFR usa el índice del EPUB y el avance de su propia narración para leer notas y explicar un párrafo terminado. El compañero Android recibe selecciones mediante **Compartir** y muestra el título de la sesión multimedia externa. Esa información carece de referencias a las notas y de una señal de fin de párrafo.

En Android, «Leer notas», «Omitir notas», «Cambiar voz de notas», «Explícame esto» y «Explica el último párrafo» muestran cómo acceder a la lectura contextual en el escritorio. El reproductor conserva su estado y la captura permanece en el editor. El teléfono sigue funcionando sin permiso de Internet.

**Prueba pendiente en teléfono físico.** Comparte un fragmento, inicia la escucha en español y di «Explícame esto» durante la reproducción. Comprueba que se muestra la indicación de escritorio, que el reproductor sigue donde estaba y que la cita continúa disponible para guardarla. Repite con «Leer notas».

## Alcance deliberado

Esta app móvil **todavía no transcribe por sí sola archivos de video ni extrae el audio interno de YouTube u otros reproductores**. El primer alcance móvil se centra en texto compartido, dictado y control de sesiones multimedia. La transcripción de archivos con Whisper local, marcas de tiempo y notas enlazadas queda como siguiente fase, después de elegir y probar un motor Android local que pueda compilarse desde sus fuentes en F-Droid. En equipos sin reconocimiento de voz integrado y local, las funciones escritas y los botones multimedia siguen disponibles.

Tampoco ofrece acceso universal a la pantalla, automatización por accesibilidad ni ejecución en segundo plano. El contenido compartido y el archivo de nota se procesan solo cuando la persona realiza la acción.

## Privacidad y permisos

- La app no declara `INTERNET`, no integra analítica ni SDKs de anuncios o servicios propietarios.
- `RECORD_AUDIO`: solo se solicita al activar el botón de escucha. El código usa el servicio de reconocimiento local de Android, no el reconocedor genérico que puede transmitir audio.
- Acceso a notificaciones: opcional y lo requiere Android para permitir consultar las sesiones de medios activas.
- El acceso a la nota se concede al elegir el archivo en el selector del sistema; VCFR no recorre ni indexa el almacenamiento.

El reconocimiento local del sistema debe estar disponible y tener descargados los idiomas elegidos en el dispositivo. Android ofrece `SpeechRecognizer.createOnDeviceSpeechRecognizer` desde API 31. La app comprueba esta capacidad y deja desactivado el micrófono si falta.

## Compilar y probar

Requisitos: JDK 17, Gradle 8.7 y Android SDK Platform/Build Tools 35.

```bash
cd android
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Prueba de la lógica sin dependencias de Android (analizador de órdenes y bloque de captura Markdown):

```bash
./tools/test-command-parser.sh
```

No se incluye un Gradle Wrapper binario; se evita añadir un JAR de herramienta generado al repositorio. F-Droid debe construir desde el código fuente con su entorno mantenido.

## F-Droid

La licencia del proyecto es MIT. El módulo no incorpora bibliotecas Android externas; usa el SDK de Android y el plugin de Gradle como herramientas de compilación. No hay dependencias que descargar durante la ejecución ni servicios de red requeridos.

El archivo [`fdroid/org.vcfr.android.yml.example`](fdroid/org.vcfr.android.yml.example) es una plantilla. Antes de solicitar inclusión, publica una versión revisada en un tag, reemplaza el marcador `commit` de la plantilla por el SHA completo de ese tag y crea la propuesta de metadatos en `fdroiddata`. La inclusión no es automática: F-Droid revisa licencia, fuentes, dependencias, privacidad y compilación reproducible.

En esta rama no se genera ni se firma un APK de publicación. La comprobación debe completarse con JDK 17, Gradle/Android SDK 35 y después con el proceso de construcción de F-Droid.
