package com.arkgalgame.paper;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PaperDocument(
        String sourceName,
        String format,
        String title,
        @JsonProperty("abstract") String abstractText,
        String content,
        int pageCount,
        int characterCount) {
}
