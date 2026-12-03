package com.arkgalgame.webgal;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

public record AssetManifest(
        List<String> figures,
        List<String> backgrounds,
        List<String> bgm,
        List<String> effects) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public AssetManifest {
        figures = figures == null || figures.isEmpty() ? List.of("stand.png", "stand2.png") : List.copyOf(figures);
        backgrounds = backgrounds == null || backgrounds.isEmpty() ? List.of("bg.png") : List.copyOf(backgrounds);
        bgm = bgm == null || bgm.isEmpty() ? List.of("s_Title.mp3") : List.copyOf(bgm);
        effects = effects == null || effects.isEmpty()
                ? List.of("rain", "snow", "heavySnow", "cherryBlossoms")
                : List.copyOf(effects);
    }
}
