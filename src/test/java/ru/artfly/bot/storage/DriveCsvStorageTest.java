package ru.artfly.bot.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.api.services.drive.Drive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ru.artfly.bot.booking.Client;
import ru.artfly.bot.booking.ClientRepository;

class DriveCsvStorageTest {

    private static final String FOLDER = "folder123";

    @TempDir
    Path dir;

    /** Запросы к Drive: метод, URL и тело (для загрузки содержимого). */
    private final List<String> requests = new ArrayList<>();
    private final List<String> uploads = new ArrayList<>();

    @Test
    void readsLinesOfExistingFile() {
        var storage = storage((method, url) -> {
            if (url.contains("alt=media")) {
                return text("Анна\nМария\n");
            }
            return json("{\"files\": [{\"id\": \"m1\", \"name\": \"masters.csv\"}]}");
        });

        assertThat(storage.readLines(CsvStorage.MASTERS)).containsExactly("Анна", "Мария");
        assertThat(requests.get(0)).startsWith("GET ").contains("name = 'masters.csv' and 'folder123' in parents and trashed = false");
        assertThat(requests.get(1)).startsWith("GET ").contains("/files/m1").contains("alt=media");
    }

    @Test
    void cachesFileIdBetweenReads() {
        var storage = storage((method, url) -> url.contains("alt=media")
                ? text("Анна\n")
                : json("{\"files\": [{\"id\": \"m1\", \"name\": \"masters.csv\"}]}"));

        storage.readLines(CsvStorage.MASTERS);
        storage.readLines(CsvStorage.MASTERS);

        assertThat(requests.stream().filter(r -> r.contains("in parents"))).hasSize(1);
    }

    @Test
    void missingFileReadsAsEmpty() {
        var storage = storage((method, url) -> json("{\"files\": []}"));

        assertThat(storage.readLines(CsvStorage.RECORDS)).isEmpty();
    }

    @Test
    void appendReplacesContentOfExistingFile() {
        var storage = storage((method, url) -> {
            if (url.contains("alt=media")) {
                return text("Иван,2026-10-05 14:00,Анна");
            }
            if (url.contains("upload_id=")) {
                return json("{\"id\": \"r1\"}");
            }
            if (url.contains("uploadType=resumable")) {
                return new MockLowLevelHttpResponse().addHeader("Location", "https://www.googleapis.com/upload/drive/v3/files/r1?upload_id=xyz");
            }
            return json("{\"files\": [{\"id\": \"r1\", \"name\": \"records.csv\"}]}");
        });

        storage.appendLine(CsvStorage.RECORDS, "Пётр,2026-10-05 15:00,Анна");

        assertThat(requests).anyMatch(r -> r.startsWith("PATCH ") && r.contains("/upload/drive/v3/files/r1?"));
        assertThat(requests).noneMatch(r -> r.startsWith("POST "));
        assertThat(uploads).containsExactly("Иван,2026-10-05 14:00,Анна\nПётр,2026-10-05 15:00,Анна\n");
    }

    @Test
    void appendCreatesFileInFolderWhenAbsent() {
        var storage = storage(newFileResponder());

        storage.appendLine(CsvStorage.RECORDS, "Иван,2026-10-05 14:00,Анна");

        assertThat(requests).anyMatch(r -> r.startsWith("POST ") && r.contains("/upload/drive/v3/files?"));
        assertThat(uploads).containsExactly("Иван,2026-10-05 14:00,Анна\n");
    }

