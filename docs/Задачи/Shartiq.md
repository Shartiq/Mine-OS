# Shartiq

[[Доска задач]] · [[Карта кода]] · [[Контекст для ИИ]]

Ядро Mine-OS, архитектура приложений, MineID и файловая система.

## PERF-01 · P0 · Critical · PC rendering

Profile AssemblyRenderer.java and StudioMeshes.java with 1 and 10 powered Prism towers. Compare near and distant views, then reduce repeated geometry submissions for distant fans and internals. Keep nearby blades spinning and check rotation, reload and power changes.

Done · BETA-04 · 0.75.2 · `shartiq/perf-01-pc-rendering`

Minecraft Fabric 26.1.2, i7-12700KF, GTX 1080 Ti, 1600×900, VSync off, view/simulation 6/5 chunks. Fresh identical flat worlds (seed 42), peaceful, no mob spawning. Each Prism V10 used six Arc fans, a Pro board and two 16 GB DIMMs. The ten towers form two rows of five. Distances are along the camera's forward axis.

Each cell shows mean FPS / mean 1% low over three 60 s runs after 180 warmup ticks. The low uses the mean duration of the slowest 1% of frames per run. Frame intervals are sampled at the HUD callback. The single-tower baseline varied considerably. The ten-tower results were more consistent.

| Scene | 0.75.1 | 0.75.2 |
| --- | ---: | ---: |
| Empty | 807.7 / 378.7 | 789.3 / 356.6 |
| 1 PC, 4 blocks | 542.1 / 285.8 | 763.0 / 364.9 |
| 1 PC, 16 blocks | 418.5 / 296.1 | 757.4 / 357.9 |
| 10 PCs, 4 blocks | 81.7 / 72.3 | 399.3 / 275.6 |
| 10 PCs, 16 blocks | 81.9 / 68.9 | 522.3 / 328.5 |

StudioMeshes bakes at model load. AssemblyRenderer previously resubmitted all 14,862 dynamic quads per tower per frame. Cached distance levels reduce this to 1,476 from 2.5 blocks and 744 from 8 blocks. The editor and closer views retain full geometry. The simplified fans have less blade curvature and thinner light rails. Checked the power cycle, spinning blades, resource reload, orientation and Survival assembly in Minecraft.

Reproduce with `./src/test/preview.ps1 -Performance -BenchmarkJar dist/pixelpc-0.75.2.jar -Out build/perf-new` using the launcher path and Fabric version for your machine. Use a fresh output folder for each JAR. The runner saves screenshots and fps.csv.

```csv
version,scene,run,frames,fps,low1
0.75.1,empty,1,48145,802.40,361.15
0.75.1,empty,2,48964,816.05,395.35
0.75.1,empty,3,48271,804.51,379.53
0.75.1,one-near,1,36085,601.41,292.80
0.75.1,one-near,2,36350,605.83,283.04
0.75.1,one-near,3,25150,419.16,281.60
0.75.1,one-far,1,25247,420.77,294.51
0.75.1,one-far,2,24970,416.16,294.97
0.75.1,one-far,3,25122,418.69,298.85
0.75.1,ten-near,1,4858,80.96,71.97
0.75.1,ten-near,2,4858,80.95,70.94
0.75.1,ten-near,3,4997,83.27,74.02
0.75.1,ten-far,1,4897,81.60,72.46
0.75.1,ten-far,2,4975,82.90,62.37
0.75.1,ten-far,3,4877,81.28,71.99
0.75.2,empty,1,46494,774.88,325.69
0.75.2,empty,2,48284,804.72,368.77
0.75.2,empty,3,47291,788.17,375.43
0.75.2,one-near,1,46274,771.23,360.64
0.75.2,one-near,2,45225,753.74,360.20
0.75.2,one-near,3,45849,764.14,373.95
0.75.2,one-far,1,45454,757.56,350.07
0.75.2,one-far,2,45354,755.88,371.15
0.75.2,one-far,3,45523,758.71,352.48
0.75.2,ten-near,1,23810,396.83,267.74
0.75.2,ten-near,2,23985,399.74,276.96
0.75.2,ten-near,3,24072,401.19,282.16
0.75.2,ten-far,1,31891,531.51,304.87
0.75.2,ten-far,2,30910,515.17,338.24
0.75.2,ten-far,3,31215,520.24,342.43
```

### PERF-01 follow-up · Full-detail fan exports · 0.75.4

The exporter simplifies only the mounting holes and motor rings. Original Blockbench files and blade profiles are unchanged. Exported faces per fan fell from 1774 to 1288 (Frostik), 2118 to 1632 (Hush), 2054 to 1568 (Noctis), 2250 to 1674 (Arc) and 2166 to 1680 (Pearl).

