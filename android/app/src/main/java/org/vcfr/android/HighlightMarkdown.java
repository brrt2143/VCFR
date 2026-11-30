package org.vcfr.android;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.IOException;
import java.nio.channels.FileChannel;

/** Use the capture writer's serial executor for access to the same SAF document. */
final class HighlightMarkdown {
    private HighlightMarkdown() { }

    static synchronized void export(ContentResolver resolver, Uri noteUri, String anchorId,
            String source, String sentence) throws IOException {
        if (noteUri == null) throw new IOException("Elige la nota Markdown de destino.");
        // A seekable read/write descriptor preserves existing contents. Unsupported providers
        // fail before any write; retrying with a truncating write mode could erase the note.
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(noteUri, "rw")) {
            if (file == null) throw new IOException("El proveedor no abrió la nota Markdown.");
            HighlightNoteBlock.Append append;
            try (ParcelFileDescriptor.AutoCloseInputStream input = new ParcelFileDescriptor.AutoCloseInputStream(
                    ParcelFileDescriptor.dup(file.getFileDescriptor()))) {
                input.getChannel().position(0);
                append = HighlightNoteBlock.plan(input, anchorId, source, sentence);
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
