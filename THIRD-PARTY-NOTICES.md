# Avisos de materiales de terceros

## Don Quijote — Project Gutenberg eBook #2000

El EPUB de demostración `demo-vault/01-Libros/Don Quijote/Don Quijote - Gutenberg 2000.epub` fue descargado de [Project Gutenberg, eBook 2000](https://www.gutenberg.org/ebooks/2000). Conserva dentro del propio EPUB la atribución, el aviso de marca y los términos de Project Gutenberg. Esos términos son independientes de la licencia MIT del software VCFR. Antes de redistribuir el EPUB, consulta la [política de derechos de Project Gutenberg](https://www.gutenberg.org/policy/permission.html) y la [licencia de los archivos](https://www.gutenberg.org/policy/license.html), además de la normativa aplicable en tu jurisdicción.

## Vosk

El APK para Android incorpora Vosk Android 0.3.75 de Alpha Cephei y el modelo acústico español `vosk-model-small-es-0.42`. Ambos usan Apache License 2.0. La aplicación de escritorio permite instalar los modelos por separado. El catálogo de Alpha Cephei identifica la licencia de cada uno. [Licencia del motor](https://github.com/alphacep/vosk-api/blob/master/COPYING) · [Modelos y licencias](https://alphacephei.com/vosk/models).

Vosk para Android utiliza Java Native Access (JNA) 5.18.1 para cargar código nativo. El código propio de JNA se ofrece bajo Apache-2.0 o LGPL-2.1-or-later. Los componentes de terceros conservan las licencias indicadas en su aviso. [Licencia de JNA](https://github.com/java-native-access/jna/blob/master/LICENSE) · [Avisos de JNA](https://github.com/java-native-access/jna/blob/master/NOTICE).

## eSpeak NG

La voz local opcional de VCFR utiliza el programa instalado `espeak-ng`; VCFR no incluye ni redistribuye el binario. [Código y licencia](https://github.com/espeak-ng/espeak-ng).

## Piper y modelo de voz (video de demostración)

La narración del video se sintetizó localmente con [Piper](https://github.com/OHF-Voice/piper1-gpl), cuyo motor está bajo GPL-3.0 y no se incluye en VCFR. Se usó el modelo [es_MX-claude-high](https://huggingface.co/rhasspy/piper-voices/tree/main/es/es_MX/claude/high); su ficha indica español de México, calidad alta y datos de voz bajo Apache-2.0. El modelo ONNX no está incluido en el repositorio; el archivo de audio generado sí forma parte del video de demostración.

## Dependencias y herramientas de desarrollo

- [Vosk API](https://github.com/alphacep/vosk-api): Apache-2.0. Cada modelo acústico conserva sus propios términos.
- [Requests](https://github.com/psf/requests): Apache-2.0.
- [Pillow](https://github.com/python-pillow/Pillow): HPND; se usa para dibujar las escenas de la demo.
- [MoneyPrinterTurbo](https://github.com/harry0703/MoneyPrinterTurbo): MIT; se ejecutó en modo local para preparar las escenas. No se copió su código al repositorio VCFR.
- [FFmpeg](https://github.com/FFmpeg/FFmpeg): se usó para codificar y unir el video. Los términos dependen de las opciones de compilación de FFmpeg instalada; VCFR no redistribuye el ejecutable.
- [Calibre](https://github.com/kovidgoyal/calibre), [Readest](https://github.com/readest/readest), [LM Studio](https://github.com/lmstudio-ai) y [Ollama](https://github.com/ollama/ollama) son aplicaciones o integraciones opcionales; VCFR no incluye sus binarios.

## Transcripción opcional

VCFR utiliza [faster-whisper](https://github.com/SYSTRAN/faster-whisper) para procesar el audio en el equipo y [yt-dlp](https://github.com/yt-dlp/yt-dlp) para obtener el audio de enlaces compatibles. Ambos se instalan por separado mediante los extras de Python.
