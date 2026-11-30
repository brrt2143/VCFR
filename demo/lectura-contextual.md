# Demostración de lectura contextual

El EPUB de prueba contiene dos párrafos sobre una observación de aves. La primera oración lleva una nota después de «mirlo». El enlace apunta a otro archivo del EPUB y la nota contiene un enlace de vuelta. Todo el material se genera en el equipo.

## Repetir la integración sin dispositivos

Ejecuta la prueba desde la raíz del proyecto con Python y Tkinter instalados.

```sh
python3 -m unittest -v vcfr.test_context_demo
```

La prueba genera el EPUB, extrae sus párrafos y referencias y ejecuta una sesión de lectura. Durante el segundo párrafo solicita una explicación. Un servidor HTTP de prueba en `127.0.0.1` recibe exactamente «Al amanecer cantó un mirlo junto al río.» como único mensaje del usuario. Devuelve una frase fija para comprobar el recorrido completo sin descargar un modelo.

La prueba controla los eventos de la salida de voz. Comprueba qué texto se envía a cada voz, que la explicación mantiene el libro en pausa y que «Continuar» reanuda la misma reproducción del segundo párrafo. La distinción acústica de voces y el comportamiento del micrófono se comprueban con el siguiente recorrido.

## Probar con audio en el escritorio

Se necesitan VCFR instalado, eSpeak NG, mpv, una sesión gráfica y salida de audio. Con las dependencias instaladas, el recorrido funciona sin Internet. Activa el micrófono solo para la parte hablada; las mismas órdenes se pueden introducir en el campo de texto.

1. En una terminal situada en la raíz del proyecto, inicia el servidor de prueba. Deja esa terminal abierta y copia la URL que imprime, incluido el puerto.

   ```sh
   python3 demo/context_server.py
   ```

2. En otra terminal, también en la raíz del proyecto, crea un directorio temporal e inicia VCFR con el libro generado. Estos comandos son para fish. Si ya tienes abierta otra instancia, ciérrala primero.

   ```fish
   set ensayo (mktemp -d)
   python3 demo/make_context_epub.py "$ensayo/cuaderno.epub"
   and env VCFR_CONFIG="$ensayo/config.json" python3 -m vcfr.app --book "$ensayo/cuaderno.epub"
   ```

3. Abre **Voces y notas…** y elige `es` para el texto y `es+f3` para las notas. En el proveedor, elige `lmstudio`, pega la URL del paso 1 y escribe `demo-contextual` como modelo. Guarda las preferencias. El servidor de prueba usa el mismo formato de chat que el proveedor local y devuelve la misma frase en todas las consultas.
4. Elige un modo y pulsa **Leer con VCFR**. Para comenzar el libro de nuevo, pulsa **Volver al lector externo** al terminar y después **Leer con VCFR**. Haz la prueba con otros lectores en pausa.

   | Orden | Qué se debe oír en el primer párrafo |
   | --- | --- |
   | Omitir notas | La voz principal lee la oración completa. |
   | Leer notas | Después de «mirlo», la segunda voz dice «El mirlo es un ave de canto melodioso.» y la principal continúa con «junto al río». |
   | Leer notas al final del párrafo | La voz principal llega a «junto al río» y después se oye la nota una vez. |

5. Durante «La observadora anotó la hora…», pulsa **Explicar último párrafo**. Escucha la respuesta de prueba con la voz secundaria. Pulsa **Continuar** y comprueba si el libro sigue en la parte interrumpida. La prueba automatizada comprueba el texto exacto de la petición, incluso cuando el cambio de párrafo es demasiado rápido para pulsar el botón a tiempo.
6. Para usar la voz, instala el modelo Vosk de español configurado en VCFR, conecta auriculares, marca **Uso auriculares: aceptar órdenes mientras VCFR habla**, activa **Activar escucha local** y di «VCFR, leer notas», «VCFR, omitir notas», «VCFR, cambiar voz de notas» y «VCFR, explícame esto». Si configuraste otra frase de activación, úsala en lugar de «VCFR». Comprueba que el comando hablado produce la misma respuesta que el escrito y que ambas voces son distinguibles con tu salida de audio. Cierra el servidor con Ctrl+C al terminar.

## Probar una explicación generada por un modelo

En **Voces y notas…**, elige LM Studio u Ollama con un modelo ya descargado, introduce la URL de su servidor local y el nombre real del modelo. Selecciona el idioma y la profundidad, reinicia la lectura y repite el paso 5. La respuesta variará con el texto y el modelo. Comprueba que explica el canto del mirlo y respeta el idioma solicitado. Mientras se genera o se lee, prueba **Cancelar explicación** y después **Continuar**.

Para ensayar la confirmación de envío, selecciona `compatible` con la misma URL de bucle local del servidor de prueba y el modelo `demo-contextual`. Solicita otra explicación, coteja el destino y el párrafo en pantalla y pulsa **Cancelar**. El libro debe permanecer en pausa. La prueba con una cuenta real de un proveedor externo requiere autorización para ese envío.
