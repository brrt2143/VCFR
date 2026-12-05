# Parche de Readest para la orden «subraya esta frase»

Estado: parche **local y sin publicar**. Vive en la rama
`feature/vcfr-highlight-spoken-sentence` de `../readest-grok/readest`, sobre
Readest v0.12.20 (`28aab23e`). No se hizo push a `readest/readest` y no existe
un fork del usuario verificado, así que los commits se conservan en local hasta
que Brayan decida dónde publicarlos.

| Commit | Contenido |
| --- | --- |
| `bd4c6cf` | `feat(tts)`: comando de MediaSession `com.bilingify.readest.action.HIGHLIGHT_SPOKEN_SENTENCE`, comprobación nativa del paquete `org.vcfr.android`, hook JS `useVcfrCompanion`, persistencia idempotente por CFI (`buildTTSSentenceHighlight`), socket UNIX de escritorio y pruebas `vcfr-highlight.test.ts`, `useVcfrCompanion.test.ts`. |
| `39b4280` | `fix(android)`: la variante paralela mantiene el namespace Java oficial; solo cambia `applicationId` a `com.bilingify.readest.vcfr` en tiempo de Gradle. |

El contrato completo (campos, errores, tiempos, autorización) está en
`../readest-grok/CONTRATO-READEST.md`. VCFR 0.2.3 implementa el cliente de ese
contrato: `android/app/src/main/java/org/vcfr/android/ReadestHighlightProtocol.java`.

## Compilar la variante «Readest VCFR» (instalable junto al Readest oficial)

El APK variante no sustituye la instalación ni la biblioteca del usuario: usa
almacenamiento propio y nombre visible «Readest VCFR». Desde el checkout del
parche:

```fish
set -x JAVA_HOME /var/tmp/readest-vcfr/jdk
set -x ANDROID_SDK_ROOT /var/tmp/readest-vcfr/android-sdk
set -x ANDROID_NDK_HOME /var/tmp/readest-vcfr/android-sdk/ndk/27.0.12077973
set -x READEST_ANDROID_APPLICATION_ID com.bilingify.readest.vcfr
set -x READEST_ANDROID_APP_NAME "Readest VCFR"
cd "apps/readest-app"
./node_modules/.bin/tauri android build -t aarch64 --config src-tauri/tauri.vcfr.conf.json
```

Si el usuario crea un fork verificado, publicar el parche es:

```sh
git -C "../readest-grok/readest" remote add fork <URL-del-fork>
git -C "../readest-grok/readest" push fork feature/vcfr-highlight-spoken-sentence
```

## Alcance que promete la demo

La orden **no está disponible en el Readest oficial** de la tienda: necesita el
APK variante compilado con este parche. Toda la demo y la publicación deben
decirlo; VCFR avisa en pantalla cuando Readest no responde a tiempo («¿versión
sin el parche VCFR?»).

## Prueba física de aceptación (Redmi, cuando la variante esté instalada)

1. Instalar VCFR 0.2.3: `adb -s 0273ab860404 install -r .cache/validacion-android/VCFR-0.2.3-debug.apk` (desde la raíz de esta copia; el certificado coincide con 0.2.0–0.2.2).
2. En «Readest VCFR», abrir un EPUB con la misma frase dos veces en un párrafo
   (el fixture de `ReadestHighlightContractTest` sirve de guion) y activar la
   lectura en voz alta de la **segunda** aparición.
3. En VCFR, decir «subraya esta frase» o pulsar «Subrayar frase narrada en
   Readest». Estado esperado: «Frase subrayada y guardada en Readest
   (anotación …)» con un CFI distinto al de la primera aparición.
4. Repetir la orden sobre la misma frase. Estado esperado: «La frase ya estaba
   subrayada en Readest; no se duplicó» y el mismo identificador de anotación.
5. Cerrar el libro, reabrirlo en Readest y comprobar que el subrayado sigue
   ahí una sola vez; repetir la orden debe devolver «ya estaba subrayada».

Lo ejecutado aquí: las suites JVM `ReadestHighlightProtocolTest` y
`ReadestHighlightContractTest` (contra un Readest de prueba fiel al contrato y
un EPUB de dos frases idénticas) y la compilación del APK 0.2.3. Lo que sigue
pendiente de persona y teléfono: los pasos 2 a 5.