    @Test
    void savesClientToExistingEmptyDriveFileAndReadsItBack() {
        var storage = storage((method, url) -> {
            if (url.contains("alt=media")) {
                return text(uploads.isEmpty() ? "" : uploads.getLast());
            }
            if (url.contains("upload_id=")) {
                return json("{\"id\": \"c1\"}");
            }
            if (url.contains("uploadType=resumable")) {
                return new MockLowLevelHttpResponse().addHeader("Location", "https://www.googleapis.com/upload/drive/v3/files/c1?upload_id=xyz");
            }
            return json("{\"files\": [{\"id\": \"c1\", \"name\": \"clients.csv\"}]}");
        });
        var clients = new ClientRepository(storage);

        assertThat(clients.findByConversationId("telegram-123")).isEmpty();
        clients.saveIfAbsent("telegram-123", "Иван", "+79001234567");
        assertThat(new ClientRepository(storage).findByConversationId("telegram-123"))
                .contains(new Client("telegram-123", "Иван", "+79001234567"));
        clients.saveIfAbsent("telegram-123", "Иван", "+79001234567");

        assertThat(requests.getFirst()).contains("name = 'clients.csv' and 'folder123' in parents");
        assertThat(requests).anyMatch(r -> r.startsWith("PATCH ") && r.contains("/upload/drive/v3/files/c1?"));
        assertThat(uploads).containsExactly("telegram-123,Иван,+79001234567\n");
    }

    @Test
    void importsLocalFileWhenAbsentInDrive() throws IOException {
        Path local = Files.writeString(dir.resolve("masters.csv"), "Анна\nОльга\n", StandardCharsets.UTF_8);
        var storage = storage(newFileResponder());

        storage.importIfAbsent(CsvStorage.MASTERS, local);

        assertThat(uploads).containsExactly("Анна\nОльга\n");
    }

    @Test
    void doesNotImportWhenFileExistsInDrive() throws IOException {
        Path local = Files.writeString(dir.resolve("masters.csv"), "Анна\n", StandardCharsets.UTF_8);
        var storage = storage((method, url) -> json("{\"files\": [{\"id\": \"m1\", \"name\": \"masters.csv\"}]}"));

        storage.importIfAbsent(CsvStorage.MASTERS, local);

        assertThat(requests).hasSize(1);
        assertThat(uploads).isEmpty();
    }

    /** Файла в папке нет: поиск пустой, затем resumable-загрузка нового файла. */
    private static BiFunction<String, String, MockLowLevelHttpResponse> newFileResponder() {
        return (method, url) -> {
            if (url.contains("upload_id=")) {
                return json("{\"id\": \"new1\"}");
            }
            if (url.contains("uploadType=resumable")) {
                return new MockLowLevelHttpResponse().addHeader("Location", "https://www.googleapis.com/upload/drive/v3/files?upload_id=xyz");
            }
            return json("{\"files\": []}");
        };
    }

    private DriveCsvStorage storage(BiFunction<String, String, MockLowLevelHttpResponse> responder) {
        MockHttpTransport transport = new MockHttpTransport() {
            @Override
            public LowLevelHttpRequest buildRequest(String method, String url) {
                String decoded = URLDecoder.decode(url, StandardCharsets.UTF_8);
                return new MockLowLevelHttpRequest(url) {
                    @Override
                    public LowLevelHttpResponse execute() throws IOException {
                        // update в Drive API идёт как POST с заголовком X-HTTP-Method-Override: PATCH
                        String override = getFirstHeaderValue("X-HTTP-Method-Override");
                        requests.add((override != null ? override : method) + " " + decoded);
                        if (decoded.contains("upload_id=")) {
                            // getContentAsString декодирует тело как ISO-8859-1 (в content-type нет charset): возвращаем UTF-8
                            uploads.add(new String(getContentAsString().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
                        }
                        return responder.apply(method, decoded);
                    }
                };
            }
        };
        Drive drive = new Drive.Builder(transport, GsonFactory.getDefaultInstance(), null)
                .setApplicationName("test")
                .build();
        return new DriveCsvStorage(drive, FOLDER);
    }

    private static MockLowLevelHttpResponse json(String body) {
        return new MockLowLevelHttpResponse().setContentType("application/json").setContent(body);
    }

    private static MockLowLevelHttpResponse text(String body) {
        return new MockLowLevelHttpResponse().setContentType("text/csv")
                .setContent(body.getBytes(StandardCharsets.UTF_8));
    }
}
