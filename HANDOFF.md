# Relevo de la lectura contextual

Trabaja en `feature/lectura-contextual`. El commit `9ce0ec8` contiene las dos funcionalidades de escritorio, sus pruebas y la demo. El commit `2f19582` documenta la validación del complemento real de Calibre hasta la apertura de Tk. El directorio hermano `VCFR` está en una rama de entrega programada.

Consulta [TASKS.json](TASKS.json) para elegir una comprobación pendiente y [BLOCKERS.md](BLOCKERS.md) para identificar el entorno que necesita. [PROGRESS.md](PROGRESS.md) conserva la evidencia histórica. En la reanudación del 30 de noviembre, de los seis archivos de continuidad solicitados solo existía PROGRESS.md en esta copia.

Desde GNOME, sigue [la demo](demo/lectura-contextual.md). Durante la segunda oración, pide la explicación de la primera y cancélala mientras suena. Registra qué voz oíste, si «Continuar» volvió a la palabra interrumpida y con qué dispositivo hiciste la prueba. En Calibre comprueba también la selección por clic. La acción del complemento, la integridad del EPUB transferido y su indexación ya se verificaron.

Con el entorno Android disponible, usa la versión de Gradle y del JDK que figuran en [el flujo de compilación](.github/workflows/android.yml). Desde la raíz, ejecuta `gradle --no-daemon -p android assembleDebug` y prueba el APK de esa compilación con el recorrido de [Android](android/README.md). Registra por separado la compilación y la prueba física.

El encargo original mantiene la campaña, las ramas programadas y GitHub fuera del alcance de estas comprobaciones.

El Redmi ya abrió la versión inicial. El usuario confirmó los controles táctiles y observó que ninguna orden de voz funcionaba. La corrección Android 0.1.1 incorpora Vosk y el modelo español en el APK. Desde esta copia instala la actualización sobre la anterior con `adb -s 0273ab860404 install -r .cache/validacion-android/VCFR-0.1.1-debug.apk`. Si Android indica una incompatibilidad de firma, conserva la instalación y sus datos mientras se comprueba el certificado.

En el Redmi selecciona **Español (incluido en VCFR)**, activa el micrófono, espera **Escuchando en español** y di **«ayuda»**. La aparición de la lista de órdenes comprueba la escucha sin depender del acceso a sesiones multimedia. Continúa con el [recorrido de voz, dictado y captura](android/README.md#comprobar-la-voz-en-un-teléfono). Anota por separado el resultado físico y el mensaje exacto de cualquier fallo.

La guía Android también identifica qué partes puede reutilizar MarginOCR. La prueba acústica opcional está en `android/tools/test-spanish-speech.py`.
