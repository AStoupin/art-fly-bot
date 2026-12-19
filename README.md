# ART FLY — Пчелка

Telegram-бот студии ART FLY: менеджер Пчелка записывает клиентов на стрижку.
Диалог ведёт GPT-5.4 mini (OpenAI через Spring AI), мастера, клиенты и записи хранятся в CSV-файлах в папке Google Drive.

Стек: Java 21, Spring Boot 4.1, Spring AI 2.0 (OpenAI), TelegramBots 10.

## Как работает

1. Клиент пишет боту (или `/start` — начать заново).
2. При первом обращении Пчелка спрашивает имя и телефон и сохраняет их в `clients.csv`.
   При повторном обращении, включая `/start` и перезапуск бота, данные загружаются из справочника автоматически.
   Затем Пчелка спрашивает дату и время, мастера.
3. Перед записью Пчелка повторяет данные и просит подтвердить, затем вызывает инструмент `createBooking`.
4. `BookingService` проверяет, что мастер есть в справочнике, время в будущем и у мастера на это время
   нет другого клиента, и дописывает строку в `records.csv` в Google Drive.

## Данные

Файлы лежат в папке Google Drive [1380L7BDZfvPV2Mri-TvnENICs97FCKsj](https://drive.google.com/drive/folders/1380L7BDZfvPV2Mri-TvnENICs97FCKsj)
(свойство `artfly.drive.folder-id`):

| Файл | Структура |
|---|---|
| `masters.csv` | имя мастера — по одному на строку |
| `clients.csv` | идентификатор диалога Telegram, имя клиента, телефон |
| `records.csv` | имя клиента, дата и время (`yyyy-MM-dd HH:mm`), мастер |

- Файлы читаются при каждом обращении, поэтому правку списка мастеров в Drive бот подхватывает без перезапуска.
  Редактируйте файл как CSV (скачать → изменить → загрузить с тем же именем, «Управление версиями» или любой
  текстовый редактор для Drive): если открыть его в Google Таблицах и сохранить как таблицу, появится новый файл
  другого типа, и бот его не увидит.
- Новая запись перезаписывает `records.csv` целиком (id файла не меняется, прошлые версии видны в истории версий Drive).
- Если файлов ещё нет в папке, `records.csv` и `clients.csv` создаются при первой записи и сохранении клиента. При старте бот переносит в Drive
  `masters.csv`, `records.csv` и `clients.csv` из локального каталога `artfly.data-dir` (по умолчанию `data`), если в папке их нет:
  так при переходе на Drive не теряются уже сделанные записи.
- Для разработки без Drive: `artfly.storage=local` — файлы читаются и пишутся в `artfly.data-dir`, как раньше.

### Доступ к Google Drive

Как в [google-drive-uploader](https://github.com/AStoupin/google-drive-uploader):

1. В Google Cloud Console включите Google Drive API.
2. В разделе Credentials создайте OAuth client ID с типом Desktop app.
3. Скачанный JSON сохраните как `credentials.json` в рабочем каталоге бота (рядом с `application-local.properties`).
4. Если OAuth-приложение в статусе Testing, добавьте свой аккаунт в Test users.

При первом запуске бот печатает в лог ссылку для входа в Google и ждёт redirect на `localhost:8888`;
после входа refresh-токен сохраняется в `tokens/StoredCredential`, и дальше вход не нужен.
Если google-drive-uploader уже авторизован с тем же `credentials.json`, можно просто скопировать его
`credentials.json` и `tokens/StoredCredential` — токен подходит (те же клиент и права).

## Запуск

Для запуска нужны ключ OpenAI API и токен бота от [@BotFather](https://t.me/BotFather).

```bash
export OPENAI_API_KEY=...
export TELEGRAM_BOT_TOKEN=...
./mvnw spring-boot:run
```

Рядом должен лежать `credentials.json` (см. «Доступ к Google Drive»); для запуска без Drive добавьте
`--artfly.storage=local`. Без `TELEGRAM_BOT_TOKEN` приложение стартует, но бот не подключается к Telegram.

Модель и часовой пояс — в `src/main/resources/application.properties`,
текст роли Пчелки — в `src/main/resources/prompts/pchelka-system.st`.

## Выкладка на сервер

Бот работает на VPS 204.77.1.43 как служба systemd `art-fly-bot` из `/opt/art-fly-bot`.

**Автоматически.** Каждый push в `master` запускает GitHub Actions ([.github/workflows/deploy.yml](.github/workflows/deploy.yml)):
сборка и тесты, затем jar передаётся на сервер по SSH. Ключ GitHub Actions на сервере привязан к команде
`/usr/local/bin/art-fly-bot-receive` ([deploy/art-fly-bot-receive.sh](deploy/art-fly-bot-receive.sh)) и не даёт shell:
скрипт только принимает jar, перезапускает службу и, если бот не стартовал, возвращает предыдущую версию.
Запустить выкладку вручную можно кнопкой Run workflow на вкладке Actions.

Однократная настройка:
1. Создать ключ: `ssh-keygen -t ed25519 -N "" -C "github-actions art-fly-bot" -f github_deploy_key`.
2. Добавить его на сервер с принудительной командой:
   `(printf 'command="/usr/local/bin/art-fly-bot-receive",restrict '; cat github_deploy_key.pub) | ssh root@204.77.1.43 'cat >> ~/.ssh/authorized_keys'`.
3. Содержимое `github_deploy_key` сохранить в секрет репозитория `DEPLOY_SSH_KEY`
   (Settings → Secrets and variables → Actions), после чего удалить оба файла ключа.

**Вручную** с машины с root-доступом: `deploy/deploy.sh`. При первой установке он копирует и `application-local.properties`,
`credentials.json` и `tokens/StoredCredential`.

**Google Drive на сервере.** Перед первой выкладкой версии с Drive положите на сервер OAuth-файлы
(без них бот не стартует, и выкладка вернёт предыдущую версию):

```bash
ssh root@204.77.1.43 'mkdir -p /opt/art-fly-bot/tokens'
scp credentials.json root@204.77.1.43:/opt/art-fly-bot/credentials.json
scp tokens/StoredCredential root@204.77.1.43:/opt/art-fly-bot/tokens/StoredCredential
ssh root@204.77.1.43 'chown root:artfly /opt/art-fly-bot/credentials.json && chmod 640 /opt/art-fly-bot/credentials.json \
  && chown -R artfly:artfly /opt/art-fly-bot/tokens && chmod 700 /opt/art-fly-bot/tokens'
```

`tokens/StoredCredential` получите, один раз запустив бот (или google-drive-uploader) локально и войдя в Google.
Обновлённую службу (`ReadWritePaths` для `tokens/`) ставит `deploy/deploy.sh`; без неё бот не сможет сохранить
обновлённый токен: `scp deploy/art-fly-bot.service root@204.77.1.43:/etc/systemd/system/ && ssh root@204.77.1.43 systemctl daemon-reload`.

Логи: `journalctl -u art-fly-bot -f`, записи: `records.csv` в папке Google Drive.

## Тесты

```bash
./mvnw test
```
