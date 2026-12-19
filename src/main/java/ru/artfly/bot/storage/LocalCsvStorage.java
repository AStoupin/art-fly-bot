package ru.artfly.bot.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** CSV-файлы в локальном каталоге (artfly.storage=local): для разработки и тестов. */
public class LocalCsvStorage implements CsvStorage {

    private final Path dir;

    public LocalCsvStorage(Path dir) {
        this.dir = dir;
    }

    @Override
    public List<String> readLines(String fileName) {
        Path file = dir.resolve(fileName);
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось прочитать " + file, e);
        }
    }

    @Override
    public synchronized void appendLine(String fileName, String line) {
        Path file = dir.resolve(fileName);
        try {
            Path directory = Files.createDirectories(file.toAbsolutePath().getParent());
            String current = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
            String separator = System.lineSeparator();
            String prefix = current.isEmpty() || current.endsWith("\n") ? current : current + separator;
            Path temporaryFile = Files.createTempFile(directory, "." + fileName + "-", ".tmp");
            try {
                Files.writeString(temporaryFile, prefix + line + separator, StandardCharsets.UTF_8);
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporaryFile);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось записать " + file, e);
        }
    }
}
