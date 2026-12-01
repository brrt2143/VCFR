# Impedimentos de validación

| Comprobación | Evidencia de esta sesión | Condición para retomarla |
| --- | --- | --- |
| Ventana de Tk, Readest y selección por clic en Calibre | `xdpyinfo` no pudo abrir `:0`. | Sesión GNOME con pantalla y acceso al lector. |
| Audición y órdenes habladas | `pactl info` no pudo conectar y el entorno no expuso `/dev/snd`. | Micrófono y salidas físicas accesibles, con una persona que compruebe la diferencia de voces. |
|| Ensayo en Android | El usuario confirmó que 0.1.1 funciona en el Redmi. El APK 0.2.0 se verificó en el equipo. ADB de esta sesión no enumeró el teléfono. | Actualizar con 0.2.0 y comprobar el EPUB anotado, el Markdown en la bóveda y la confirmación de envío de la frase. |
|| Cuenta OpenRouter | La variable `OPENROUTER_API_KEY` está ausente en este proceso. | Un modelo accesible en la cuenta y autorización de un párrafo sintético a ese destino. |
|| API real de Hermes | El backend local LFM2.5 arrancó. El gateway oficial salió con código 1 al crear su socket de control Unix (`EPERM`), antes de ofrecer la API HTTP. | Ejecutar `hermes gateway` en una sesión con sockets Unix y el servidor API habilitado. `hermes serve` expone otro protocolo. |
|| Validación física Readest | El usuario acordó conservar su Readest instalado y su biblioteca sin migrar. El flujo `subraya esta frase` no puede escribir en `Readest/Books/{hash}/config.json` sin un APK modificado. | Instalar un APK de pruebas de Readest modificado (rama `feat/vcfr-annotation-api`) y usar una biblioteca de prueba; no migrar el usuario. |
|| Demo Readest en pantalla | Se comple el flujo de detección de frase y navegación CFI, pero la validación física (Readest en pantalla, narración de la 2a frase idéntica, subrayado visible y persistencia tras reabrir) requiere el teléfono y el APK modificado. | Ejecutar la prueba de aceptación con dos frases idénticas en posiciones distintas. |
