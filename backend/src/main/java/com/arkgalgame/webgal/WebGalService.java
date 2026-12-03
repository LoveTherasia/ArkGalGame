package com.arkgalgame.webgal;

import com.arkgalgame.common.BadRequestException;
import com.arkgalgame.config.WebGalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.regex.Pattern;

@Service
public class WebGalService {

    private static final Logger log = LoggerFactory.getLogger(WebGalService.class);
    private static final Pattern SAFE_FILE_NAME = Pattern.compile("[A-Za-z0-9._-]+");

    private final WebGalProperties properties;

    public WebGalService(WebGalProperties properties) {
        this.properties = properties;
    }

    public Path writeScript(String script) {
        if (script == null || script.isBlank()) {
            throw new BadRequestException("生成的脚本为空");
        }
        Path root = properties.normalizedGameRoot();
        Path target = properties.normalizedStartFile();
        if (!target.startsWith(root)) {
            throw new BadRequestException("start.txt 路径不在 WebGAL 游戏目录内");
        }
        try {
            Files.createDirectories(target.getParent());
            Path temporary = Files.createTempFile(target.getParent(), "start-", ".tmp");
            Files.writeString(temporary, script, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            makeReadableByNginx(target);
            return target;
        } catch (IOException exception) {
            throw new BadRequestException("写入 WebGAL 脚本失败：" + exception.getMessage());
        }
    }

    /**
     * The backend container runs as a non-root UID and writes start.txt with
     * 0600 permissions. Nginx runs as a different UID in the same bind mount,
     * so make the generated scene world-readable.
     */
    private void makeReadableByNginx(Path target) {
        try {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-r--r--"));
        } catch (UnsupportedOperationException ignored) {
            // Windows / non-POSIX filesystems do not expose POSIX permissions.
        } catch (IOException exception) {
            log.warn("Could not set read permissions on {}: {}", target, exception.getMessage());
        }
    }

    public ScriptFile readScript() {
        Path target = properties.normalizedStartFile();
        if (!target.startsWith(properties.normalizedGameRoot())) {
            throw new BadRequestException("start.txt 路径不在 WebGAL 游戏目录内");
        }
        if (!Files.isRegularFile(target)) {
            throw new BadRequestException("start.txt 不存在");
        }
        try {
            return new ScriptFile(target.toString(), Files.readString(target, StandardCharsets.UTF_8),
                    Files.getLastModifiedTime(target).toInstant());
        } catch (IOException exception) {
            throw new BadRequestException("读取 WebGAL 脚本失败：" + exception.getMessage());
        }
    }

    public void validateFigure(String figureFile, AssetManifest manifest) {
        if (figureFile == null || figureFile.isBlank()) {
            return;
        }
        if (!SAFE_FILE_NAME.matcher(figureFile).matches() || !manifest.figures().contains(figureFile)) {
            throw new BadRequestException("立绘文件不在可用素材清单中：" + figureFile);
        }
    }

    public record ScriptFile(String path, String content, Instant lastModified) {
    }
}
