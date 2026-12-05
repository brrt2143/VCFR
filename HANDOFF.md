# Relevo de la lectura contextual

Trabaja en `feature/lectura-contextual`. El commit `9ce0ec8` contiene las dos funcionalidades de escritorio, sus pruebas y la demo. El commit `2f19582` documenta la validación del complemento real de Calibre hasta la apertura de Tk. El directorio hermano `VCFR` está en una rama de entrega programada.

Consulta [TASKS.json](TASKS.json) para elegir una comprobación pendiente y [BLOCKERS.md](BLOCKERS.md) para identificar el entorno que necesita. [PROGRESS.md](PROGRESS.md) conserva la evidencia histórica. En la reanudación del 30 de noviembre, de los seis archivos de continuidad solicitados solo existía PROGRESS.md en esta copia.

Desde GNOME, sigue [la demo](demo/lectura-contextual.md). Durante la segunda oración, pide la explicación de la primera y cancélala mientras suena. Registra qué voz oíste, si «Continuar» volvió a la palabra interrumpida y con qué dispositivo hiciste la prueba. En Calibre comprueba también la selección por clic. La acción del complemento, la integridad del EPUB transferido y su indexación ya se verificaron.

Con el entorno Android disponible, usa la versión de Gradle y del JDK que figuran en [el flujo de compilación](.github/workflows/android.yml). Desde la raíz, ejecuta `gradle --no-daemon -p android assembleDebug` y prueba el APK de esa compilación con el recorrido de [Android](android/README.md). Registra por separado la compilación y la prueba física.

El encargo original mantiene la campaña, las ramas programadas y GitHub fuera del alcance de estas comprobaciones.

La voz en español de 0.1.1 funcionó en el Redmi según el usuario. El siguiente ensayo usa el APK de la rama con el mismo certificado. Instala la actualización desde la raíz de esta copia con `adb -s 0273ab860404 install -r .cache/validacion-android/VCFR-0.2.2-debug.apk`. Si Android notifica conflicto de firma, conserva la instalación y sus datos mientras se revisa.

### Cambios en 0.2.2

Se corrigieron cuatro regresiones de 0.2.1:

1. `onStop()` ya no apaga la escucha cuando Readest vuelve al primer plano (se mantiene hasta `onDestroy()`).
2. `openReadestAtCfi()` usa `readest://book/{hash}/?cfi=...` con el hash real del libro cargado.
3. `reader.highlight()` solo se llama tras búsqueda satisfactoria; si falla, se respeta la selección previa de VCFR.
4. `selectedSession` se comprueba por null antes de acceder a sus campos.

Se añadió `HighlightSentenceEdgeCaseTest.java` con 4 pruebas que verifican que una orden sin sesión, sin ubicación confirmada o con frase ambigua termina sin modificar el EPUB ni el Markdown.

### Bloqueo: API de escritura de Readest

Readest v0.12.20 no expone API de escritura para anotaciones. El flujo `subraya esta frase` puede detectar la frase (MediaMetadata.title) y abrir el libro en la posición CFI, pero no crear la anotación persistente en `Readest/Books/{hash}/config.json`.

Parche preparado en rama `feat/vcfr-annotation-api` de `readest-src` en `.cache/readest-analisis`, con comando nativo para escribir la anotación. Se requiere una instalación de prueba separada; la de usuario se conserva sin migrar.

### Cambios en 0.2.3 · la orden sigue el contrato VCFR → Readest

El parche real ya no es `feat/vcfr-annotation-api`: existe el contrato
`../readest-grok/CONTRATO-READEST.md` con su implementación en
`feature/vcfr-highlight-spoken-sentence` (commits `bd4c6cf` y `39b4280`,
locales, sin push a `readest/readest`). Con esa base, la orden
«subraya esta frase» ya no busca el texto del título multimedia ni abre un deep
link: VCFR envía `com.bilingify.readest.action.HIGHLIGHT_SPOKEN_SENTENCE` por la
sesión multimedia y Readest resuelve la frase narrada (`getSpokenSentence()`),
la persiste idempotente por CFI y responde con `annotation_id`, `book_hash`,
`cfi`, `text` y `source`. Detalles y prueba física de aceptación en
[PARCHE-READEST.md](PARCHE-READEST.md). El cliente del contrato es
`ReadestHighlightProtocol.java`, probado por `ReadestHighlightProtocolTest` y
`ReadestHighlightContractTest` (dos frases idénticas con CFI distinto, subrayado
único al repetir, persistencia al reabrir). La instalación en el Redmi la hace
el usuario: `adb -s 0273ab860404 install -r .cache/validacion-android/VCFR-0.2.3-debug.apk`.
Sin la variante «Readest VCFR» compilada del parche, la orden termina en el
aviso de tiempo agotado: es el resultado esperable frente al Readest oficial.

### Próximos pasos

1. Compilar la variante «Readest VCFR» del parche local (instrucciones en PARCHE-READEST.md) e instalarla junto al Readest oficial.
2. Instalar VCFR 0.2.3 en el Redmi y ejecutar la prueba física de aceptación.
3. Decidir con Brayan si el parche se publica en un fork verificado; hasta entonces los commits siguen locales.
4. Con la prueba física en verde, publicar la entrega preparada (texto y MP4 listos en `campana-vcfr/`).

Sigue el [recorrido de subrayado y explicación](demo/lectura-contextual.md). Selecciona una frase, subráyala, verifica la nota Markdown y abre el EPUB anotado exportado en tu lector. La explicación se solicita al confirmar la frase y el destino. El recorrido incluye un servidor local de demostración. Quedan pendientes la prueba en el teléfono con su proveedor de documentos y la explicación con una cuenta real. La [guía Android](android/README.md) conserva las indicaciones para reutilizar el reconocimiento en MarginOCR.
