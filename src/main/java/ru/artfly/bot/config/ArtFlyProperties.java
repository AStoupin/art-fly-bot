package ru.artfly.bot.config;

import java.nio.file.Path;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Настройки студии ART FLY.
 *
 * @param dataDir       локальный каталог masters.csv, records.csv и clients.csv (artfly.storage=local);
 *                      при хранении в Google Drive файлы отсюда переносятся в Drive, если их там ещё нет
 * @param zone          часовой пояс студии
 * @param telegramToken токен Telegram-бота (пустой — бот не запускается)
 */
@ConfigurationProperties("artfly")
public record ArtFlyProperties(Path dataDir, ZoneId zone, String telegramToken) {

    public ArtFlyProperties {
        if (dataDir == null) {
            dataDir = Path.of("data");
        }
        if (zone == null) {
            zone = ZoneId.systemDefault();
        }
    }
}
