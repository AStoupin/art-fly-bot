package ru.artfly.bot.storage;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Доступ к Google Drive.
 *
 * @param folderId        id папки Google Drive с masters.csv, records.csv и clients.csv (последняя часть URL папки)
 * @param credentialsFile OAuth client secret (тип «Desktop app») из Google Cloud Console
 * @param tokensDir       где хранится полученный OAuth-токен, чтобы не входить в Google при каждом запуске
 * @param oauthPort       порт локального сервера, принимающего redirect после входа в Google
 */
@ConfigurationProperties("artfly.drive")
public record DriveProperties(String folderId, Path credentialsFile, Path tokensDir, int oauthPort) {

    public DriveProperties {
        if (credentialsFile == null) {
            credentialsFile = Path.of("credentials.json");
        }
        if (tokensDir == null) {
            tokensDir = Path.of("tokens");
        }
        if (oauthPort == 0) {
            oauthPort = 8888;
        }
    }
}
