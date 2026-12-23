[English](README.md) | **Русский**

# mcfriend-advanced

[![CI](https://img.shields.io/github/actions/workflow/status/otternetwork/mcfriend-advanced/ci.yml?branch=otter&style=for-the-badge&logo=githubactions&logoColor=white&label=CI)](https://github.com/otternetwork/mcfriend-advanced/actions/workflows/ci.yml)
[![CodeQL](https://img.shields.io/github/actions/workflow/status/otternetwork/mcfriend-advanced/codeql.yml?branch=otter&style=for-the-badge&logo=github&logoColor=white&label=CodeQL)](https://github.com/otternetwork/mcfriend-advanced/actions/workflows/codeql.yml)
[![Issues](https://img.shields.io/github/issues/otternetwork/mcfriend-advanced?style=for-the-badge&logo=github&logoColor=white&label=Issues)](https://github.com/otternetwork/mcfriend-advanced/issues)
[![Stars](https://img.shields.io/github/stars/otternetwork/mcfriend-advanced?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=E3B341)](https://github.com/otternetwork/mcfriend-advanced/stargazers)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.20.1-52A535?style=for-the-badge&logo=minecraft&logoColor=white)](#цели-сборки)
[![Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge-E0A575?style=for-the-badge)](#цели-сборки)
[![License](https://img.shields.io/badge/License-Non--commercial-8A2BE2?style=for-the-badge)](LICENSE)

> **Один Боря на сервер, и так и останется.** Этот форк обещает сохранить одного общего Борю на весь сервер: один
> дом, один мешок, одно дерево навыков, и взаимодействовать с ним может любой игрок. Так лучше всего играть
> компании друзей, которая живёт одним домом. Если нужен свой Боря у каждого игрока, это уже умеют другие моды про Борю.

Это форк otternetwork от **mcfriend-advanced** команды [Sollarix Software](https://github.com/Sollarix-Software) —
развития мода **«Боря»** (mcfriend) для Minecraft. Один общий код мода и обёртки
под Fabric, Forge и NeoForge для 1.21.1, а также ветка для 1.20.1 (Forge и NeoForge).

Проект некоммерческий: по условию автора мод не монетизируется.

## Скачать

<p>
  <a href="https://github.com/otternetwork/mcfriend-advanced/releases/latest">
    <img alt="Скачать" height="60" src="https://img.shields.io/badge/%E2%AC%87%20%D0%A1%D0%BA%D0%B0%D1%87%D0%B0%D1%82%D1%8C-%D0%BF%D0%BE%D1%81%D0%BB%D0%B5%D0%B4%D0%BD%D1%8E%D1%8E%20%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8E-2ea44f?style=for-the-badge">
  </a>
</p>

Выбери файл под свою игру, например `mcfriend-…-1.20.1-forge.jar` для Minecraft 1.20.1 с Forge, и положи его в
папку `mods`.

Этот форк выпускает Minecraft 1.21.1 (Fabric, Forge, NeoForge) и 1.20.1 (Forge, NeoForge). Для 1.16.5 бери
[релизы Sollarix](https://github.com/Sollarix-Software/mcfriend-advanced/releases): код 1.16.5 здесь - их, и
изменений этого форка в нём нет.

## Откуда проект

- Оригинальный мод «Боря» создал **DoNila** (канал мода — [t.me/mcfriend_borya](https://t.me/mcfriend_borya)).
- Порт на общий код и лоадеры — [norwenkenji/mcfriend](https://github.com/norwenkenji/mcfriend)
  (теперь [noctivvv/mcfriend](https://github.com/noctivvv/mcfriend)).
- Улучшения QoL, баз и интерфейса — [Kenshelent/mcfriend](https://github.com/Kenshelent/mcfriend).
- [Sollarix-Software/mcfriend-advanced](https://github.com/Sollarix-Software/mcfriend-advanced) продолжает
  порт norwenkenji вместе с изменениями Kenshelent (его история git начинается с кода norwenkenji). Его развивает
  **MrHelenberg** ([Sollarix Software](https://github.com/Sollarix-Software)) с помощью других участников.
- **Этот репозиторий**, [otternetwork/mcfriend-advanced](https://github.com/otternetwork/mcfriend-advanced), —
  форк mcfriend-advanced от Sollarix на GitHub. Его собирают и проверяют для сервера друзей на Forge 1.20.1 с одним
  общим Борей. Ветка `otter` — это `main` от Sollarix плюс изменения ниже; `main` от Sollarix регулярно вливается
  сюда, а исправления отправляются обратно в Sollarix как pull request-ы.
- История, авторство и все кредиты сохранены.

## Что есть сверх версии Sollarix

То, что есть только в этом форке. Исправления ошибок предлагаются Sollarix; когда Sollarix что-то принимает, оно
переезжает в следующий раздел. Интеграции с модами ниже развиваются здесь.

- **Старое имя команды:** `/боря очнись` по-прежнему работает рядом с `/borya wakeup`.
- **Для владельцев серверов:** строка в логе при запуске называет точную сборку.

### Интеграции с другими модами (Minecraft 1.20.1, Forge и NeoForge)

Сделаны для нашей сборки модов; каждая включается сама, только если этот мод установлен. В сборках для 1.21.1 их
пока нет.

- **Хранилища:** железные сундуки (Iron Chests) и бочки - везде домашнее хранилище Бори; ещё он пользуется Storage
  Drawers (только ящиками, где уже лежит этот предмет, с учётом замков и улучшения «пустота»), пространственным
  хранилищем Occultism и поставленными рюкзаками Sophisticated Backpacks. Вещи переносятся только кодом самих модов,
  поэтому ничего не дублируется и не пропадает; сундуки-ловушки и запертые хранилища он не трогает.
- **Борю не поймать:** банка Ars Nouveau, камень душ Occultism, квантовый ловец Forbidden & Arcanus и улучшение
  «ловец мобов» Sophisticated Backpacks больше его не забирают.
- **Магия:** боевые заклинания игроков его минуют, а лечение и усиления доходят (Ars Nouveau, Iron's Spells); жрецы
  Iron's его лечат; призванные существа, фамильяры и приручённые волки игроков - свои, а не враги, и не нападают на
  него; Blood Magic не может принести его в жертву.
- **Шахта и инструменты:** он копает модовую руду и породу в своей шахте и несёт модовую руду домой (опасные блоки
  вроде stella arcanum не трогает); узнаёт инструменты и броню Tinkers' Construct и Forbidden & Arcanus и
  пользуется ими, а сломанный инструмент Tinkers считает сломанным.
- **Деревья:** деревья tomCraft считаются деревьями; волшебные саженцы Сумеречного леса он никогда не сажает.
- **Миры и перемещения:** любой портал для него опасность, которую он обходит; моды не утащат его в другой мир, а
  если он там всё же окажется, сам вернётся домой. С Waystones он идёт с тобой через камень в том же мире, если идёт
  за тобой. С TeleportCraft: `/tpa borya` (и `/borya tp`) переносит тебя к нему, `/borya come` зовёт его к тебе, и
  после этого работает `/back`.
- **Curios:** у него есть слоты кольца, ожерелья и талисмана, и он надевает подаренное украшение; пункт колеса
  «Сними украшения» возвращает его.
- **Карта и подсказки:** его дом отмечен на карте JourneyMap; Jade показывает, что он делает, его сытость и настроение.
- **Стройка:** блоки, поставленные жезлом Building Wands, защищены так же, как поставленные руками; земля, песок и
  гравий, которые ты насыпал, не считаются «тут игрок построился».
- **Прочее:** он обходит ловушки с кольями tomCraft, никогда не выбрасывает рюкзаки и шалкеры, магниты не тянут
  вещи, которые он сейчас поднимет, точка `/sethome` TeleportCraft помогает ему найти дом, отладочные предметы
  скрыты в JEI, и у него есть новые реплики (дерево срублено разом, его перенесли заклинанием, некоторые постройки
  Additional Structures).

## Что Sollarix добавил сверх порта norwenkenji

Большую часть сделал MrHelenberg (Sollarix Software). Пункты с пометкой *(otternetwork)* сделаны в этом форке и
приняты в Sollarix.

- **Боря говорит на твоём языке:**
  - английский — перевод Serj-Kir из [mcfriend-remake](https://github.com/Serj-Kir/mcfriend-remake), на всех
    версиях; а также французский, португальский, немецкий, китайский и японский;
  - на сервере каждый игрок слышит Борю на своём языке;
  - переведено больше его реплик и сообщений *(otternetwork)*.
- **Новые ветки навыков:**
  - садоводство и животноводство;
  - больше места в мешке и стройка, теперь отдельная ветка «Строительство»;
  - первая помощь и возвращение за твоими вещами после смерти;
  - навыки можно покупать на сервере Forge 1.20.1 *(otternetwork)*.
- **Боря замечает больше:**
  - разные виды урона, зелья (в том числе взрывные и оседающие), пластинки, фейерверки и вагонетки с ТНТ;
  - принимает кивок или покачивание головой как ответ на свой вопрос;
  - реагирует на PatPat и пинги, носит факел в темноте;
  - катается с тобой в лодке, ест в лодке и пережидает дождь под крышей.
- **Внешний вид:** 3D-хвост и встроенные кошачьи окраски.
- **Удобство:**
  - экран настроек (открывается и из настроек Minecraft) и короткая настройка при первом входе; на сервере
    настройки, которые решает сервер, скрыты *(otternetwork)*;
  - Боря виден в списке игроков (`Tab`), и есть история того, что он говорил;
  - команды на английском (`/borya ...`);
  - на 1.21.1 он отвечает на сообщения в чате, обращённые к нему.
- **Работает с другими модами** (только если этот мод установлен; некоторые только на отдельных версиях):
  - природа и хозяйство: Dynamic Trees (рубит их у основания), Farmer's Delight, Serene Seasons, Naturalist,
    Alex's Mobs, Weather2;
  - безопасность: обходит механизмы Create и ловушки SecurityCraft, держится подальше от драконов Ice and Fire,
    следит за кислородом Ad Astra, реагирует на From The Fog, Zombie Awareness и Tough As Nails;
  - бой: дальность оружия Better Combat, Combat Roll, оружие TaCZ (первый этап, по умолчанию выключено);
  - склад и переноска: сеть Applied Energistics 2 как домашний склад, туши Butchercraft, Carry On (ты носишь
    Борю, он носит сундуки);
  - веселье и голос: Emotecraft, фото Exposure, Simple Voice Chat и Plasmo Voice.
- **Возможности Kenshelent на Forge 1.20.1:** перечисленное ниже сначала пришло в Sollarix только на 1.21.1.
  otternetwork перенёс это на Forge 1.20.1, MrHelenberg добавил свои исправления, а otternetwork исправил то, что
  нашлось при проверке в игре.
- **Исправления** (выборочно):
  - из полного мешка ничего не пропадает: вещи, которые не влезают в особую ячейку, остаются *(otternetwork)*,
    предложенный инструмент не стоит Боре его стаков, а одолженные инструменты возвращаются тем, кто их дал;
  - голодный Боря с полным мешком освобождает место под еду, а не голодает рядом с ней *(otternetwork)*;
  - домашние бочки работают для руды, лишнего и еды *(otternetwork)*;
  - он вылезает из норы, когда злые не могут до него добраться *(otternetwork)*;
  - он находит кровать в новом доме *(otternetwork)*;
  - `/time set day` больше не заставляет его думать, что идёт первый день мира *(otternetwork)*;
  - в своей шахте факелы висят на стенах, а не на ступенях и не на блоках, которые он сейчас вскопает, и он не
    замирает на аварийной лестнице, когда ломается кирка или идёт дождь *(otternetwork)*;
  - молчавшие реплики снова звучат, а его речь держится над строкой действий *(otternetwork)*;
  - игрок с другой версией мода не может зайти и получить глюки *(otternetwork)*;
  - файл настроек не портится при падении игры;
  - окно Бори (`H`): голова не дёргается с Entity Culling, а текст расстояния чёткий при любом масштабе интерфейса
    *(otternetwork)*;
  - «Выведи нас домой»: лестница из пещеры доходит до настоящей земли, в том числе в дождь, и не замуровывает
    игрока; если по дороге в Борю стреляют, он бежит к тебе, а не уходит домой один *(otternetwork)*;
  - с полным мешком он больше не ходит туда-сюда за тем, что ему некуда положить *(otternetwork)*;
  - время, добавленное `/time add`, засчитывается ему как прожитое, а скачок часов через `/time set` - нет
    *(otternetwork)*;
  - «Активный поиск» и «Пассивное отслеживание» в колесе показывают, включены ли они сейчас *(otternetwork)*;
  - лог сервера потише *(otternetwork)*.

Изменения Kenshelent (из форка Kenshelent):

- **Встроенный `borya-glow`:** пассивный локатор-указатель, активный поиск с подсветкой Бори
  и экран настроек прямо в моде, отдельный аддон не нужен.
- **Умная система баз (Дом / Времянка / Старые дома):**
  - Боря сам распознаёт открытую **времянку** (верстак + сундук/бочка/кровать), закрывает её
    при сносе и отличает походный лагерь от переезда.
  - Архив **старых домов**: автодетектор не тянет Борю в заброшенную базу, а при обживании
    нового дома со стенами Боря сам спрашивает о переезде.
  - Базу можно назначить вручную: `R` → **Дом… → «Это наш дом»** (нужен хотя бы верстак;
    без стен ворчит, но принимает). Зона подстраивается под сундуки, бочки и кровати.
  - Поддержка **бочек** для складывания лута.
  - **`F9`** — 3D-показ зон: зелёный — дом, оранжевый — времянка, красный — старый дом.
- **Единое круговое меню на `R`:** 3D-моделька Бори в центре (клик открывает окно `H`),
  кнопка **«Навыки»** со счётчиком `(+N)`, пункты по папкам **«Действие…»**
  (внутри **«Отслеживание…»**), **«Поручения…»**, **«Дом…»**. Убран зависавший вопрос
  *«Отдай / Пусть лежит»* про дрова.
- **Оживление Бори в выживании:** ПКМ по лежащему Боре или `R` → **«Воскресить»** —
  снимает у игрока 1 сердце и поднимает Борю с 2 сердцами и 20% сытости.
- **Меньше спама о навыках:** вместо постоянной надписи Боря сам говорит о новом очке
  и редко (раз в 6–10 минут) напоминает, если оно не потрачено.
- **Фикс превью `H`:** нет тряски модели и головы (в том числе с `EntityCulling`),
  исправлен синий канал цвета неба.

## Языки

Интерфейс и реплики Бори выбираются по языку игрока: русский (`ru_*`) получает русский, английский
(`en_us`, `en_gb` и другие `en_*`) — английский. Под другие языки код готов: перевод ищется по коду языка
(`fr_fr` → `fr`, `pt_br` → `pt`…), а чего в нём нет, показывается по-английски, затем по-русски.
На сервере и в игре по сети язык у каждого игрока свой: один и тот же Боря говорит каждому игроку на его языке.
Подробности и как добавлять тексты — в [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md#5-тексты-и-перевод). Английский перевод
сделал **Serj-Kir** в [mcfriend-remake](https://github.com/Serj-Kir/mcfriend-remake).
Английский есть на всех сборках: 1.21.1, 1.20.1 и 1.16.5.

## Как устроен репозиторий

**Один общий код мода, много обёрток под лоадеры.** Логика Бори (сознание, память, навыки,
стройка, окно, камера) живёт в `common/` и не знает, на каком лоадере её запустили.
Лоадер знает только тонкий слой в `loaders/`, который реализует шесть интерфейсов платформы.

Правило одной строки: **в `common/` нет ни `net.fabricmc`, ни `net.minecraftforge`,
ни `net.neoforged`**. Это проверяет задача `checkCommonPurity` в каждой сборке:
нарушение валит сборку.

### Цели сборки

| Цель | MC | Лоадер | Папка | Java |
|---|---|---|---|---|
| `common` | 1.21.1 | — (нейтральный код) | `common/` | 21 |
| Fabric 1.21.1 | 1.21.1 | Fabric Loader 0.16.14, API 0.116.15 | `loaders/fabric-1.21.1/` | 21 |
| Forge 1.21.1 | 1.21.1 | Forge 52.1.20 | `loaders/forge-1.21.1/` | 21 |
| NeoForge 1.21.1 | 1.21.1 | NeoForge 21.1.209 | `loaders/neoforge-1.21.1/` | 21 |
| Forge 1.20.1 | 1.20.1 | Forge 47.4.28 | `versions/forge-1.20.1/forge/` | 17 |
| NeoForge 1.20.1 | 1.20.1 | NeoForge 47.1.106 | `versions/forge-1.20.1/forge/` (`-Ploader=neoforge`) | 17 |
| Fabric 1.16.5 | 1.16.5 | Fabric Loader 0.16.9, API 0.42.0+1.16 | `versions/1.16.5/fabric/` | 21 |
| Forge 1.16.5 | 1.16.5 | Forge 36.2.39 | `versions/1.16.5/forge/` | 8 |

Сборки 1.16.5 этот форк не выпускает; код 1.16.5 остаётся таким, как у Sollarix, и по-прежнему собирается в CI.

У 1.20.1 **своя копия** общего кода (`versions/forge-1.20.1/common/`): API 1.20.1 и 1.21.1
расходятся слишком сильно для одной папки. Расхождение описано
в [`versions/forge-1.20.1/DELTA.md`](versions/forge-1.20.1/DELTA.md).

У 1.16.5 тоже своя копия (`versions/1.16.5/common/`) на два лоадера: Fabric собирается
`gradlew build` на JDK 21, Forge — конвейером `versions/1.16.5/build.ps1` (транспайл в Java 8,
ремап yarn→MCP, `reobfJar`). Подробности — [`versions/1.16.5/DELTA.md`](versions/1.16.5/DELTA.md).

Реплики (`lines/`, переводы `lines_<код>/`) и переводы (`lang/`) у всех версий общие и лежат только в корневом
`common/src/main/resources`: сборки 1.20.1 и 1.16.5 подтягивают их сами. Если версии нужен свой
вариант файла, он кладётся по тому же пути в `versions/*/common/src/main/resources` и перекрывает общий.

### Структура

```
common/                        общий код мода для 1.21.1
  src/main/java/net/donila/friend/
    platform/                  SPI: Platform, Registry, Network, Events, Client, ClientOnly
    entity/ mind/ skills/ task/ home/ place/ talk/ diary/ ...
    client/                    окно, камера, спрайты, миксины клиента
  src/main/resources/          ассеты, mcfriend.mixins.json, mcfriend.client.mixins.json

loaders/
  fabric-1.21.1/               вход, твики, сеть, события, реестр
  forge-1.21.1/                официальные имена Mojang, без reobf
  neoforge-1.21.1/             миксины объявляются в neoforge.mods.toml

versions/
  forge-1.20.1/                common/ + forge/ + probe/ (поиск несовместимостей с API 1.20.1)
  1.16.5/                      common/ + fabric/ + forge/

docs/                          архитектура, вклад, ревью, разрешение автора
tools/                         build-all.ps1, review.ps1
.github/                       CODEOWNERS, шаблон PR, CI
```

## Сборка

Нужен JDK 21 (для 1.20.1 Gradle сам подтянет 17 через toolchain).

Linux / macOS:

```bash
cd loaders/fabric-1.21.1
./gradlew build
```

Windows (PowerShell):

```powershell
$env:JAVA_HOME = '<путь>\jdk-21'
cd loaders/neoforge-1.21.1
cmd /c "gradlew.bat build --console=plain"
```

Собрать четыре Gradle-цели по умолчанию сразу и получить таблицу с jar-ами и SHA-256:
`.\tools\build-all.ps1`. NeoForge 1.20.1 и Fabric 1.16.5 тоже собираются Gradle, но не входят
в набор целей по умолчанию; Forge 1.16.5 собирается отдельно:
`.\versions\1.16.5\build.ps1 -Targets forge`.

Запуск в игре (dev):

```powershell
cd loaders/fabric-1.21.1 ;  cmd /c "gradlew.bat runClient"
cd loaders/forge-1.21.1 ;   cmd /c "gradlew.bat runClient"
cd loaders/neoforge-1.21.1; cmd /c "gradlew.bat runClient"
cd versions/forge-1.20.1/forge; cmd /c "gradlew.bat runServer"
```

Не собирайте проект, пока открыт `runClient`: `build` чистит `build/classes`, и живой
клиент падает с `NoClassDefFoundError`. Это самая частая ложная «поломка» здесь.

Готовые файлы, контрольные суммы и матрица проверок — [`docs/RELEASES.md`](docs/RELEASES.md).

## Как участвовать

`main` защищена. Порядок один для всех:

1. Ветка от `main`: `feature/<что>`, `port/<loader>-<mc>`, `fix/<что>`.
2. Атомарные коммиты: одна причина — один коммит.
3. Pull request по шаблону, CI собирает цели.
4. Ревью мейнтейнеров Sollarix Software, без явного «одобрено» слияния нет.
5. Слияние squash-ом, ветка удаляется.

Подробно — [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) и [`docs/REVIEW.md`](docs/REVIEW.md).
Порт на новый лоадер или версию живёт в `loaders/` или `versions/`, общий код при этом
не трогается без необходимости.

Баги и предложения — в [Issues](https://github.com/Sollarix-Software/mcfriend-advanced/issues). Проблемы с
собственными изменениями этого форка (см. «Что есть сверх версии Sollarix») — в
[Issues этого форка](https://github.com/otternetwork/mcfriend-advanced/issues).
Как выпускать релиз и сопровождать репозиторий — [`docs/MAINTAINING.md`](docs/MAINTAINING.md).

## Авторы и лицензия

Автор мода — **DoNila** (`net.donila.friend`); `LICENSE` в корне фиксирует его права.

Публичным заявлением автор **разрешил сообществу дописывать и портировать мод** —
«делайте что хотите с борей» — с единственным условием: **не монетизировать**.
Основание, цитаты и границы — [`docs/AUTHOR_PERMISSION.md`](docs/AUTHOR_PERMISSION.md),
скриншот — [`docs/author-permission.png`](docs/author-permission.png).

Поэтому здесь не будет платного доступа к сборкам, продажи мода и рекламы внутри сборок.

Порт и общий код — norwenkenji и участники; улучшения QoL — Kenshelent;
дальнейшее развитие — [Sollarix Software](https://github.com/Sollarix-Software); этот форк, перенос возможностей
Kenshelent на Forge 1.20.1 и отмеченные выше исправления — [otternetwork](https://github.com/otternetwork).
Вклад каждого участника сохраняется в истории git.
