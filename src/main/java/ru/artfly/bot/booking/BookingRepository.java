package ru.artfly.bot.booking;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Repository;

import ru.artfly.bot.storage.CsvStorage;

/** Журнал записей в records.csv: имя клиента, дата и время записи, мастер. */
@Repository
public class BookingRepository {

    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final CsvStorage storage;

    public BookingRepository(CsvStorage storage) {
        this.storage = storage;
    }

    public List<Booking> findAll() {
        return storage.readLines(CsvStorage.RECORDS).stream()
                .map(line -> line.replace("﻿", ""))
                .filter(line -> !line.isBlank())
                .map(Csv::parseLine)
                .filter(fields -> fields.size() >= 3)
                .map(fields -> new Booking(fields.get(0), LocalDateTime.parse(fields.get(1), DATE_TIME), fields.get(2)))
                .toList();
    }

    public void append(Booking booking) {
        storage.appendLine(CsvStorage.RECORDS,
                Csv.formatLine(booking.clientName(), booking.dateTime().format(DATE_TIME), booking.master()));
    }
}
