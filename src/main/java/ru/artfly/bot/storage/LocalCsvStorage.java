package ru.artfly.bot.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось записать " + file, e);
        }
    }
}
