package com.jwhisper.audio;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Finds the ffmpeg executable. Desktop launchers (Finder in particular) start apps with a minimal
 * PATH, so the usual package manager locations are checked after PATH.
 */
public final class FfmpegLocator {
    private final Map<String, String> environment;
    private final Path home;
    private final String osName;
    private final List<Path> wellKnown;

    public FfmpegLocator() {
        this(System.getenv(), Path.of(System.getProperty("user.home")), System.getProperty("os.name", ""), null);
    }

    FfmpegLocator(Map<String, String> environment, Path home, String osName, List<Path> wellKnown) {
        this.environment = environment;
        this.home = home;
        this.osName = osName.toLowerCase(Locale.ROOT);
        this.wellKnown = wellKnown != null ? wellKnown : defaultDirectories();
    }

    /** Override, then the user's saved choice, then PATH, then well-known directories. */
    public Optional<Path> find() {
        String override = System.getProperty("jwhisper.ffmpeg", environment.get("JWHISPER_FFMPEG"));
        if (override != null && !override.isBlank()) {
            return Optional.of(Path.of(override.trim()));
        }
        Optional<Path> saved = saved().filter(FfmpegLocator::isUsable);
        if (saved.isPresent()) {
            return saved;
        }
        List<Path> directories = new ArrayList<>();
        String path = environment.getOrDefault("PATH", environment.getOrDefault("Path", ""));
        for (String entry : path.split(Pattern.quote(File.pathSeparator))) {
            if (!entry.isBlank()) {
                directories.add(Path.of(entry));
            }
        }
        directories.addAll(wellKnown);
        String executable = windows() ? "ffmpeg.exe" : "ffmpeg";
        return directories.stream().map(dir -> dir.resolve(executable)).filter(FfmpegLocator::isUsable).findFirst();
    }

    /** The command to launch: the located file, or the bare name so the OS error is still meaningful. */
    public String command() {
        return find().map(Path::toString).orElse("ffmpeg");
    }

    public void save(Path executable) throws IOException {
        Files.createDirectories(preferenceFile().getParent());
        Files.writeString(preferenceFile(), executable.toAbsolutePath().toString());
    }

    private Optional<Path> saved() {
        try {
            if (!Files.isRegularFile(preferenceFile())) {
                return Optional.empty();
            }
            String value = Files.readString(preferenceFile()).trim();
            return value.isEmpty() ? Optional.empty() : Optional.of(Path.of(value));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private Path preferenceFile() {
        return home.resolve(".jwhisper").resolve("ffmpeg.path");
    }

    private static boolean isUsable(Path candidate) {
        return Files.isRegularFile(candidate) && Files.isExecutable(candidate);
    }

    private boolean windows() {
        return osName.startsWith("windows");
    }

    private List<Path> defaultDirectories() {
        if (!windows()) {
            return List.of(Path.of("/opt/homebrew/bin"), Path.of("/usr/local/bin"), Path.of("/opt/local/bin"),
                    Path.of("/usr/bin"), Path.of("/snap/bin"));
        }
        List<Path> directories = new ArrayList<>();
        directories.add(Path.of("C:\\ffmpeg\\bin"));
        directories.add(home.resolve("scoop").resolve("shims"));
        String local = environment.get("LOCALAPPDATA");
        if (local != null) {
            directories.add(Path.of(local, "Microsoft", "WinGet", "Links"));
        }
        String programData = environment.get("ProgramData");
        if (programData != null) {
            directories.add(Path.of(programData, "chocolatey", "bin"));
        }
        return directories;
    }
}
