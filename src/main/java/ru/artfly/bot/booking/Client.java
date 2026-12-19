package ru.artfly.bot.booking;

/** Данные клиента, привязанные к идентификатору его диалога в Telegram. */
public record Client(String conversationId, String name, String phone) {
}
