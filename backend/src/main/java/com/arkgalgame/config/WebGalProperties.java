package com.arkgalgame.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * WebGAL path configuration.
 *
 * <p>The raw properties are deliberately bound as {@link String}, not {@link Path}.
 * Spring's Path conversion normalizes a leading {@code ../} on Windows to {@code null}
 * (for example {@code /../WebGAL/...}), which makes the whole application context fail
 * before this class can apply its defaults. Resolving the strings here keeps relative
 * defaults usable from both the project root and the {@code backend/} directory.</p>
 */
@ConfigurationProperties(prefix = "app.webgal")
public record WebGalProperties(String gameRoot, String startFile, String baseDir) {

    private static final String DEFAULT_GAME_ROOT = "../WebGAL/packages/webgal/public/game";

    public WebGalProperties {
        if (gameRoot == null || gameRoot.isBlank()) {
            gameRoot = DEFAULT_GAME_ROOT;
        }
        if (baseDir == null || baseDir.isBlank()) {
            baseDir = ".";
        }
        if (startFile == null) {
            startFile = "";
        }
    }

    public Path normalizedGameRoot() {
        return resolveFromBase(gameRoot);
    }

    public Path normalizedStartFile() {
        Path root = normalizedGameRoot();
        if (startFile == null || startFile.isBlank()) {
            return root.resolve("scene/start.txt").normalize();
        }

        Path configured = pathOf(startFile);
        if (!configured.isAbsolute() && !configured.startsWith("..")) {
            // A value such as "scene/start.txt" is naturally relative to the game root.
            Path relativeToRoot = root.resolve(configured).normalize();
            if (Files.exists(relativeToRoot)) {
                return relativeToRoot;
            }
        }
        return resolveFromBase(startFile);
    }

    private Path resolveFromBase(String configured) {
        Path raw = pathOf(configured);
        if (raw.isAbsolute()) {
            return raw.normalize();
        }

        Path base = pathOf(baseDir).toAbsolutePath().normalize();
        List<Path> candidates = new ArrayList<>();
        candidates.add(base.resolve(raw).normalize());

        // If the application is started from the project root, strip leading ".."
        // segments and try the same relative path under the current directory.
        Path stripped = stripLeadingParents(raw);
        if (!stripped.equals(raw)) {
            candidates.add(base.resolve(stripped).normalize());
        }

        // Also handle a working directory one level above the project root.
        Path parent = base.getParent();
        if (parent != null) {
            candidates.add(parent.resolve(raw).normalize());
        }

        return candidates.stream()
                .filter(Files::exists)
                .findFirst()
                .orElse(candidates.get(0));
    }

    private Path stripLeadingParents(Path path) {
        Path result = path;
        while (result.getNameCount() > 1 && "..".equals(result.getName(0).toString())) {
            result = result.subpath(1, result.getNameCount());
        }
        return result;
    }

    private Path pathOf(String value) {
        try {
            return Path.of(value);
        } catch (InvalidPathException exception) {
            throw new IllegalStateException("Invalid WebGAL path: " + value, exception);
        }
    }
}
