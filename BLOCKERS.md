# Impedimentos de validación

| Comprobación | Evidencia de esta sesión | Condición para retomarla |
| --- | --- | --- |
| Ventana de Tk, Readest y selección por clic en Calibre | `xdpyinfo` no pudo abrir `:0`. | Sesión GNOME con pantalla y acceso al lector. |
| Audición y órdenes habladas | `pactl info` no pudo conectar y el entorno no expuso `/dev/snd`. | Micrófono y salidas físicas accesibles, con una persona que compruebe la diferencia de voces. |
|| Ensayo en Android | El usuario confirmó que 0.1.1 funciona en el Redmi. El APK 0.2.0 se verificó en el equipo. ADB de esta sesión no enumeró el teléfono. | Actualizar con 0.2.0 y comprobar el EPUB anotado, el Markdown en la bóveda y la confirmación de envío de la frase. |
|| Cuenta OpenRouter | La variable `OPENROUTER_API_KEY` está ausente en este proceso. | Un modelo accesible en la cuenta y autorización de un párrafo sintético a ese destino. |
|| API real de Hermes | El backend local LFM2.5 arrancó. El gateway oficial salió con código 1 al crear su socket de control Unix (`EPERM`), antes de ofrecer la API HTTP. | Ejecutar `hermes gateway` en una sesión con sockets Unix y el servidor API habilitado. `hermes serve` expone otro protocolo. |
|| Validación física Readest | El Redmi (`0273ab860404`) está conectado y autorizado, con VCFR 0.2.0 y Readest oficial sin parche. La orden usa el contrato con `HIGHLIGHT_SPOKEN_SENTENCE`; el Readest oficial no responde a ese comando. | Instalar VCFR 0.2.3 (comando en PARCHE-READEST.md) y compilar+instalar la variante «Readest VCFR» del parche local; no migrar la biblioteca del usuario. |
|| Demo Readest en pantalla | El recorrido de contrato está probado en JVM (dos frases idénticas, CFI distinto, subrayado único, persistencia al reabrir) y el APK 0.2.3 está compilado. La narración real y la voz en el Redmi requieren persona delante del teléfono. | Ejecutar la prueba física de aceptación de PARCHE-READEST.md con la variante Readest VCFR y dos frases idénticas en posiciones distintas. |
