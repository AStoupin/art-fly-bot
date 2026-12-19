package ru.artfly.bot.storage;

import java.util.List;

/** Хранилище CSV-файлов бота (masters.csv, records.csv, clients.csv): файлы адресуются по имени. */
public interface CsvStorage {

    String MASTERS = "masters.csv";
    String RECORDS = "records.csv";
    String CLIENTS = "clients.csv";

    /** Строки файла без символов перевода строки; пустой список, если файла нет. */
    List<String> readLines(String fileName);

    /** Дописывает строку в конец файла, создавая файл при необходимости. */
    void appendLine(String fileName, String line);
}
