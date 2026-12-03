package com.arkgalgame.ai;

import com.arkgalgame.common.AiGenerationException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

@Component
public class SpringAiChatClient implements AiChatClient {

    private final ChatClient chatClient;

    public SpringAiChatClient(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        try {
            String content = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();
            if (content == null || content.isBlank()) {
                throw new AiGenerationException("AI 返回内容为空");
            }
            return content;
        } catch (AiGenerationException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new AiGenerationException("调用 AI 服务失败：" + exception.getMessage(), exception);
        }
    }
}
