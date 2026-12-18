# vobenq

[[Доска задач]] · [[Карта кода]] · [[Контекст для ИИ]]

Вова · Minecord, Minetify и мультимедиа.

## LT-03 · Крышка и длительный нагрев

Ветка `vobenq/lt-03-minebook-lid` продолжает LT-02. ComputerBlock.Laptop управляет крышкой, MineBook.Heat учитывает время работы, DriveBay сохраняет его при переносе. Проверены модели, профили нагрева, остывание и сохранение через предмет.

В мире проверить установку в закрытом виде, открытие по ПКМ, запуск вторым ПКМ. Shift + ПКМ пустой рукой выключает ноутбук, повторное действие закрывает крышку. В закрытом виде Shift + ПКМ извлекает съёмный диск. Проверить и старое сохранение с ранее установленными ноутбуками.

## LT-02 · Линейка MineBook и перегрев

Ветка `vobenq/lt-02-minebook-thermal` продолжает LT-01. Профили и нагрев в MineBook.java, сохранение в DriveBay, обмен нагрузкой и температурой в DesktopScreen и Minecord. Время запуска Mine-OS Standard при 20 TPS составляет 3,5 с для Go, 2 с для One и 1,3 с для Pro.

Проверки MineBookTest и workstation.py пройдены. В мире нужно запустить игру на каждом ноутбуке, проверить индикатор при 85 °C, отключение при 100 °C и повторное включение после остывания до 65 °C. Проверить перенос горячего ноутбука и одновременную работу двух игроков.

## LT-01 · MineBook One

Ветка `vobenq/lt-01-minebook-one`. Модель и ресурсы `minebook_one`, регистрация в PixelPC, управление в ComputerBlock, камера в Hardware. DriveBay сохраняет серийный номер и редакцию ОС. Minecord и Workstation используют этот номер для диска и профиля.

Сборка Standard, проверка ресурсов и тесты профилей и дисков прошли. Следующий шаг — проверить в мире Fabric 26.1.2. Поставить на стол, включить правой кнопкой, создать файл, выключить через Shift и правую кнопку. Добыть киркой в выживании и поставить в другом месте. Проверить файл после перезахода, отдельный диск второго ноутбука и одновременное чтение двумя игроками.

## MC-01 · Громкость собеседника

Ветка `vobenq/mc-01-volume`. Коммиты `001d15f` (тест), `eea5187` (звук), `fbe8cb8` (панель звонка).
На JDK 25 прошёл тест двух UUID, отдельного слушателя, общей громкости и неизменности исходного PCM.

```powershell
javac -d build/tests src/main/java/pixelpc/client/DesktopAudio.java src/main/java/pixelpc/client/VoiceLevels.java src/test/java/pixelpc/client/VoiceLevelsTest.java
java -ea -cp build/tests pixelpc.client.VoiceLevelsTest
```

На коммите `d644a52` собран `pixelpc-0.30.0.jar` и пройдены все проверки `./src/test/apps.ps1`, включая VoiceLevelsTest. Дальше — проверка в игре по шагу 3 ниже. После первой реплики каждого игрока выбери его стрелками над кнопкой речи. Нажми на шкалу или перетащи ползунок. Колесо над шкалой или процентами меняет громкость на 5 процентных пунктов. Нажми на проценты, чтобы убрать звук выбранного голоса. Нажми ещё раз, чтобы вернуть предыдущую громкость. Проверь возврат на двух игроках с разными уровнями, например 35 % и 80 %. Наведи курсор на строку для просмотра канала и списка участников.

Список канала содержит только имена. Регулятор использует UUID из голосовых пакетов и показывает ник Minecraft. Игроки, которые уже говорили, остаются в списке до выхода из канала. Настройки действуют в пределах экземпляра Minecord.

