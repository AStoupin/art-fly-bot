package ru.artfly.bot.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;

import ru.artfly.bot.booking.BookingRepository;
import ru.artfly.bot.booking.BookingService;
import ru.artfly.bot.booking.Client;
import ru.artfly.bot.booking.ClientRepository;
import ru.artfly.bot.booking.MasterRepository;
import ru.artfly.bot.storage.CsvStorage;
import ru.artfly.bot.storage.LocalCsvStorage;

class BookingToolsTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Moscow");
    private static final ToolContext CLIENT = context("telegram-123");
    private static final ToolContext OTHER_CLIENT = context("telegram-456");

    @TempDir
    Path dataDir;

    private CsvStorage storage;
    private BookingTools tools;

    @BeforeEach
    void setUp() throws IOException {
        storage = new LocalCsvStorage(dataDir);
        Files.writeString(dataDir.resolve(CsvStorage.MASTERS), "Анна\n");
        tools = newTools();
    }

    @Test
    void remembersClientAndUsesSavedNameAfterRestart() throws IOException {
        assertThat(tools.saveClient("Иванов, Иван", "+7 900 123-45-67", CLIENT)).contains("сохранены");
        assertThat(Files.readAllLines(dataDir.resolve(CsvStorage.CLIENTS)))
                .containsExactly("telegram-123,\"Иванов, Иван\",+7 900 123-45-67");

        storage = new LocalCsvStorage(dataDir);
        var restartedTools = newTools();
        assertThat(new ClientRepository(storage).findByConversationId("telegram-123"))
                .contains(new Client("telegram-123", "Иванов, Иван", "+7 900 123-45-67"));
        assertThat(restartedTools.createBooking("2026-10-05 14:00", "Анна", CLIENT))
                .contains("Запись создана: Иванов, Иван");
        assertThat(restartedTools.createBooking("2026-10-06 14:00", "Анна", CLIENT))
                .contains("Запись создана: Иванов, Иван");
        assertThat(new BookingRepository(storage).findAll()).hasSize(2);
        assertThat(Files.readAllLines(dataDir.resolve(CsvStorage.CLIENTS))).hasSize(1);
    }

    @Test
    void requiresOwnSavedProfileAndDoesNotDuplicateClients() throws IOException {
        assertThat(tools.createBooking("2026-10-05 14:00", "Анна", CLIENT)).startsWith("Ошибка");
        assertThat(tools.saveClient("Иван", "", CLIENT)).startsWith("Ошибка");
        assertThat(Files.exists(dataDir.resolve(CsvStorage.CLIENTS))).isFalse();

        tools.saveClient("Иван", "+79001234567", CLIENT);
        tools.saveClient("Иван", "+79001234567", CLIENT);
        assertThat(tools.createBooking("2026-10-05 14:00", "Анна", OTHER_CLIENT)).startsWith("Ошибка");
        tools.saveClient("Мария", "+79007654321", OTHER_CLIENT);
        assertThat(tools.createBooking("2026-10-05 14:00", "Анна", OTHER_CLIENT))
                .contains("Запись создана: Мария");
        assertThat(Files.readAllLines(dataDir.resolve(CsvStorage.CLIENTS))).hasSize(2);
    }

    @Test
    void suppliesConversationIdThroughToolContext() {
        var callbacks = ToolCallbacks.from(tools);
        assertThat(callbacks).allSatisfy(callback -> assertThat(callback.getToolDefinition().inputSchema())
                .doesNotContain("conversationId", "context"));
        var saveClient = Arrays.stream(callbacks)
                .filter(callback -> callback.getToolDefinition().name().equals("saveClient"))
                .findFirst().orElseThrow();
        assertThat(saveClient.call("{\"name\":\"Иван\",\"phone\":\"+79001234567\"}", CLIENT))
                .contains("Данные клиента сохранены");
        assertThat(new ClientRepository(storage).findByConversationId("telegram-123")).isPresent();
    }

    @Test
    void readsAndExtendsExistingClientFileWithoutTrailingNewline() throws IOException {
        Files.writeString(dataDir.resolve(CsvStorage.CLIENTS), "\uFEFFtelegram-123,Иван,+79001234567");
        assertThat(new ClientRepository(storage).findByConversationId("telegram-123"))
                .contains(new Client("telegram-123", "Иван", "+79001234567"));
        tools.saveClient("Мария", "+79007654321", OTHER_CLIENT);
        assertThat(Files.readAllLines(dataDir.resolve(CsvStorage.CLIENTS)))
                .containsExactly("\uFEFFtelegram-123,Иван,+79001234567", "telegram-456,Мария,+79007654321");
    }

    private BookingTools newTools() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-02T09:00:00Z"), ZONE);
        var service = new BookingService(new MasterRepository(storage), new BookingRepository(storage), clock);
        return new BookingTools(service, new ClientRepository(storage));
    }

    private static ToolContext context(String conversationId) {
        return new ToolContext(Map.of(ChatMemory.CONVERSATION_ID, conversationId));
    }
}
