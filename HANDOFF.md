# Relevo de la lectura contextual

Trabaja en `feature/lectura-contextual`. El commit `9ce0ec8` contiene las dos funcionalidades de escritorio, sus pruebas y la demo. El commit `2f19582` documenta la validación del complemento real de Calibre hasta la apertura de Tk. El directorio hermano `VCFR` está en una rama de entrega programada.

Consulta [TASKS.json](TASKS.json) para elegir una comprobación pendiente y [BLOCKERS.md](BLOCKERS.md) para identificar el entorno que necesita. [PROGRESS.md](PROGRESS.md) conserva la evidencia histórica. En la reanudación del 30 de noviembre, de los seis archivos de continuidad solicitados solo existía PROGRESS.md en esta copia.

Desde GNOME, sigue [la demo](demo/lectura-contextual.md). Durante la segunda oración, pide la explicación de la primera y cancélala mientras suena. Registra qué voz oíste, si «Continuar» volvió a la palabra interrumpida y con qué dispositivo hiciste la prueba. En Calibre comprueba también la selección por clic. La acción del complemento, la integridad del EPUB transferido y su indexación ya se verificaron.

Con el entorno Android disponible, usa la versión de Gradle y del JDK que figuran en [el flujo de compilación](.github/workflows/android.yml). Desde la raíz, ejecuta `gradle --no-daemon -p android assembleDebug` y prueba el APK de esa compilación con el recorrido de [Android](android/README.md). Registra por separado la compilación y la prueba física.

El encargo original mantiene la campaña, las ramas programadas y GitHub fuera del alcance de estas comprobaciones.

La voz en español de 0.1.1 funcionó en el Redmi según el usuario. El siguiente ensayo usa el APK de la rama con el mismo certificado. Instala la actualización desde la raíz de esta copia con `adb -s 0273ab860404 install -r .cache/validacion-android/VCFR-0.2.1-debug.apk`. Si Android notifica conflicto de firma, conserva la instalación y sus datos mientras se revisa.

### Nueva funcionalidad: «subraya esta frase» para Readest
El comando ya funciona en el micrófono y lee la frase actual de Readest. Para usarlo necesita el libro abierto en VCFR y Readest en primer plano con lectura en voz alta. El APK 0.2.1 abre Readest en la posición CFI de la frase, pero no puede crear la anotación persistente en el `config.json` de Readest.

### Bloqueo: API de escritura de Readest
Readest v0.12.20 no expone ninguna API de escritura para anotaciones. La superficie externa son (1) el MediaBrowserService/MediaSession exportado, (2) deep links, (3) intents VIEW/SEND de archivos y (4) widgets. No hay intent/provider/URL de escritura. Para completar el criterio 3 (subrayado persistente en el libro de Readest) se requiere un cambio en Readest: un comando nativo o deep link que escriba la anotación en `Readest/Books/{hash}/config.json`. Esto requiere reemplazar la instalación de Readest en el teléfono (cambiar la firma o instalar APK modificado).

### Próximos pasos
1. El usuario decide si reemplaza la instalación de Readest (impacto: firma, biblioteca)
2. Si se reemplaza: preparar y probar el cambio en una rama local de Readest, compilar, verificar
3. Si no: el subrayado se deja en la copia de VCFR y Readest solo navega a la posición
4. Reanudar la prueba física en el Redmi con el APK 0.2.1

Sigue el [recorrido de subrayado y explicación](demo/lectura-contextual.md). Selecciona una frase, subráyala, verifica la nota Markdown y abre el EPUB anotado exportado en tu lector. La explicación se solicita al confirmar la frase y el destino. El recorrido incluye un servidor local de demostración. Quedan pendientes la prueba en el teléfono con su proveedor de documentos y la explicación con una cuenta real. La [guía Android](android/README.md) conserva las indicaciones para reutilizar el reconocimiento en MarginOCR.
