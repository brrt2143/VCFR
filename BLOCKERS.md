# Impedimentos de validación

| Comprobación | Evidencia de esta sesión | Condición para retomarla |
| --- | --- | --- |
| Ventana de Tk, Readest y selección por clic en Calibre | `xdpyinfo` no pudo abrir `:0`. | Sesión GNOME con pantalla y acceso al lector. |
| Audición y órdenes habladas | `pactl info` no pudo conectar y el entorno no expuso `/dev/snd`. | Micrófono y salidas físicas accesibles, con una persona que compruebe la diferencia de voces. |
| Ensayo en Android | El usuario confirmó los controles táctiles en el Redmi y comunicó que la versión inicial no reconocía órdenes. | Instalar el APK corregido y probar «ayuda», una orden contextual y una captura en el teléfono. |
| Cuenta OpenRouter | La variable `OPENROUTER_API_KEY` está ausente en este proceso. | Un modelo accesible en la cuenta y autorización de un párrafo sintético a ese destino. |
| API real de Hermes | El backend local LFM2.5 arrancó. El gateway oficial salió con código 1 al crear su socket de control Unix (`EPERM`), antes de ofrecer la API HTTP. | Ejecutar `hermes gateway` en una sesión con sockets Unix y el servidor API habilitado. `hermes serve` expone otro protocolo. |
