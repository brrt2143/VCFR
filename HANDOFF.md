# Relevo de la lectura contextual

Trabaja en `feature/lectura-contextual`. El commit `9ce0ec8` contiene las dos funcionalidades de escritorio, sus pruebas y la demo. El commit `2f19582` documenta la validación del complemento real de Calibre hasta la apertura de Tk. El directorio hermano `VCFR` está en una rama de entrega programada.

Consulta [TASKS.json](TASKS.json) para elegir una comprobación pendiente y [BLOCKERS.md](BLOCKERS.md) para identificar el entorno que necesita. [PROGRESS.md](PROGRESS.md) conserva la evidencia histórica. En la reanudación del 30 de noviembre, de los seis archivos de continuidad solicitados solo existía PROGRESS.md en esta copia.

Desde GNOME, sigue [la demo](demo/lectura-contextual.md). Durante la segunda oración, pide la explicación de la primera y cancélala mientras suena. Registra qué voz oíste, si «Continuar» volvió a la palabra interrumpida y con qué dispositivo hiciste la prueba. En Calibre comprueba también la selección por clic. La acción del complemento, la integridad del EPUB transferido y su indexación ya se verificaron.

Con el entorno Android disponible, usa la versión de Gradle y del JDK que figuran en [el flujo de compilación](.github/workflows/android.yml). Desde la raíz, ejecuta `gradle --no-daemon -p android assembleDebug` y prueba el APK de esa compilación con el recorrido de [Android](android/README.md). Registra por separado la compilación y la prueba física.

El encargo original mantiene la campaña, las ramas programadas y GitHub fuera del alcance de estas comprobaciones.

La compilación ya pasó. El APK de depuración está en `.cache/validacion-android/VCFR-0.1.0-debug.apk`. Para la tarea teléfono, desde esta copia de trabajo ejecuta `adb devices -l`. Con el teléfono autorizado, ejecuta `adb install -r .cache/validacion-android/VCFR-0.1.0-debug.apk`. Si ya existe una versión con otra firma, detente antes de eliminarla para conservar sus datos. Registra el resultado de compartir texto, guardar la nota y emitir una orden contextual.
