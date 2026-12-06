package org.vcfr.android;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;

/** Use the capture writer's serial executor for access to the same SAF document. */
final class HighlightMarkdown {
    private HighlightMarkdown() { }

    static synchronized void export(ContentResolver resolver, Uri noteUri, String anchorId,
            String source, String sentence) throws IOException {
        append(resolver, noteUri, input -> HighlightNoteBlock.plan(input, anchorId, source, sentence));
    }

    static synchronized void exportCapture(ContentResolver resolver, Uri noteUri, String id,
            String timestamp, String source, String body) throws IOException {
        append(resolver, noteUri, input -> HighlightNoteBlock.planCapture(input, id, timestamp, source, body));
    }

    private interface Planner {
        HighlightNoteBlock.Append plan(InputStream input) throws IOException;
    }

    private static void append(ContentResolver resolver, Uri noteUri, Planner planner) throws IOException {
        if (noteUri == null) throw new IOException("Elige la nota Markdown de destino.");
        long previousSize;
        // Some providers create a missing file when opening "rw". Confirm the selected
        // document still exists before taking a writable descriptor.
        try (ParcelFileDescriptor probe = resolver.openFileDescriptor(noteUri, "r")) {
            if (probe == null) throw new IOException("La nota Markdown ya no está disponible.");
            previousSize = probe.getStatSize();
            if (previousSize < 0) throw new IOException("El proveedor no permite acceder a la nota como archivo.");
        }
        // A seekable read/write descriptor preserves existing contents. Unsupported providers
        // fail before any write; retrying with a truncating write mode could erase the note.
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(noteUri, "rw")) {
            if (file == null) throw new IOException("El proveedor no abrió la nota Markdown.");
            HighlightNoteBlock.Append append;
            try (ParcelFileDescriptor.AutoCloseInputStream input = new ParcelFileDescriptor.AutoCloseInputStream(
                    ParcelFileDescriptor.dup(file.getFileDescriptor()))) {
                input.getChannel().position(0);
                append = planner.plan(input);
            }
            if (append.originalSize < previousSize) {
                throw new IOException("La nota se redujo durante el guardado. Revísala antes de reintentar.");
            }
            if (append.offset == append.block.length) return;
            try (ParcelFileDescriptor.AutoCloseOutputStream output = new ParcelFileDescriptor.AutoCloseOutputStream(
                    ParcelFileDescriptor.dup(file.getFileDescriptor()))) {
                FileChannel channel = output.getChannel();
                if (channel.size() != append.originalSize) {
                    throw new IOException("La nota cambió mientras se preparaba el subrayado. Reintenta la exportación.");
                }
                channel.position(append.originalSize);
                output.write(append.block, append.offset, append.block.length - append.offset);
                channel.force(false);
            }
        }
    }
}
