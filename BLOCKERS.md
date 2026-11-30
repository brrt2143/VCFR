# Impedimentos de validación

| Comprobación | Evidencia de esta sesión | Condición para retomarla |
| --- | --- | --- |
| Ventana de Tk, Readest y selección por clic en Calibre | `xdpyinfo` no pudo abrir `:0`. | Sesión GNOME con pantalla y acceso al lector. |
| Audición y órdenes habladas | `pactl info` no pudo conectar y el entorno no expuso `/dev/snd`. | Micrófono y salidas físicas accesibles, con una persona que compruebe la diferencia de voces. |
| Ensayo en Android | Sin conexión a ADB en el puerto local 5037 ni bus USB visible. | Teléfono o transporte ADB autorizado y APK de la rama. |
| Cuenta OpenRouter | La variable `OPENROUTER_API_KEY` está ausente en este proceso. | Un modelo accesible en la cuenta y autorización de un párrafo sintético a ese destino. |
| API real de Hermes | El backend local LFM2.5 arrancó. El gateway oficial salió con código 1 al crear su socket de control Unix (`EPERM`), antes de ofrecer la API HTTP. | Ejecutar `hermes gateway` en una sesión con sockets Unix y el servidor API habilitado. `hermes serve` expone otro protocolo. |
| Compilación APK | Gradle 8.7 y JDK 17 verificados. AGP 8.6.1 necesita `platforms;android-35` y `build-tools;34.0.0`; Gradle informó que falta aceptar la licencia. | Revisar la licencia en la terminal interactiva. Tras instalar los componentes, repetir la compilación y verificar la firma. |
