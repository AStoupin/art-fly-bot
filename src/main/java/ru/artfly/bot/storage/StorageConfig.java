package ru.artfly.bot.storage;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.List;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ru.artfly.bot.config.ArtFlyProperties;

/**
 * Где хранятся masters.csv, records.csv и clients.csv: artfly.storage=drive (по умолчанию) — в папке Google Drive,
 * artfly.storage=local — в локальном каталоге artfly.data-dir.
 */
@Configuration
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);
    private static final String APPLICATION_NAME = "art-fly-bot";
    private static final JsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();
    // Полный доступ нужен, чтобы читать и менять файлы, загруженные в папку не этим приложением
    private static final List<String> SCOPES = List.of(DriveScopes.DRIVE);

    @Bean
    @ConditionalOnProperty(name = "artfly.storage", havingValue = "local")
    CsvStorage localCsvStorage(ArtFlyProperties properties) {
        return new LocalCsvStorage(properties.dataDir());
    }

    @Bean
    @ConditionalOnProperty(name = "artfly.storage", havingValue = "drive", matchIfMissing = true)
    CsvStorage driveCsvStorage(ArtFlyProperties properties, DriveProperties drive)
            throws GeneralSecurityException, IOException {
        if (drive.folderId() == null || drive.folderId().isBlank()) {
            throw new IllegalStateException("Не задан artfly.drive.folder-id — id папки Google Drive для masters.csv, records.csv и clients.csv");
        }
        NetHttpTransport transport = GoogleNetHttpTransport.newTrustedTransport();
        Drive client = new Drive.Builder(transport, JSON_FACTORY, authorize(transport, drive))
                .setApplicationName(APPLICATION_NAME)
                .build();
        var storage = new DriveCsvStorage(client, drive.folderId());
        storage.importIfAbsent(CsvStorage.MASTERS, properties.dataDir().resolve(CsvStorage.MASTERS));
        storage.importIfAbsent(CsvStorage.RECORDS, properties.dataDir().resolve(CsvStorage.RECORDS));
        storage.importIfAbsent(CsvStorage.CLIENTS, properties.dataDir().resolve(CsvStorage.CLIENTS));
        log.info("masters.csv, records.csv и clients.csv хранятся в папке Google Drive {}", drive.folderId());
        return storage;
    }

    private static Credential authorize(NetHttpTransport transport, DriveProperties props) throws IOException {
        if (!Files.isRegularFile(props.credentialsFile())) {
            throw new IllegalStateException("Не найден OAuth client secret: " + props.credentialsFile().toAbsolutePath()
                    + ". Скачайте его в Google Cloud Console (Credentials → OAuth client ID → Desktop app).");
        }
        GoogleClientSecrets secrets;
        try (Reader reader = Files.newBufferedReader(props.credentialsFile())) {
            secrets = GoogleClientSecrets.load(JSON_FACTORY, reader);
        }
        GoogleAuthorizationCodeFlow flow = new GoogleAuthorizationCodeFlow.Builder(transport, JSON_FACTORY, secrets, SCOPES)
                .setDataStoreFactory(new FileDataStoreFactory(props.tokensDir().toFile()))
                .setAccessType("offline")
                .build();
        if (flow.loadCredential("user") == null) {
            log.warn("Нет сохранённого токена Google в {}: откройте ссылку ниже и войдите в Google. "
                    + "Redirect придёт на localhost:{} (на сервере — через ssh -L {}:localhost:{})",
                    props.tokensDir().toAbsolutePath(), props.oauthPort(), props.oauthPort(), props.oauthPort());
        }
        LocalServerReceiver receiver = new LocalServerReceiver.Builder().setPort(props.oauthPort()).build();
        // Если токена ещё нет, печатает ссылку для входа и ждёт; дальше берёт refresh-токен из tokensDir
        return new AuthorizationCodeInstalledApp(flow, receiver).authorize("user");
    }
}
