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
