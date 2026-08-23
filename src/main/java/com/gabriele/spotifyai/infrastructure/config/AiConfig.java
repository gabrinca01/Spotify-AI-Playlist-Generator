package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI ChatClient configuration.
 */
@Configuration
@FullApplicationOnly
public class AiConfig {

    @Bean
    public ChatClient chatClient(OpenAiChatModel chatModel) {
        return ChatClient.builder(chatModel)
                // TODO: configure default system prompt, response format
                .build();
    }
}
