# Impedimentos de validación

| Comprobación | Evidencia de esta sesión | Condición para retomarla |
| --- | --- | --- |
| Ventana de Tk, Readest y selección por clic en Calibre | `xdpyinfo` no pudo abrir `:0`. | Sesión GNOME con pantalla y acceso al lector. |
| Audición y órdenes habladas | `pactl info` no pudo conectar y el entorno no expuso `/dev/snd`. | Micrófono y salidas físicas accesibles, con una persona que compruebe la diferencia de voces. |
| Ensayo en Android | La terminal de GNOME ya enumera el Redmi con «no permissions». La regla instalada reconoce 2717:ff48 y asigna el grupo adbusers; brian no figura en ese grupo. | Teléfono visible y autorizado para ADB, o instalación manual del APK en el dispositivo. |
| Cuenta OpenRouter | La variable `OPENROUTER_API_KEY` está ausente en este proceso. | Un modelo accesible en la cuenta y autorización de un párrafo sintético a ese destino. |
| API real de Hermes | El backend local LFM2.5 arrancó. El gateway oficial salió con código 1 al crear su socket de control Unix (`EPERM`), antes de ofrecer la API HTTP. | Ejecutar `hermes gateway` en una sesión con sockets Unix y el servidor API habilitado. `hermes serve` expone otro protocolo. |