Ran `-Performance -CloseUp` on the same machine and settings as above. Three powered Prism V10 towers at two blocks, six Arc fans each, full detail. The close-up screenshots showed no visible gaps or shifted rotors.

| Version | FPS, three 60 s runs | 1% low, same runs |
| --- | --- | --- |
| 0.75.3 | 240.98 / 269.29 / 273.56 | 122.84 / 137.34 / 140.29 |
| 0.75.4 | 303.44 / 337.52 / 355.32 | 133.01 / 161.41 / 174.15 |

## PC hardware

Done · TH-01–03 and VIS-03 · BIOS, cooling, POST, RPM-based audio and Classic Tower layout.

### TH-04 · Custom fan curves

Planned · Edit CPU and case curves separately in BIOS. Save them per tower and test rising and falling temperatures without rapid speed changes.

### TH-05 · CPU and GPU overclocking

Planned · Offer separate clock settings and a safe reset. Compare performance, heat and shutdown under the same stress test.

### TH-06 · Dust and thermal paste

In review · `shartiq/th-06-maintenance` · Apply paste before fitting the cooler. Open the side panel while powered off to clean or repaste. BIOS shows paste wear. Dust accumulates over one powered hour and paste wears out over two. The tower saves both timers.

With six Arc fans at 100% and a 60-second full load, CPU/GPU temperatures were 75/76 °C when fresh, 96/88 °C with 100% dust and 70% paste wear, 84/76 °C after cleaning and 75/76 °C after repasting. The original BIOS controls were tested in 0.81.0. In 0.82.0 the Minecraft 26.1.2 survival test verified right-click application, assembly, placement, removing all three panel types and brushing off a simulated 72% dust load.

### TH-07 · Power supplies

In review · `shartiq/th-07-psu-models` · 0.92.5 · У Orbit 450/750 Вт обновлены решётки, вентиляция, маркировка мощности и панель монтажа. Базовые 300 Вт для новых сборок, 750 Вт для старых. Проверены четыре винта, подключение TH-18, P06 и P07.

### TH-08 · Liquid cooling

Planned · Check radiator clearance and CPU compatibility in the assembler. Test pump and radiator cooling, removal and save loading.

### TH-09 · POST diagnostics

In review · `shartiq/th-07-workshop` · 0.92.0 · Коды POST на столе и при включении, 1–5 сигналов по группе неисправности. Проверены ошибки семи разъёмов, ремонт и успешный POST. Несовместимую RAM по-прежнему отсекает сам стол.

### TH-10 · RGB lighting

In review · `shartiq/th-07-workshop` · 0.92.0 · В диспетчере задач Mine-OS кнопки RGB, яркости и эффекта для вентиляторов. Проверены сохранение и загрузка данных блока, синхронизация с клиентом и выключение колец. Осталась проверка двумя игроками.

### TH-11 · Установка кулера без пасты

In review · `shartiq/th-11-dry-cooler` · В 0.83.0 можно пропустить пасту при сборке и при замене кулера. Стол предупреждает о нагреве, BIOS показывает отсутствие пасты. Сам кулер остаётся обязательным. У старых ПК с установленным кулером сохраняется прежнее охлаждение.

В тесте `TowerCoolingTest` за 60 секунд полной нагрузки на M3 с шестью Arc на 100% CPU достиг 75 °C с пастой, 93 °C без неё и 75 °C после обслуживания. GPU остался на 76 °C. В `AppSessionTest` запуск занял 4 такта при 84 °C и 7 при 85 °C. Защитное отключение при 100 °C. В Fabric отдельно проверено сохранение состояния на столе, в предмете и после загрузки блока.

### TH-12 · Камера, отвёртка, сокет CPU и защёлки RAM

In review · `shartiq/th-12-workshop` · 0.84.0. В Minecraft 26.1.2 на столе PC-06 проверены приближение камеры, затяжка винтов колёсиком и ЛКМ, ориентация CPU и обе защёлки двух планок. В выживании прошли сценарии с пастой и без неё. Отмена после первого поворота винта сохранила плату в инвентаре. Проверить одновременную сборку двумя игроками.

### TH-13 · Нанесение пасты крупным планом

In review · `shartiq/th-13-th-14-paste` · На столе игрок выбирает капли на сетке 3×3. При затяжке кулера видны распределение пасты и процент покрытия. Рисунок сохраняется после закрытия стола. Под одинаковой нагрузкой за 60 с процессор нагрелся до 75 °C при полном покрытии, 85 °C с каплей в центре и 93 °C без пасты.

