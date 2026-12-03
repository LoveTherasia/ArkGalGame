package com.arkgalgame.paper;

/**
 * Detached paper upload. The async job runs after the HTTP request has
 * completed, so the multipart bytes must be copied before the job is queued.
 */
public record PaperUpload(byte[] content, String fileName, long size) {

    public PaperUpload {
        content = content == null ? new byte[0] : content;
        size = Math.max(size, content.length);
    }
}
