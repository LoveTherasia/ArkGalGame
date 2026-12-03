package com.arkgalgame.webgal;

import com.arkgalgame.config.WebGalProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class AssetManifestService {

    private static final Logger log = LoggerFactory.getLogger(AssetManifestService.class);

    private final WebGalProperties properties;
    private final ObjectMapper objectMapper;

    public AssetManifestService(WebGalProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Cacheable(cacheNames = "assetManifest", key = "'manifest'")
    public AssetManifest load() {
        Path manifestPath = properties.normalizedGameRoot().resolve("assets_manifest.json");
        if (!Files.isRegularFile(manifestPath)) {
            log.warn("Asset manifest not found at {}, using defaults", manifestPath);
            return new AssetManifest(null, null, null, null);
        }
        try {
            return objectMapper.readValue(manifestPath.toFile(), AssetManifest.class);
        } catch (IOException exception) {
            log.warn("Failed to read asset manifest at {}, using defaults", manifestPath, exception);
            return new AssetManifest(null, null, null, null);
        }
    }
}