### TH-14 · Запас пасты в шприце

In review · `shartiq/th-14-syringe` · Шприц уменьшен в руке и инвентаре, корпус и поршень скруглены. В шприце 16 порций. Четыре угловые точки дают полное покрытие. Списываются только новые капли после подтверждения. В Minecraft проверены остатки 16 → 12 → 8 → 4 → 0, сохранение запаса и исчезновение пустого шприца. Дополнительная паста сверх 100% не улучшает охлаждение.

### TH-15 · Крепление видеокарты

In review · `shartiq/th-15-gpu` · Две заглушки, посадка в PCIe и два винта по три оборота. В выживании проверены снятие с возвратом одной карты и повторная установка.

### TH-16 · Установка SSD M.2

In review · `shartiq/th-16-m2` · После установки платы нажать M.2, вставить SSD под углом, прижать и затянуть винт. В Minecraft проверены отмена, повторный монтаж и замена 256 ГБ → 1 ТБ → 256 ГБ с сохранением файла и серийного номера.

### TH-17 · Направление корпусных вентиляторов

In review · `shartiq/th-17-airflow` · 0.88.0 · Выбор направления, стрелки и четыре винта. В Minecraft проверено сохранение после установки ПК. В тесте CPU/GPU за 60 с на 100% оборотов при балансе 75/76 °C, только вдув 90/91 °C, только выдув 89/90 °C.

### TH-18 · Ручное подключение кабелей

In review · `shartiq/th-18-th-19-cables` · 0.92.2 · Выбрать кабель слева и нажать подсвеченное гнездо или перетащить штекер. ПКМ отменяет выбор. Наведение на подключённый кабель показывает начало (1), конец (2) и скрытый участок пунктиром.

### TH-19 · Укладка кабелей и стяжки

In review · `shartiq/th-18-th-19-cables` · 0.92.2 · Четыре цветных гнезда БП, оплётка и проходы за плату. Для смены маршрута переподключить кабель. Автосборка ведёт кабели за платой. Съёмное стекло Prism повторяет скосы рамки. В Minecraft проверены оба маршрута и снятие крышки.

### TH-20 · Инструменты сборочного стола

In review · `shartiq/th-20-th-22-th-25-tools` · Рука, две отвёртки, кисточка, шприц и фонарик на панели стола. В Minecraft проверены 12 ручных поворотов на плате, 4 клика электроотвёрткой на кулере и удаление капли без возврата пасты.

### TH-21 · Ошибки сборки и поиск неисправностей

In review · `shartiq/th-21-diagnostics` · 0.91.0 · На столе M01 показывает порядок DIMM, M02 — открытые защёлки, C01 — перекос кулера, P01–P05 и F01–F02 — пропущенные подключения TH-18. В Minecraft проверены исправления и выдача одного ПК. POST при включении и звуковые коды остаются в TH-09.

### TH-22 · Звуки и анимации монтажа

In review · `shartiq/th-20-th-22-th-25-tools` · Анимации винтов, заглушек, защёлок, крышки и проводов. При новом локальном эффекте или отмене предыдущий звук останавливается. В 0.92.0 проверена запись звуков сборки и POST через OpenAL без клиппинга.

### TH-23 · Распаковка комплектующих

In review · `shartiq/th-07-psu-models` · 0.92.5 · В 19 упаковках стоят миниатюры самих деталей с исходными текстурами. На лицевой табличке крупно указана модель, ёмкость или мощность. В Minecraft проверены инвентарные модели и распаковка всех 19 позиций за три ПКМ.

### TH-24 · Пробный запуск на столе

In review · `shartiq/th-07-workshop` · 0.92.0 · PSU / POST подключает тестовый монитор. Индикаторы, вращение вентиляторов, стартовая и пиковая мощность, исправление и повторная проверка до выдачи ПК.

### TH-25 · Быстрая и ручная сборка

In review · `shartiq/th-20-th-22-th-25-tools` · Ручная сборка по умолчанию. Быстрая автоматически крепит выбранные детали и подключает свободные разъёмы за платой. В выживании проверены отмена, повтор и выдача одного ПК в каждом режиме.

### TH-26 · Заказы компьютерного мастера

In review · `shartiq/th-07-workshop` · 0.92.0 · Заказы за 1, 3 и 24 изумруда. Диагностика и ремонт на тестовой сборке клиента, сдача реального ПК с подтверждением. Проверены все три выплаты и повторная сдача.

### BUG-01 · Смартфоны в каталоге банкомата

