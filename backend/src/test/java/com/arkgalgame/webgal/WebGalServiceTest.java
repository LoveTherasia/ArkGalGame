package com.arkgalgame.webgal;

import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.config.WebGalProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebGalServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void writesAndReadsScriptInsideGameRoot() throws Exception {
        WebGalService service = serviceFor(tempDir, tempDir.resolve("scene/start.txt"));

        Path written = service.writeScript("setVar:score=0;\nend;");

        assertThat(Files.readString(written)).contains("end;");
        assertThat(service.readScript().content()).contains("setVar:score");
    }

    @Test
    void rejectsStartFileOutsideGameRoot() {
        WebGalService service = serviceFor(tempDir.resolve("game"), tempDir.resolve("outside/start.txt"));

        assertThatThrownBy(() -> service.writeScript("end;"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("WebGAL");
    }

    @Test
    void validatesFigureAgainstManifest() {
        WebGalService service = serviceFor(tempDir, tempDir.resolve("scene/start.txt"));
        AssetManifest manifest = new AssetManifest(null, null, null, null);

        service.validateFigure("stand.png", manifest);
        assertThatThrownBy(() -> service.validateFigure("../secret.png", manifest))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.validateFigure("missing.png", manifest))
                .isInstanceOf(BadRequestException.class);
    }

    private WebGalService serviceFor(Path root, Path startFile) {
        return new WebGalService(new WebGalProperties(root.toString(), startFile.toString(), "."));
    }
}
