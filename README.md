# VCFR — Voice Command For Readest

[Repositorio en GitHub](https://github.com/brrt2143/VCFR)

![Identidad visual de VCFR](assets/vcfr-logo.svg)

## Demostración en video

https://github.com/user-attachments/assets/5c8b4d10-2e13-4b9c-b366-e373534ce416

[Descargar el MP4](https://raw.githubusercontent.com/brrt2143/VCFR/main/demo/VCFR-Demo.mp4)

Asistente local de lectura por voz y captura de notas para lectores de libros electrónicos. VCFR controla lectores que anuncian sus controles mediante MPRIS (pausa, reanuda, frase anterior/siguiente y velocidad cuando el reproductor lo admite), reconoce órdenes con Vosk y usa un servidor compatible con la API de OpenAI en LM Studio para explicar el texto seleccionado. Las notas son Markdown, por lo que funcionan en Obsidian y otros editores.

**Estado:** demostración funcional en Linux; integración con Calibre empaquetada, todavía pendiente de validación dentro de una instalación real de Calibre. No se anuncia como extensión nativa universal.

## Lectura local con dos voces

Abre un EPUB con `python3 -m vcfr.app --book libro.epub` y pulsa **Leer con VCFR**. Si el lector externo seleccionado estaba reproduciendo, VCFR lo pausa. La narración propia empieza al principio del párrafo identificado o en el primero del libro si aún no hay coincidencia. **Volver al lector externo** cierra esta sesión. En el modo habitual, Readest y Calibre conservan sus controles.

En **Voces y notas…** elige dos voces de eSpeak NG, por ejemplo `es` y `es+f3`. Puedes consultar los identificadores con `espeak-ng --voices`. La narración requiere eSpeak NG y mpv. Ambos funcionan sin red. Los índices JSON anteriores siguen sirviendo para el texto principal. Abre de nuevo el EPUB o vuelve a indexarlo para incorporar las referencias de notas.

| Modo | Qué ocurre al llegar a una referencia |
| --- | --- |
| Omitir notas | Continúa la voz principal. |
| Leer notas | La voz secundaria lee la nota y la principal continúa tras la referencia. |
| Leer notas al final del párrafo | Termina el texto principal y luego se leen las notas en orden de aparición. |

El índice resuelve referencias EPUB dentro del mismo archivo y entre capítulos y archivos de notas. Cada nota enlazada se narra una vez por recorrido y los enlaces de vuelta se excluyen de la narración. Un superíndice sin destino identificable queda como texto del libro.

**Explicar último párrafo** pausa el audio en curso y usa el último párrafo principal que terminó de sonar. Durante el primer párrafo, VCFR avisa que aún falta una lectura completa. Al recibir la explicación, la lee con la voz secundaria. **Continuar** devuelve el audio al punto interrumpido, incluso dentro de un fragmento. Puedes cancelar durante la consulta o mientras escuchas la respuesta. Este seguimiento requiere la narración local porque los metadatos MPRIS de un reproductor externo no confirman cuándo termina de sonar cada párrafo.

### Configurar las explicaciones

En **Voces y notas…** elige el proveedor, el identificador del modelo, el idioma (español, inglés, francés o portugués), la profundidad y el tiempo máximo. La lectura y las notas funcionan aunque el modelo esté apagado.

| Proveedor | Configuración |
| --- | --- |
| LM Studio / Ollama | Inicia el servidor y selecciona un modelo instalado. Los valores locales habituales son `http://127.0.0.1:1234/v1` y `http://127.0.0.1:11434/v1`, respectivamente. |
| OpenRouter | Selecciona el modelo de tu cuenta. Configura `OPENROUTER_API_KEY` en el entorno del proceso que abre VCFR. |
| Hermes / compatible | Indica la URL base de un servidor que ofrezca chat compatible con OpenAI y el nombre de modelo que acepta. Para Hermes se necesita el servidor API habilitado. Utiliza un perfil de explicación sin herramientas que actúen sobre tus archivos. |

El formulario guarda el **nombre** de la variable de entorno de la clave. Para un destino externo, Hermes, una pasarela compatible o un modelo de nube de Ollama reconocido, cada solicitud muestra el párrafo, el modelo y el destino antes del envío. **Cancelar** descarta esa solicitud. Si tu servidor local reenvía consultas o desconoces dónde se ejecuta el modelo, selecciona **compatible** para confirmar cada envío. Cancelar una solicitud ya enviada cierra la conexión y descarta la respuesta. El proveedor puede haber recibido el texto.

La [demostración reproducible](demo/lectura-contextual.md) incluye un EPUB original, un servidor de prueba local e instrucciones para ensayar con un modelo real. En Android puedes abrir un EPUB sin DRM en VCFR, seleccionar una frase y decir **«Subraya esta frase»**. La marca se conserva en la copia del libro y la cita se añade automáticamente a tu nota Markdown. **«Explícame esto»** permite revisar y enviar esa frase a tu proveedor de IA. Las órdenes de voz en español funcionan sin conexión desde Android 10. [Guía de Android](android/README.md#subrayar-y-explicar-una-frase)

## Novedades por entrega

### 2027-01-25 · Marcar fragmentos para volver a ellos

**Marcar o desmarcar fragmento** guarda un marcador en el historial local. **Ir al siguiente marcador** recorre los fragmentos marcados de esa transcripción, incluso después de volver a abrirla.

### 2027-01-18 · Ir a un instante del audio

**Ir al tiempo…** selecciona el fragmento que contiene el instante indicado en segundos, MM:SS o HH:MM:SS. Después del primer separador, cada campo lleva dos dígitos (por ejemplo, `1:03` o `0:01:03`). Un silencio entre fragmentos lleva al siguiente. Un tiempo anterior al primer fragmento o igual o posterior al final del último muestra un aviso.

### 2027-01-11 · Buscar texto en una transcripción

**Buscar texto…** y **Buscar siguiente** recorren la transcripción desde el fragmento seleccionado y vuelven al inicio al alcanzar el final. La búsqueda admite palabras sin acentos.

### 2027-01-04 · Exportar subtítulos SRT

En la ventana de video, el menú **Transcripción → Exportar subtítulos SRT…** guarda los fragmentos con marcas de tiempo y texto UTF-8.

### 2026-12-28 · Exportar tarjetas a Anki

Para crear una tarjeta de Anki, usa **Crear tarjeta del párrafo actual** en el lector o **Crear tarjeta** en la transcripción. Revisa la respuesta, escribe la pregunta y exporta el TSV. En Anki, importa con el tipo Básico, asignando la primera columna al anverso y la segunda al reverso. El reverso incluye la fuente.

### 2026-12-21 · Escuchar el fragmento seleccionado

Con el archivo original disponible, **Escuchar** o «reproduce este fragmento» reproduce solo el intervalo seleccionado mediante ffplay (FFmpeg).

### 2026-12-14 · Reabrir una transcripción

El historial del panel guarda cada transcripción completa y su posición en el directorio de datos privado del usuario. Pulsa **Historial… → Reabrir** para volver al último fragmento seleccionado.

### 2026-12-07 · Compartir texto desde Android

En Android, comparte el texto seleccionado con VCFR y elige la nota Markdown en la que quieres añadirlo. Consulta el [compañero Android](android/README.md).

### 2026-11-30 · Elegir un modelo Whisper local

Para usar Whisper sin red, abre **Transcribir video → Carpeta local…** y selecciona la carpeta del modelo CTranslate2 que contiene model.bin. VCFR recuerda esa carpeta para la próxima sesión.

## Qué hace

- Reconoce órdenes en español, inglés, francés y portugués con modelos locales; solo escucha después de activar el micrófono. La frase de activación se puede cambiar por cualquier palabra o frase en Preferencias.
- Guarda el párrafo identificado en una nota existente sin pausar ni cambiar el estado del lector; evita duplicados y guarda una copia de seguridad de la nota previa.
- Antes de escribir, comprueba que el texto coincide literalmente con un párrafo extraído del EPUB sin DRM. Si no puede identificarlo, no escribe nada.
- Puede pausar para explicar, resumir, dar un ejemplo, definir conceptos clave o proponer una pregunta; reanuda opcionalmente si la lectura estaba activa.
- Incluye botones, campo de texto, vista previa del párrafo, medidor de micrófono, diagnóstico, control de reproducción, velocidad, nota y lector MPRIS detectado.
- Mantiene el audio del libro en el lector: VCFR lee sus propias respuestas con voz local opcional.

## Propósito

VCFR busca que la lectura y la captura de ideas sean más accesibles: los comandos por voz y la narración del lector pueden ayudar a personas ciegas o con baja visión, y también a quien prefiere usar las manos para otra tarea. La interfaz aún debe mejorar su compatibilidad con lectores de pantalla; la accesibilidad completa es un objetivo de desarrollo, no una promesa de la versión actual.

Además de facilitar la lectura, VCFR puede servir como herramienta de **gestión personal del conocimiento**: conservar citas con su referencia, relacionar ideas y llevarlas a una bóveda Markdown/Obsidian. “Segundo cerebro” es una forma popular de llamar a esta práctica; aquí usamos el término más concreto para describir la función.

## Roadmap

- **Transcripción de conferencias:** ya se pueden transcribir archivos locales y enlaces públicos, elegir fragmentos con marcas de tiempo y guardarlos por voz. El siguiente paso es mejorar la navegación por capítulos.
- **Accesibilidad de interfaz:** mejorar navegación por teclado, etiquetas accesibles, contraste y compatibilidad con lectores de pantalla.
- **Más lectores y exportadores:** añadir conectores solo cuando exista una interfaz fiable y documentada, manteniendo Markdown como formato de salida portable.

## Compatibilidad real

| Lector | Integración | Alcance actual |
| --- | --- | --- |
| Readest en Linux | MPRIS y aplicación compañera | Detecta controles y metadatos que exponga la versión instalada. Respaldo de teclado específico para la ventana de Readest, con confirmación de estado. No es un complemento interno de Readest. |
| Calibre | Complemento de acción de biblioteca | El ZIP abre el EPUB seleccionado en VCFR. No controla directamente la ventana independiente del visor de Calibre. Si el visor publica MPRIS, puede seleccionarse en VCFR. |
| Otros lectores de escritorio | MPRIS | Pueden funcionar si exponen estado, metadatos y acciones MPRIS compatibles; la lista se detecta al pulsar «Detectar lector». |
| ReadEra y otros lectores Android | [Compañero Android](android/README.md) | Comparte el texto seleccionado y elige una nota Markdown mediante el selector del sistema. |

La documentación de Readest publica TTS y un complemento de Calibre para administrar libros, pero no una API general de extensiones de terceros para controlar su lector desde dentro. Calibre, en cambio, documenta los complementos de acciones de interfaz. VCFR usa esa vía para abrir su ventana compañera, no para modificar el visor. Véanse [Readest TTS](https://www.readest.com/docs/listen), [Readest releases](https://github.com/readest/readest/releases), [API de complementos de Calibre](https://manual.calibre-ebook.com/plugins.html) y [guía para crear complementos de Calibre](https://manual.calibre-ebook.com/creating_plugins.html).

## Requisitos

- Linux con escritorio gráfico, Python 3.10 o posterior, `python3-tk`, `xdotool`, `busctl`, `wpctl`, `pw-record` y `espeak-ng`.
- PipeWire/PulseAudio con una fuente de audio disponible.
- LM Studio u Ollama opcionales para preguntas; el control, guardado y comandos cerrados funcionan sin ningún modelo. Configura el servidor local ligado a `127.0.0.1`.
- Para transcribir: instala el extra local `.[video]`; para URLs públicas instala `.[video-online]`. Se usa [faster-whisper](https://github.com/SYSTRAN/faster-whisper) en CPU/int8; si eliges un modelo por nombre, el motor lo descarga cuando falta en su caché. También puedes seleccionar una carpeta con un modelo ya descargado. Para URL se usa [yt-dlp](https://github.com/yt-dlp/yt-dlp), que descarga audio temporalmente y lo elimina al terminar. Requiere una fuente a la que tengas acceso; VCFR no omite DRM ni controles de acceso.
- Para órdenes habladas: Vosk y el modelo acústico del idioma seleccionado, descargado aparte; instrucciones abajo.
- El lector debe exponer MPRIS y metadatos con texto suficiente para reconocer el párrafo. La vista previa muestra cuándo VCFR no logra identificarlo.

## Instalación desde el código

```bash
git clone https://github.com/brrt2143/VCFR.git
cd VCFR
./setup.sh
```

`setup.sh` crea el entorno Python, instala dependencias y prepara la configuración de ejemplo. Para iniciar:

```bash
./vcfr/iniciar.sh
```

Las dependencias de video son opcionales y se instalan dentro del entorno de VCFR:

```bash
source .venv/bin/activate
pip install -e '.[video]'          # Archivos locales
pip install -e '.[video-online]'   # Archivos locales y URLs públicas
```

En `config.json`, define `note_path` a una nota Markdown y las rutas de los modelos de voz en `speech_models`. No compartas ese archivo: puede contener rutas personales y está excluido de Git. En Preferencias eliges idioma, frase de activación, y proveedor local de texto. La escucha permanece apagada al cerrar VCFR.

### Modelo de voz en español

Descarga los modelos ligeros desde [Vosk Models](https://alphacephei.com/vosk/models) y extráelos bajo `models/`. La tabla de abajo muestra los nombres configurados para español, inglés de EE. UU., francés y portugués brasileño. Debes descargar el modelo del idioma que vas a usar; VCFR no descarga modelos en segundo plano ni envía audio a la red. Cambia de idioma desde **Preferencias** y pulsa **Aplicar**.

### LM Studio

El modelo de IA es opcional. Las órdenes, el control del lector y guardar notas no lo necesitan. Para preguntas, abre LM Studio y habilita el servidor en `http://127.0.0.1:1234`, u Ollama en `http://127.0.0.1:11434`. Elige el proveedor en Preferencias, escribe el identificador del modelo y pulsa **Probar modelo local**. Ambos servidores pueden ejecutarse localmente sin una clave externa. Mantén la dirección en localhost. El texto del libro solo se manda al servidor elegido cuando preguntas algo.

Readest puede narrar el libro con su propia función de voz; VCFR puede controlarlo a través del lector compatible. La voz de respuesta opcional del sistema es independiente. No hace falta un modelo de IA para leer, reconocer órdenes o guardar capturas. ChatGPT y Claude son servicios alojados: sin API, VCFR no tiene una integración programática directa con ellos. Usarlos mediante su interfaz web requeriría una sesión iniciada y automatización de pantalla, que es más frágil y no se ofrece como conector en esta versión.

## Demo reproducible

Abre la bóveda Obsidian incluida en `demo-vault/` y la nota `03-Notas/Don Quijote - Notas de lectura.md`. El EPUB completo está en `01-Libros/Don Quijote/`. Con Readest abierto y la narración iniciada:

```bash
./vcfr/iniciar.sh \
  --book "demo-vault/01-Libros/Don Quijote/Don Quijote - Gutenberg 2000.epub" \
  --note "demo-vault/03-Notas/Don Quijote - Notas de lectura.md"
```

En VCFR, pulsa **Detectar lector**. Si el reproductor publica el párrafo en MPRIS, aparecerá en la vista previa. Di «[tu frase], guarda este párrafo» o pulsa el botón. Guardar mantiene la lectura en su estado actual. La nota incluida contiene una captura real de la primera parte del libro guardada con la misma rutina que usa el asistente.

El texto de Don Quijote es de dominio público; el archivo de demostración procede de [Project Gutenberg, eBook 2000](https://www.gutenberg.org/ebooks/2000) e incluye sus avisos dentro del EPUB. La licencia MIT cubre el código VCFR, **no** el libro ni los términos de Project Gutenberg. Project Gutenberg indica revisar la normativa del país desde el que se redistribuye: [política de derechos](https://www.gutenberg.org/policy/permission.html) y [licencia de sus archivos](https://www.gutenberg.org/policy/license.html).

## Complemento de Calibre

Instala `VCFR-Calibre.zip` desde **Preferencias → Complementos → Cargar complemento desde archivo**, reinicia Calibre, selecciona un libro EPUB y usa **Open with VCFR** o el atajo `Ctrl+Shift+Alt+V`. Define `VCFR_COMMAND` si `vcfr` no está en `PATH`. El conector copia el EPUB a una carpeta temporal para abrirlo; no cambia ni borra el original de la biblioteca.

El ZIP está construido con `python build_calibre_plugin.py`. Se recomienda probarlo en una copia de una biblioteca antes de adoptar el atajo. No se ha probado la carga en la interfaz de Calibre en esta sesión.

## Comandos

| Orden (tras tu frase de activación) | Acción |
| --- | --- |
| inicia lectura local / salir de lectura local | Iniciar la narración de VCFR o devolver el control al lector externo |
| leer notas / omitir notas | Leer notas al encontrar la referencia o desactivarlas |
| leer notas al final del párrafo | Acumular las notas hasta el final del párrafo |
| cambiar voz de notas | Alternar el timbre secundario. En «Voces y notas…» puedes elegir un identificador concreto. |
| explícame esto / explica el último párrafo | Pausar y explicar el último párrafo terminado en la narración de VCFR |
| cancelar explicación / continúa | Cancelar la consulta o la voz de la explicación, o regresar a la lectura |
| pausa / detente | Pausar y comprobar el estado |
| continúa / reanuda / sigue leyendo | Reanudar |
| guarda este párrafo / subraya este párrafo | Guardar la captura actual en Markdown sin detener la lectura |
| guarda el párrafo anterior | Guardar el párrafo previo identificado |
| guarda y pausa | Pausar y guardar la captura actual |
| explica este párrafo / resúmelo | Consultar LM Studio |
| dame un ejemplo / conceptos clave / hazme una pregunta | Consultar LM Studio |
| siguiente frase / frase anterior | Navegar si el lector lo admite |
| más lento / más rápido / velocidad normal | Ajustar velocidad MPRIS si se admite |
| abre la nota / diagnóstico / ayuda | Abrir destino, comprobar conexiones o mostrar ayuda |
| responde por escrito / responde con voz / detén tu voz | Preferencias de voz de VCFR |
| apaga el micrófono | Detener captura de audio |
| abre notas de video | Abrir el panel de transcripción |
| transcribe video | Transcribir la fuente indicada en el panel |
| siguiente fragmento / fragmento anterior | Mover la selección de la transcripción |
| guarda este fragmento / guarda el fragmento anterior | Añadir cita con marca de tiempo a la nota configurada |
| muestra la transcripción | Mostrar el texto del fragmento seleccionado |

Con altavoces, la escucha de órdenes se suspende mientras VCFR reproduce su narración. Para dar órdenes durante la reproducción, conecta auriculares y activa **Uso auriculares: aceptar órdenes mientras VCFR habla**. También puedes pausar con el botón y hablar. Las órdenes escritas funcionan en cualquier momento.

La ventana **Transcribir video** acepta un archivo de audio/video local o una URL pública compatible con yt-dlp. El modelo procesa audio en el equipo; el modelo elegido puede ocupar espacio en disco. Si eliges una carpeta local, puedes transcribir archivos sin conexión. En enlaces web, yt-dlp obtiene audio en una carpeta temporal que se elimina al finalizar. VCFR escribe el título, texto, tiempos y una referencia limpia en la misma nota configurada en `config.json`; en YouTube la referencia abre el video en ese momento. Las órdenes de transcripción y captura usan un catálogo cerrado y no necesitan un modelo de IA conversacional. La selección en pantalla sigue disponible si no activas el micrófono.

## Privacidad y seguridad

El reconocimiento de voz, la extracción de EPUB y las notas se procesan localmente. Las consultas del lector externo usan su servidor local. La explicación contextual de la narración propia usa el proveedor y la autorización descritos arriba. VCFR no evita DRM ni modifica el archivo del libro. Las acciones automatizadas son una lista cerrada; las respuestas del modelo no ejecutan comandos. Revisa la licencia local del modelo y las condiciones del lector.

El video de demostración (`demo/VCFR-Demo.mp4`) usa escenas gráficas originales y una narración neural local en español mexicano generada con Piper. No contiene grabaciones de usuarios ni llamadas a servicios de generación remotos. El texto de la narración, el generador de escenas y el script de reconstrucción se incluyen en `demo/`.

## Créditos y proyectos relacionados

- [MoneyPrinterTurbo](https://github.com/harry0703/MoneyPrinterTurbo) se usó en modo local para preparar las escenas de la demostración. Su código está bajo MIT; VCFR no incorpora su código fuente.
- [FFmpeg](https://github.com/FFmpeg/FFmpeg) se usó para unir las escenas y codificar el MP4 final; su distribución conserva los términos de la compilación local de FFmpeg.
- [Vosk API](https://github.com/alphacep/vosk-api) permite el reconocimiento de voz local. Vosk API usa Apache-2.0; cada modelo acústico conserva su propia licencia. Consulta [los modelos y licencias](https://alphacephei.com/vosk/models).
- [Requests](https://github.com/psf/requests) es la biblioteca HTTP utilizada por VCFR, bajo Apache-2.0.
- [Pillow](https://github.com/python-pillow/Pillow) se utiliza en el guion que genera las escenas ilustradas de la demo; Pillow usa la licencia HPND.
- [Piper](https://github.com/OHF-Voice/piper1-gpl) generó localmente la narración neural del video de demostración; el motor usa GPL-3.0. El modelo de voz `es_MX-claude-high` no se redistribuye por separado; su ficha indica que el conjunto de datos usa Apache-2.0. El audio generado se incluye como parte de la demo audiovisual, no como código de VCFR.
- [Readest](https://github.com/readest/readest) y su soporte TTS son el lector de referencia. VCFR se comunica con los controles públicos del escritorio/MPRIS; no contiene código de Readest.
- El conector de [Calibre](https://github.com/kovidgoyal/calibre) utiliza sus APIs documentadas; no copia código del proyecto.
- [LM Studio](https://github.com/lmstudio-ai) y [Ollama](https://github.com/ollama/ollama) son servidores locales opcionales compatibles con el formato de API utilizado; VCFR no incluye ni redistribuye sus binarios o modelos.
- [Project Gutenberg](https://www.gutenberg.org/ebooks/2000) aporta el texto de dominio público usado en la demo reproducible; el EPUB conserva sus avisos y condiciones propios.

- [faster-whisper](https://github.com/SYSTRAN/faster-whisper) es el motor opcional de transcripción local y [yt-dlp](https://github.com/yt-dlp/yt-dlp) es el descargador opcional para URLs. Se instalan como dependencias; VCFR no copia ni redistribuye su código fuente.

Los créditos no implican que los proyectos mencionados patrocinen o respalden VCFR. Revisa sus avisos de licencia al redistribuir componentes o recursos de terceros.

## Desarrollo

```bash
python3 -m unittest vcfr/test_*.py
sh android/tools/test-command-parser.sh
python3 -m compileall -q vcfr vcfr_calibre
python build_calibre_plugin.py
```

El comando ejecuta los módulos `vcfr/test_*.py` de esta versión. La interfaz de Calibre requiere el entorno Python embebido de Calibre para su verificación real. Las dependencias opcionales de transcripción no se necesitan para ejecutar la suite.

## Licencia

El software VCFR se publica bajo [MIT](LICENSE). La obra de demostración conserva por separado los avisos y condiciones de Project Gutenberg.