1. Найди участников голосового канала в `client/apps/minecord/MinecordPanel.java`. Сверь их идентификаторы с `packet.sender()` в `client/VoiceAudio.java`.
2. Добавь локальную регулировку от 0 до 100 % для каждого собеседника. Начальное значение — 100 %. Применяй её только к воспроизведению выбранного голоса у слушателя.
3. Проверь на двух источниках голоса. На 0 % первый замолкает, второй и музыка звучат как раньше. Верни 100 % и проверь, что голос восстановился. У другого слушателя громкость меняться не должна.

**Зависимости.** Начни с теста обработки двух аудиопотоков с разными UUID. Для первой версии достаточно настроек на время сеанса. Если для сопоставления участников нужен новый сетевой пакет, согласуй его с [[Shartiq]].

## MC-02–MC-05 · Проверка звонка

Локальные ветки продолжают MC-01 (`7748141`). MC-02 — `92a8b83`, MC-03 — `e25c841`, MC-04 — `9c682a8`. MC-05 в `vobenq/mc-05-activation`. Ветка собирается как 0.36.0-mc05. В локальную 0.36.0 также входят PC-05 и MineCloud. Обе прошли workstation.py и apps.ps1, включая VoiceLevelsTest и CallTest.

В игре проверить вдвоём после входа в один голосовой канал. Для MC-04 взят вариант из [[Пример MC-04]]. Для MC-05 по умолчанию используется ручная передача.

- **Auto** запрашивает разрешение на захват микрофона и передачу речи в канал. Колесо над кнопкой речи меняет порог. «В эфире» показывает передачу. Stop, смена приложения, потеря фокуса игры, Mute, Deafen или выход из канала отключают автоактивацию. Для повторного включения подтверди Auto снова.
- **Mute** отключает исходящий звук. **Deafen** также отключает входящий звук звонка и сохраняет выбор Mute. Музыка остаётся слышна.
- **Звуки** открывают четыре кнопки. Колесо выбирает одну из восьми мелодий для каждой кнопки на время сеанса. Нажатие отправляет её в канал, максимум раз в секунду. На 0,3 секунды мелодия заменяет речь.
- Справа от Deafen появляются имена говорящих. Стрелки у ползунка выбирают собеседника после первой реплики. Нажми на проценты для выключения или возврата громкости.

## Minetify · MU-01–MU-03

Ветки продолжают локальную MC-05. MU-01 — `63cf000`, MU-02 — `27edc77`, MU-03 — `vobenq/mu-03-equalizer`. Сборка ветки 0.37.0-mu03. Локальная 0.37.0 объединяет её с PC-05 и MineCloud. См. README, раздел «Minetify и колонки».

Проверки workstation.py и apps.ps1 включают MusicTest. В тесте Fabric для локальной версии TrackTransferTest проверяет загрузку, авторство, повторное открытие каталога и выдачу трека второму аккаунту.

В игре проверить с двух клиентов на одной версии. Сравнить дверь на одной дистанции, сменить пресет на колонках, загрузить трек под одним MineID, открыть его под другим и проверить отсутствие кнопки удаления. После перезапуска мира повторить прослушивание.

## MU-05 · MineStudio 1.0

Ветка `vobenq/mu-05-minestudio` продолжает MU-03, версия 0.38.0-mu05. Локальная сборка 0.38.0 также содержит PC-05 и MineCloud. Управление описано в README. Обе прошли workstation.py и apps.ps1, включая StudioTest и проверку покупки через SteamineTest. Инициализация Fabric прошла на 0.38.0.

В игре проверить запуск через «Программы», перетаскивание нот, слышимость при одновременном проигрывании дорожек, повторное открытие черновика и установку на втором ПК. Менеджер проектов и экспорт в Minetify остаются в MU-06 и MU-07.

## EC-02 · Bimine

`vobenq/ec-02-bimine-update2` · 0.41.0-ec02. Реализация идеи marmello по запросу vobenq. Фоновый рынок, пополнение из Steamine, поиск по MineID и приватные по умолчанию профили. Пройдены apps.ps1 и проверка переноса тестового кошелька из 0.40. Добавлены быстрые объёмы, P&L и рыночные события.

