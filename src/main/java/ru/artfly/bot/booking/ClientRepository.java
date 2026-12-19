package ru.artfly.bot.booking;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import ru.artfly.bot.storage.CsvStorage;

/** Справочник клиентов в clients.csv: идентификатор диалога, имя, телефон. */
@Repository
public class ClientRepository {

    private final CsvStorage storage;

    public ClientRepository(CsvStorage storage) {
        this.storage = storage;
    }

    public synchronized Optional<Client> findByConversationId(String conversationId) {
        return findClient(storage.readLines(CsvStorage.CLIENTS), conversationId);
    }

    private Optional<Client> findClient(List<String> lines, String conversationId) {
        return lines.stream()
                .map(line -> line.replace("\uFEFF", ""))
                .map(Csv::parseLine)
                .filter(fields -> fields.size() >= 3 && fields.get(0).equals(conversationId))
                .filter(fields -> !fields.get(1).isBlank() && !fields.get(2).isBlank())
                .map(fields -> new Client(fields.get(0), fields.get(1), fields.get(2)))
                .findFirst();
    }

    /** Повторный вызов сохраняет уже существующий профиль без дублирования строк. */
    public synchronized Client saveIfAbsent(String conversationId, String name, String phone) {
        var existing = findByConversationId(conversationId);
        if (existing.isPresent()) {
            return existing.get();
        }
        if (name == null || name.isBlank()) {
            throw new BookingException("Не указано имя клиента.");
        }
        if (phone == null || !phone.matches("[+0-9() .-]+")
                || !phone.replaceAll("[^0-9]", "").matches("[0-9]{7,15}")) {
            throw new BookingException("Укажите корректный номер телефона клиента.");
        }
        var client = new Client(conversationId, name.replace('\r', ' ').replace('\n', ' ').trim(), phone.trim());
        storage.appendLine(CsvStorage.CLIENTS,
                Csv.formatLine(client.conversationId(), client.name(), client.phone()));
        return client;
    }
}
