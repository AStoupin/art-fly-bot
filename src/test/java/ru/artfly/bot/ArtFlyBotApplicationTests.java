package ru.artfly.bot;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"spring.ai.openai.api-key=test-key", "artfly.telegram-token=", "artfly.storage=local"})
class ArtFlyBotApplicationTests {

    @Test
    void configuresOpenAiChatModel(@Autowired OpenAiChatModel chatModel) {
        assertEquals("gpt-5.4-mini", chatModel.getOptions().getModel());
        assertEquals(1024, chatModel.getOptions().getMaxCompletionTokens());
    }
}