В отдельном тестовом мире под двумя MineID проверить устаревшую цену после покупки другим игроком, график после закрытия Mineium, оба способа пополнения Steamine, открытие и скрытие профиля и перезапуск. Привязку существующей почты без смены UUID см. в ML-01.

## ML-01 · Вход в Mineium через MineMail

Начать с кнопки профиля справа сверху и BiMine. В Mineium показывать адрес активного MineID справа сверху. Если адреса нет, предложить создать его. На внутренних сайтах дать выбор «Продолжить с MineMail» или обычная регистрация. Первым подключить BiMine, потом Dime.

Опорные файлы — `Mineium.java`, `MailSite.java`, `MineMail.java`, `BiminePage.java`.

**Проверка.** Сменить MineID на общем ПК. Чужой адрес не появляется, существующие кошельки сохраняются, повторный вход не создаёт второй профиль. Внешние сайты не получают адрес.

## ML-02 · Оформление профиля MineMail

После ML-01 добавить имя, аватар и цвет. В меню аккаунта добавить редактирование отображаемого имени, аватара и цвета. Использовать данные MineID как начальные значения.

Опорные файлы — `MailSite.java`, `MineMail.java`, `MineProfile.java`.

**Проверка.** Открыть профиль с другого ПК и проверить сохранение оформления. Смена имени не меняет адрес и привязки сайтов.

## ML-03 · Рассылки и спам MineMail

Подготовить письма от игровых сайтов и папку «Спам». Добавить письма о событиях сайтов и редкие игровые спам-письма. Предусмотреть отписку от рассылок, ограничение частоты и хранение прочитанных писем. Коды подтверждения отделить от рекламы.

Опорные файлы — `MineMail.java`, `MailSite.java`, `MineMailTest.java`.

**Проверка.** Отписаться от одного сайта и перезайти. Его реклама не приходит, коды доступны, чужие письма не видны.

## CAM-05 · Minecord picture-in-picture

Assigned to vobenq. Minimize Minecord during a voice call without leaving the channel or interrupting audio. If video is already on, keep the feed in a small corner window on the Mine-OS desktop. Never enable the camera automatically. Preserve mute and deafen. Restore the full view on click without rejoining. Stop the preview when the camera is disabled or removed. Leaving voice, signing out or closing the desktop must release the stream. Verify with two players, both with and without video, and repeat minimize and restore at several GUI scales.

## CAM-01 · Camera quality

With a webcam installed, cycle the voice channel header control. Switching modes must not turn the camera on. The player model and frame remain 128×72 RGB565. At 20 ticks per second, Standard and Detail target 6.67 fps (120 KiB/s per viewer before compression and headers). Eco targets 4 fps (72 KiB/s). Standard, Detail and Eco use background tiles of 2×2, 1×1 and 4×4 and trace 128, 384 and 32 rays per tick respectively. Allow 24 ticks for background refresh. Check detail and latency with one and three viewers.

## MU-06 · MineStudio library

Up to 32 projects per MineID and PC. StudioTest covers autosave, draft migration, duplication and WAV export. Edit a copy and confirm the original survives a restart. Check preview, undo history, importing a code on a second PC and exporting the same title twice.

## MU-07 and CAM-02 · Integration checks

Branch vobenq/mu-07-publish includes ML-01 through ML-03, CAM-01 and CAM-02, MU-06 and MU-07. Publish a named project and listen from another MineID. Check gaze at all four corners and when the cursor leaves the window. Confirm that the in-world pose stays unchanged.

## Дальше
- [[Веб-камера]] и [[Телевидение и кино]] · Качество видео и трансляции. Для новых моделей устройств свериться с [[malyxon]].

## Передача работы

После первого изменения запиши здесь коммит, результат проверки и ближайший шаг. Ветку и статус обнови на [[Доска задач]].
