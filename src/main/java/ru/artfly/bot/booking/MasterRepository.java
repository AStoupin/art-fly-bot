package ru.artfly.bot.booking;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import ru.artfly.bot.storage.CsvStorage;

/** Справочник мастеров из masters.csv (одно имя мастера на строку). */
@Repository
public class MasterRepository {

    private final CsvStorage storage;

    public MasterRepository(CsvStorage storage) {
        this.storage = storage;
    }

    /** Файл читается при каждом вызове, чтобы правки списка мастеров подхватывались без перезапуска. */
    public List<String> findAll() {
        return storage.readLines(CsvStorage.MASTERS).stream()
                .map(line -> line.replace("﻿", ""))
                .filter(line -> !line.isBlank())
                .map(line -> Csv.parseLine(line).getFirst())
                .filter(name -> !name.isBlank())
                .distinct()
                .toList();
    }

    /** Ищет мастера без учёта регистра и возвращает имя в написании из справочника. */
    public Optional<String> findByName(String name) {
        String needle = name.trim().toLowerCase(Locale.ROOT);
        return findAll().stream()
                .filter(master -> master.toLowerCase(Locale.ROOT).equals(needle))
                .findFirst();
    }
}