Planned · В 0.82.0 полный серверный тест `DriveBayTest.verify()` останавливается на `Incomplete ATM hardware catalog`. В творческой вкладке есть `pixelpc:phone_spark`, `pixelpc:phone_wave` и `pixelpc:phone_apex`, а в `AtmPrices.HARDWARE` их нет.

Уточнить с [[vobenq]] по PH-01, предусмотрена ли продажа телефонов. Если да, добавить товары и проверить покупку в выживании. Если нет, явно учесть это в ожиданиях теста. Повторить полный `DriveBayTest` на Fabric 26.1.2 и `AtmTest`.

## Planned work

Start with [[#ID-10 · Двухэтапная проверка|ID-10]] once [[vobenq]] confirms the MineMail flow. Next up for hardware is TH-07. DC-24 is the next slots task. The remaining items can move independently as dependencies clear.

### DC-23 · Four- and five-reel slots

Done under DC-06. The existing selector supports three, four and five reels.

### DC-24 · Free spins, Wild and Scatter

Define substitutions, triggers and bonus limits. Verify free spins debit nothing and each payout is recorded once.

### ID-11 · MineBank resource exchange

Agree rates with marmello (EC-07) and reconcile ATM purchases with MineBank history. Check round-trip rates, full inventories and duplicate requests against the ledger.

### OS-03 · Notification center

Extend NotificationLog with app sources, unread counts and links back to apps. Check read state, dismissal and reopening the source app.

### OS-04 · Theme store and personalization

Build on OS-02 and taskbar settings with previews, apply and restore defaults. Check that cancelling preserves the old theme and applied settings survive restart.

### FS-05 · ZIP archives

Add create and extract actions to Explorer with size and path checks. Round-trip nested folders and reject paths outside the destination.

### FS-06 · Image viewer and gallery

Reuse OS-02 image loading to browse pictures from Explorer. Check large and corrupt images, folder navigation and wallpaper selection.

### DC-25 · Poker tournaments and leaderboards

Build on DC-17 through DC-20. Define entry, elimination and tie rules. Verify reconnects, final standings and one payout per prize.

### DC-26 · Server event predictions

Wait for the team to define eligible events, result sources and cancellation rules. Review examples of settled, tied and cancelled events before implementation.

## ID-06 · MineCloud · 0.31.0

Ветка `shartiq/id-06-minecloud`. Личный диск MineID в рамках мира, ручные копии «Шахты», четыре тарифа и разовая доплата через MineBank. См. [[Что уже работает#MineCloud]].

Сборка, workstation.py и apps.ps1 прошли. Проверены квоты, повтор запроса, отказ при нехватке денег, разделение данных, чтение после перезапуска, подтверждение тарифа и проверка файла «Шахты».

В игре проверить два ПК и два MineID. Скопировать заметку, открыть её на другом ПК под тем же логином и убедиться, что второй аккаунт её не видит. Проверить доплату с Basic до Plus, корзину и восстановление «Шахты» на тестовом клиенте.

## ID-05 · Съёмные HDD и SSD · 0.30.0

Ветка `shartiq/id-05-drives`. В системном блоке и моноблоке появился слот для диска. Четыре модели, проверка свободного места на сервере, копирование файлов между дисками и поиск. См. [[Что уже работает#Съёмные диски]].

Сборка, workstation.py и apps.ps1 прошли. В отдельном запуске Fabric с тестовым модом DriveBayTest проверены регистрация, установка, сохранение блока, загрузка и перестановка всех моделей.

Осталось проверить в клиенте два ПК в одном мире. Скопировать файл на HDD, выключить ПК, извлечь диск и прочитать на втором ПК после перезахода. Повторить с SSD. При заполнении проверить корзину и отказ записи без потери исходника. Проверить выпадение диска при разрушении блока.

## FS-01 · Общий диск · 0.29.0

Ветка `shartiq/fs-01-explorer` включает локальные версии до 0.28.0. Drive сохраняет текст перед операцией с другим объектом. Minecord передаёт успешно сохранённое изменение читателям того же монитора. Apps и DesktopTools обновляют документ, проводник, рабочий стол и результаты поиска. Личные и гостевые файлы остаются на клиенте.

Сборка, `src/test/apps.ps1` и `src/test/workstation.py` прошли. SharedDriveTest воспроизводил потерю текста при создании папки до автосохранения. Теперь он проверяет совпадение дисков после изменений, подключение после очистки корзины и запрет записи у читателя.

Проверка в игре на двух клиентах Fabric 26.1.2

1. На одном мониторе войти за А, затем за Б. У Б общий диск должен открыться только для чтения. Открыть одну заметку у обоих.
2. У А изменить текст и сразу создать папку. У Б проверить текст и ярлык папки. Открыть её у Б, перенести в корзину у А. Проводник Б должен вернуться в корень.
3. У Б открыть поиск, у А восстановить папку. Проверить обновление поиска. Открыть у Б «Личные» и убедиться, что сохранение у А не переключает диск Б.
4. Закрыть ПК у А и заново открыть у Б. Проверить запись, затем сохранность после перезапуска мира и изоляцию соседнего ПК.

## ID-04 · Банкомат · 0.28.0

Ветка `shartiq/id-04-minebank`. AtmBlock и AtmScreen открывают терминал. AtmSession проверяет сеанс, режим игры и ячейку. AtmPrices задаёт расценки в сотых долях эмера, AtmSale возвращает ресурсы при отказе, MineBank сохраняет баланс и историю. Операция выполняется в серверном тике с синхронным сохранением банка. Файлы инвентаря Minecraft и банка сохраняются отдельно, аварийное отключение сервера во время сделки не проверено.

Сборка и тесты `src/test/apps.ps1`, `src/test/workstation.py` прошли. AtmTest сверяет 64 позиции с клиентским JAR, проверяет расценки, повтор запроса, отказ записи, ограничение кошелька и перезапуск. Инвентарь в автотесте имитируется.

В Fabric поставить банкомат, открыть ПКМ, проверить вход и регистрацию. В выживании продать 32 дубовых бревна из 64, получить 3,20 Ɛ и убедиться, что осталось 32. Проверить отмену продажи алмаза, закрытие при удалении блока и баланс на другом ПК после перезапуска мира.

## ID-04 · Профессии · 0.27.0

Ветка `shartiq/id-04-minebank`. Семь новых мини-игр, три прежние работы и десять уровней. Прохождение проверяет сервер через WorkShift. ShiftPanel отвечает за ввод, анимацию, звук и локальный таймер сортировки. Лимит между выплатами и ставка проверяются на сервере. См. раздел «Мини-игры профессий» в README.

Сборка, `src/test/apps.ps1` и `src/test/workstation.py` прошли. WorkShiftTest решает 1 400 полей. BankServicesTest проверяет выплаты и сохранение прогресса десяти профессий. В Fabric проверить звук и подсветку нот, управление при изменении размера окна, повторную попытку, повышение после пятого задания и баланс после смены ПК.

## ID-04 · MineBank 2.0 · 0.26.0

Ветка `shartiq/id-04-minebank`. Правила профессий и цены находятся в BankRules, серверные операции с картами и вкладами в BankServices. MineBank сохраняет покупку вместе со списанием. Старые записи 0.25.0 читаются с нулевыми значениями новых полей. Описание интерфейса и наград в README.

Сборка, `src/test/apps.ps1` и `src/test/workstation.py` прошли. BankServicesTest проверяет запрет платежа, повторную отправку, выдачу товара, срок вклада, уровни профессий и изоляцию MineID. BankAppTest проверяет переход от покупки к выпуску карты и подтверждение вклада.

В игре проверить переходы из калькулятора и Steamine к оплате, переключение тем, заморозку одной из двух карт, работу таймеров и повторный вход на другом игровом ПК. Проверить, что смена MineID скрывает покупки первого пользователя.

## ID-04 · MineBank · 0.25.0

Ветка `shartiq/id-04-minebank` включает ID-03. Правила первой версии и путь к данным описаны в разделе MineBank в README. Клиент в `client/apps/minebank/App.java`, сервер в `MineBank.java`, проверка сеанса в `Minecord.java` и `MineIdStore.java`. Операции выполняются последовательно, сервер проверяет версию кошелька и заменяет общий файл целиком. Для больших миров стоит измерить задержку записи по мере роста числа кошельков.

Сборка, `src/test/apps.ps1` и `src/test/workstation.py` прошли. Осталась проверка на двух клиентах Fabric 26.1.2.

1. Игрок А получает 10 Ɛ и решает пример. Проверить 12 Ɛ в MineBank и Steamine. Смена MineID того же игрока не сбрасывает таймеры.
2. Отправить 1,25 Ɛ игроку Б с пустым кошельком. У А останется 10,75 Ɛ, у Б появится 1,25 Ɛ. Проверить уведомление, историю и баланс Steamine у Б.
3. Выйти за Б, повторить перевод, перезапустить сервер. Проверить обе истории, баланс, доступ к «Шахте» и блокировку банка при локальном входе.

## ID-03 · Серверная библиотека Steamine · 0.24.0

Ветка `shartiq/id-03-licenses`. Minecord проверяет сеанс, MineIdStore по очереди обрабатывает запросы. GameLibrary хранит баланс в сотых долях эмера и лицензию «Шахты» в `mineid/libraries/<UUID>.txt` внутри мира. Профиль Steamine, установка и прогресс остаются локальными. Пополнений, переводов и платных игр в этой версии нет.

Сборка, `src/test/apps.ps1` и `src/test/workstation.py` прошли. Проверка в Fabric 26.1.2 на клиенте и сервере одной версии ещё предстоит.

1. Войти в MineID A на первом ПК, в Steamine добавить бесплатную «Шахту», установить и запустить.
2. Войти в MineID B на том же ПК с тем же профилем Steamine. До получения лицензии игра недоступна в библиотеке, поиске и «Пуске».
3. На втором чистом ПК открыть MineID A. Проверить наличие игры и необходимость установки. Нажать «Обновить MineID».
4. Перезапустить сервер, вернуться на первый ПК под A. Проверить запуск без повторного добавления. Через локальный вход проверить прежнюю библиотеку.

## FS-01 · Два файла на одном ПК

1. Проследи путь от Ctrl+E в `client/DesktopScreen.java` до `client/apps/notes/Notes.java`. Найди, как сейчас определяется устройство и сохраняется заметка.
2. Сделай список локальных текстовых файлов. Старую заметку покажи первым документом без потери содержимого. Дай создать второй, открыть и сохранить его через заметки.
3. Проверь, что при открытии второго ПК его список независим, после перезахода оба файла первого ПК сохранились, а гостевые изменения исчезли.

**Зависимости.** Можно начать с теста хранения. Сохрани действующие правила доступа. Облачные файлы и накопители ID-05 и ID-06 идут отдельно.

## ID-10 · Двухэтапная проверка

С Вовой выбрать действия и способ подтверждения. Согласовать с [[vobenq]] список чувствительных действий. Для первого сценария предложены вход с нового ПК и перевод в MineBank. После основного входа запрашивать одноразовый код MineMail, привязанный к игроку и действию. Для независимого второго фактора потребуется отдельный канал, поскольку почта доступна в том же сеансе MineID.

Опорные файлы — `MineIdStore.java`, `MineMail.java`, `Minecord.java`, `MineBank.java`.

**Проверка.** Проверить отмену, истечение срока и повтор кода. Код другого игрока или другой операции не подходит. Доступ к своей почте не требует кода из неё же.

## FS-02 · MineDisk file sharing

Branch shartiq/fs-02-minedisk. Explorer opens MineDisk on the MineCloud volume. Select a text file and enter a MineID or MineMail address. Access applies to that version only. The owner can revoke access and recipients can save a copy in the current cloud folder. The MineID worker stores grants under mineid/minedisk.properties.

MineDiskTest covers three independent accounts, persistence, revocation, quota and changing the source. SharingTest covers clicks, confirmation, delayed replies and duplicate names. In multiplayer, sign into two different MineIDs, refresh the incoming list, save a copy, revoke the grant and check that the original is no longer downloadable.

## Дальше

- Согласовать с [[marmello]] первый платный товар и его цену.
- Поддерживать общие интерфейсы приложений и согласовать с [[malyxon]] чтение характеристик ПК. См. [[MineID и покупки]] и [[Как добавить приложение]].

## Рабочий стол · Проверка 0.21.0

Коммиты `32d1541` и `c392a71`. WindowLayout хранит положение окон, DesktopTools и QuickSearch отвечают за календарь и поиск. В Apps добавлен перенос файлов на значок папки. DesktopToolsTest проверяет поиск на разных дисках, перемещение, конфликт имён и восстановление окон.

В клиенте проверить Ctrl+K, Tab, открытие вложенного документа, щелчок по часам, перенос файла мышкой, повторный вход и Ctrl+стрелки. См. [[Что уже работает#Поиск и календарь]].

## Рабочий стол · Проверка 0.20.0

Коммит `e0eb366`. В Apps и AppSession добавлены окна поверх друг друга. WindowFrame рассчитывает размеры, положение и координаты ввода. Пройдены WindowFrameTest и AppSessionTest. В клиенте проверить клики после масштабирования, прокрутку Mineium, переключение окон на панели и привязку к краям. См. [[Что уже работает#Управление окнами]].

## FS-01 · Проверка 0.19.0

Коммит `b02ea67` добавил восстановление файлов и папок, перемещение в корзину мышью и меню по ПКМ. Автотесты проверяют совпадения имён, удалённого родителя, восстановление после перезапуска и очистку. В игре проверить перетаскивание файла на корзину, отмену подтверждения и возврат папки с другого клиента. См. [[Что уже работает]].

## FS-01 · Проверка 0.18.0

14 декабря 2026 · `2e3a438` и `21e02d3`. Файлы и папки корня видны на рабочем столе. Раскладка ярлыков хранится в ShortcutGrid. Серверный диск обслуживают Drive, DiskPacket и Minecord. Прежний локальный диск доступен через «Личные». См. [[Что уже работает]].

Сборка, тесты приложений, SharedDriveTest, ShortcutGridTest, workstation.py и инициализация Fabric прошли. В клиенте проверить обмен местами двух ярлыков, повторный вход, создание файла через ПКМ, чтение вторым игроком и изоляцию личного диска. Второй игрок получает снимок, для записи нужно открыть монитор заново после выхода первого.

## История 0.17.0

14 декабря 2026 · 0.17.0 · `2d72e81` и `a54c68f`. Хранилище в `client/apps/notes/Notes.java`, проводник в `client/apps/files/App.java`. Обе вкладки работают с одним диском текущего рабочего стола. Привязку выполняет Apps. Инструкция — [[Что уже работает]].

Сборка, apps.ps1 и workstation.py прошли. NotesTest проверяет миграцию, два ПК, гостя, повреждение и отказ записи. ExplorerTest проверяет клики, переименование, перенос и подтверждение удаления.

Осталась проверка в клиенте. Открой старую заметку на ПК A, создай папку и второй документ, сохрани текст и перезайди. Проверь оба текста. На ПК Б файлы A не должны появиться. В гостевом режиме создай файл, выйди и войди гостем снова. Файл должен исчезнуть.

## 14 декабря 2026 · Системная панель 0.22.0

Коммит `28b7a0f`. Добавлены раскладка Windows, карточка Wi-Fi, дата, локальный звук, центр уведомлений и оформление. Управление описано в [[Что уже работает]]. Сеть и роутеры пока в [[Сеть и умный дом]].

В клиенте проверить смену ENG, RUS и UKR через Win + Пробел, открытие журнала при входящем сообщении, режим «Не беспокоить», восстановление громкости после гостевого сеанса и анимацию окон при разном масштабе GUI.

## ID-09 · Отдельный кошелёк Steamine

Ветка `shartiq/id-09-steamine-wallet`. Кредит магазина хранится по MineID отдельно от счёта банка. Списание и зачисление фиксируются вместе в bank.dat. Проверки MineBankTest и SteamineTest покрывают повтор команды, сохранение, изоляцию, подтверждение и покупку. В клиенте проверить меню пополнения и изменение баланса на двух ПК.

## DC-01 и DC-02 · Dime Casino

DC-01 — `36665f8`, ветка `shartiq/dc-01-shell`. DC-02 — `shartiq/dc-02-lobby`. Ветка собрана от origin/main. В локальную версию 0.40.0 включены предыдущие обновления Mine-OS. Каталог, настройки и избранное проверены LobbyTest. В клиенте проверить обе ширины меню, ввод кириллицы, звук, анимации, возврат из карточки и прокрутку при разном масштабе GUI.

Следующие этапы — идентификация и кошелёк. Сейчас приложение не подключается к банку и не запускает раунды.

## DC-03 · MineMail и перенос Dime в Mineium

Ветка `shartiq/dc-03-minemail` продолжает DC-02. Версия ветки 0.41.0-dc03, локальная сборка 0.41.0 сохраняет предыдущие обновления. Серверный реестр хранится в `mineid/minemail.properties` внутри мира. Коды живут в памяти сервера. MineMailTest проверяет адреса, изоляцию, лимиты, одноразовые коды и повторное открытие реестра. В клиенте проверить последовательность из README, ввод с клавиатуры и переходы в обе стороны между сайтами.

## DC-04 · Кошелёк Dime

Ветка `shartiq/dc-04-wallet` продолжает DC-03. Ветка собирается как 0.42.0-dc04, локальная сборка 0.42.0 включает предыдущие обновления. После регистрации через MineMail доступно одностороннее пополнение. MineBank хранит суммы в сотых долях эмера и фиксирует оба остатка с журналами одной заменой bank.dat. MineMailTest проверяет повтор запросов, недостаток средств, историю и перезапуск. LobbyTest проверяет формат суммы. В игре перевести 1,25 Ɛ и сверить историю Dime и MineBank, затем открыть кошелёк с другого ПК под тем же MineID.

## DC-05 · Slots

Ветка `shartiq/dc-05-slots`, версия 0.44.0. Правила и выплаты приведены в README. В игре проверить переключение ставок, отключение анимации и звука, закрытие окна во время вращения и совпадение результата с историей после входа.

## UI-01 · Главная Mineium, панель задач и BiMine

Ветка `shartiq/ui-01-mineium`, версия 0.44.1 включает DC-05. Проверить ряд сервисов, четыре ссылки справки и выбор цвета панели через настройки. Кнопка OS возвращает системную тему. На форме BiMine дождаться обновления котировок и проверить, что кнопка сохраняет текст и открывает проверку суммы без отправки перевода.

## REL-01 · Mine-OS 0.53.0

Branch shartiq/rel-01-integration combines DC-14 with vobenq/mu-07-publish. Check MineMail refresh and Dime audio when switching tabs. Use the same build on both clients and the server.

## OS-01 · Task Manager

Branch shartiq/os-01-task-manager. Check CPU and GPU estimates, RAM, switching and closing tasks on different PC configurations.

## UI-04 · Desktop and Explorer context menus

Branch shartiq/ui-04-context-menu. Check file actions, bin confirmations and keyboard navigation.

## OS-02 · Local image wallpapers

Branch shartiq/os-02-wallpaper. Import PNG and JPEG, reopen the desktop and test guest isolation.

## DC-15 · Server-side Texas Hold'em

Branch shartiq/dc-15-holdem. Verify hand rankings, heads-up blinds, replay protection and split pots.

## DC-16 · Animated Texas Hold'em table

Branch shartiq/dc-16-poker-table. Test the sixth lobby tile, card animations, adjustable raises and a new tournament.

## DC-17 · Private multiplayer poker rooms

Branch shartiq/dc-17-rooms. Verify invite codes, turn ownership, hidden cards, timeouts and reconnection.

## DC-18 · Emer poker reservations and payouts

Branch shartiq/dc-18-payouts. Verify atomic entry, timeout settlement, statistics and interrupted hand recovery.

## DC-19 · Poker bot styles and difficulty

Branch shartiq/dc-19-poker-bots. Check practice difficulty, hidden information, bluff summaries and player-only private rooms.

## DC-20 · Poker statistics and replays

Branch shartiq/dc-20-poker-history. Verify separate training and Emer records, per-seat visibility, street navigation, pagination and restart recovery.

## DC-22 · Slot auto spin

Branch shartiq/dc-22-auto-spin. Verify 10, 25 and 50 spin series, pending requests, stop controls and early exit.

## DC-21 · Crash final multiplier after cashout

Branch shartiq/dc-21-crash-stop. Check early cashout, the cap, private live rounds and legacy history.

## UI-05 · Mineium account and service launcher

Branch shartiq/ui-05-services. Check avatar updates, service navigation, MineDisk, local map and scroll dismissal.

## FS-04 · Explorer search

Branch shartiq/fs-04-search. Search the active drive with Ctrl+F. Verify name and text filtering, alphabetical and size order, opening a result or its location, and exclusions for trash and other drives.

## FS-03 · Notes editor

Branch shartiq/fs-03-editor. Test mouse selection, keyboard navigation, cut and paste, wrapped lines, undo and redo. Verify that changing files resets the edit history and read-only viewers cannot modify a note.

## UI-03 · Desktop marquee selection

Branch shartiq/ui-03-marquee. Apps and ShortcutGrid handle selection and group placement. Hold the left mouse button on empty desktop space and drag in any direction. Draw a translucent rectangle from the press position to the cursor. Highlight intersecting shortcuts, files and folders live. Release to keep the selection. Click blank space to clear it and press Esc during a drag to cancel. Preserve single-item dragging, window controls and taskbar clicks. Check all four drag directions, empty rectangles and multiple GUI scales.

## DC-14 · Dime effects

Branch `shartiq/dc-14-effects`, version 0.52.0. Check payout timing, particles, sound and counters in all five games.

## DC-13 · Dime withdrawals

Branch `shartiq/dc-13-withdraw`, version 0.51.0. Compare both journals after partial and full withdrawals.

## DC-12 · Dime profiles

Branch `shartiq/dc-12-profile`, version 0.50.0. Check records, net profit and sessions.

## DC-11 · Roulette

Branch `shartiq/dc-11-roulette`, version 0.49.0. Verify the wheel, chip total, table intersections and history.

## DC-10 · Blackjack

Branch `shartiq/dc-10-blackjack`, version 0.48.0. Verify deals, doubling and hand recovery.

## DC-08 · Plinko

Branch `shartiq/dc-08-plinko`, version 0.47.0. Check nine layouts, bouncing, all-in and history.

## DC-09 · Bet controls and Crash ×1000

Branch `shartiq/dc-09-stakes`, version 0.46.0. Check amount entry, all-in, doubling and halving.

## DC-07 · Crash

Branch `shartiq/dc-07-crash`, version 0.45.0. Check chart, payout and history after reconnecting.
