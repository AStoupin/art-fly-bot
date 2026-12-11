package ru.artfly.bot.storage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.ByteArrayContent;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.model.File;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * CSV-файлы в папке Google Drive. Файл ищется в папке по имени; при записи содержимое файла
 * заменяется целиком, поэтому id и ссылка на файл сохраняются, а прошлые версии остаются в истории версий Drive.
 */
public class DriveCsvStorage implements CsvStorage {

    private static final Logger log = LoggerFactory.getLogger(DriveCsvStorage.class);
    private static final String CSV_MIME_TYPE = "text/csv";

    private final Drive drive;
    private final String folderId;
    /** id найденных файлов, чтобы не искать файл в папке при каждом чтении. */
    private final Map<String, String> fileIds = new ConcurrentHashMap<>();

    public DriveCsvStorage(Drive drive, String folderId) {
        this.drive = drive;
        this.folderId = folderId;
    }

    @Override
    public List<String> readLines(String fileName) {
        try {
            return content(fileName).map(DriveCsvStorage::lines).orElse(List.of());
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать " + fileName + " из Google Drive", e);
        }
    }

    @Override
    public synchronized void appendLine(String fileName, String line) {
        try {
            String current = content(fileName).orElse("");
            StringBuilder updated = new StringBuilder(current);
            if (!current.isEmpty() && !current.endsWith("\n")) {
                updated.append('\n');
            }
            updated.append(line).append('\n');
            write(fileName, updated.toString());
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось записать " + fileName + " в Google Drive", e);
        }
    }

    /**
     * Переносит локальный файл в Drive, если в папке его ещё нет: так при переходе на Drive
     * не теряются мастера и записи, накопленные в локальном каталоге.
     */
    public synchronized void importIfAbsent(String fileName, Path localFile) {
        try {
            if (findId(fileName).isPresent() || !Files.isRegularFile(localFile)) {
                return;
            }
            write(fileName, Files.readString(localFile, StandardCharsets.UTF_8));
            log.info("Локальный {} перенесён в папку Google Drive {}", localFile, folderId);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось перенести " + localFile + " в Google Drive", e);
        }
    }

    private Optional<String> content(String fileName) throws IOException {
        Optional<String> id = findId(fileName);
        if (id.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(download(id.get()));
        } catch (GoogleJsonResponseException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
            // Файл удалили или заменили в Drive: ищем его заново
            fileIds.remove(fileName);
            id = findId(fileName);
            return id.isEmpty() ? Optional.empty() : Optional.of(download(id.get()));
        }
    }

    private String download(String id) throws IOException {
        try (InputStream in = drive.files().get(id).setSupportsAllDrives(true).executeMediaAsInputStream();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            in.transferTo(out);
            return out.toString(StandardCharsets.UTF_8);
        }
    }

    private void write(String fileName, String text) throws IOException {
        ByteArrayContent content = new ByteArrayContent(CSV_MIME_TYPE, text.getBytes(StandardCharsets.UTF_8));
        Optional<String> id = findId(fileName);
        if (id.isPresent()) {
            drive.files().update(id.get(), new File(), content)
                    .setSupportsAllDrives(true)
                    .execute();
            return;
        }
        File metadata = new File().setName(fileName).setParents(List.of(folderId));
        File created = drive.files().create(metadata, content)
                .setFields("id")
                .setSupportsAllDrives(true)
                .execute();
        fileIds.put(fileName, created.getId());
        log.info("Создан {} в папке Google Drive {} (id={})", fileName, folderId, created.getId());
    }

    private Optional<String> findId(String fileName) throws IOException {
        String cached = fileIds.get(fileName);
        if (cached != null) {
            return Optional.of(cached);
        }
        String query = "name = '%s' and '%s' in parents and trashed = false"
                .formatted(escape(fileName), escape(folderId));
        List<File> files = drive.files().list()
                .setQ(query)
                .setFields("files(id, name)")
                .setSupportsAllDrives(true)
                .setIncludeItemsFromAllDrives(true)
                .execute()
                .getFiles();
        if (files == null || files.isEmpty()) {
            return Optional.empty();
        }
        if (files.size() > 1) {
            log.warn("В папке {} файлов с именем {}, используется первый", files.size(), fileName);
        }
        String id = files.getFirst().getId();
        fileIds.put(fileName, id);
        return Optional.of(id);
    }

    private static List<String> lines(String text) {
        return text.lines().toList();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }
}
