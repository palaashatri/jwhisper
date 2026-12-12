package com.jwhisper.ui;

import com.jwhisper.export.OutputFormat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/** File naming and collision-safe writing for saved transcripts. */
final class TranscriptFiles {
    private TranscriptFiles() {
    }

    static String stem(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static Path withExtension(Path path, OutputFormat format) {
        String name = path.getFileName().toString();
        String suffix = "." + format.extension();
        return name.toLowerCase(Locale.ROOT).endsWith(suffix) ? path : path.resolveSibling(name + suffix);
    }

    /** Writes {@code <stem>.<ext>}, or {@code <stem>-2.<ext>} and so on, never replacing a file. */
    static Path writeNew(Path directory, String stem, OutputFormat format, String content) throws IOException {
        for (int suffix = 1; ; suffix++) {
            String name = stem + (suffix == 1 ? "" : "-" + suffix) + "." + format.extension();
            Path candidate = directory.resolve(name).toAbsolutePath().normalize();
            if (Files.exists(candidate)) {
                continue;
            }
            try {
                return Files.writeString(candidate, content, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } catch (FileAlreadyExistsException ignored) {
                // Created between the check and the write: try the next name.
            }
        }
    }
}
