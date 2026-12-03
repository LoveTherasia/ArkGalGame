package com.arkgalgame.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WebGalPropertiesTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesRelativeDefaultFromBackendWorkingDirectory() throws Exception {
        Path project = tempDir.resolve("project");
        Path backend = project.resolve("backend");
        Path gameRoot = project.resolve("WebGAL/packages/webgal/public/game");
        Files.createDirectories(backend);
        Files.createDirectories(gameRoot.resolve("scene"));

        WebGalProperties properties = new WebGalProperties(
                "../WebGAL/packages/webgal/public/game", "", backend.toString());

        assertThat(properties.normalizedGameRoot()).isEqualTo(gameRoot.toAbsolutePath().normalize());
        assertThat(properties.normalizedStartFile())
                .isEqualTo(gameRoot.resolve("scene/start.txt").toAbsolutePath().normalize());
    }

    @Test
    void resolvesRelativeDefaultFromProjectRoot() throws Exception {
        Path project = tempDir.resolve("project");
        Path gameRoot = project.resolve("WebGAL/packages/webgal/public/game");
        Files.createDirectories(gameRoot.resolve("scene"));

        WebGalProperties properties = new WebGalProperties(
                "../WebGAL/packages/webgal/public/game", "", project.toString());

        assertThat(properties.normalizedGameRoot()).isEqualTo(gameRoot.toAbsolutePath().normalize());
    }

    @Test
    void keepsAbsolutePaths() throws Exception {
        Path gameRoot = tempDir.resolve("game");
        Files.createDirectories(gameRoot.resolve("scene"));

        WebGalProperties properties = new WebGalProperties(gameRoot.toString(), null, tempDir.toString());

        assertThat(properties.normalizedGameRoot()).isEqualTo(gameRoot.toAbsolutePath().normalize());
        assertThat(properties.normalizedStartFile())
                .isEqualTo(gameRoot.resolve("scene/start.txt").toAbsolutePath().normalize());
    }

    @Test
    void resolvesStartFileRelativeToGameRoot() throws Exception {
        Path gameRoot = tempDir.resolve("game");
        Files.createDirectories(gameRoot.resolve("scene"));
        Files.writeString(gameRoot.resolve("scene/start.txt"), "end;");

        WebGalProperties properties = new WebGalProperties(
                gameRoot.toString(), "scene/start.txt", tempDir.toString());

        assertThat(properties.normalizedStartFile())
                .isEqualTo(gameRoot.resolve("scene/start.txt").toAbsolutePath().normalize());
    }
}
