# Сопровождение mcfriend-advanced

Заметки для мейнтейнеров команды [MCFriend Team](https://github.com/orgs/Sollarix-Software/teams/mcfriend-team). Как участвовать в коде — в [`CONTRIBUTING.md`](CONTRIBUTING.md); как ревьюить — в [`REVIEW.md`](REVIEW.md).

## Релиз

Версия мода живёт в [`version.properties`](../version.properties) в корне: одно поле `mod_version`. Все цели читают его при сборке. CI на пуш и PR подставляет `<база>-dev+<короткий sha>` через `-Pmod_version` и файлы в git не переписывает. Релиз подставляет версию из тега.

Порядок такой:

1. В `main` уже влито всё, что должно войти в выпуск. Посмотрите черновик на странице [Releases](https://github.com/Sollarix-Software/mcfriend-advanced/releases): его обновляет Release Drafter после каждого слияния в `main`.
2. Выставьте в `version.properties` ту же строку, что будет в теге без буквы `v`. Для `v1.2.0` это `1.2.0`, для `v1.2.0-rc.1` — `1.2.0-rc.1`. Если файл ещё не совпадает, влейте правку отдельным PR.
3. С свежей `main`:

   ```bash
   git checkout main
   git pull
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```

4. Дождитесь workflow `release`. otter: сначала `verify-version` проверяет, что последний прогон `ci.yml` на этом коммите (push в `otter` или `gh workflow run ci.yml --ref <тег>`) зелёный для пяти выпускаемых целей (1.16.5 не в счёт, перезапуск, который прошёл, засчитывается); иначе релиза нет. Потом он соберёт пять целей, соберёт черновик (или переиспользует черновик Release Drafter ровно с тем же тегом; черновики на других тегах не трогает, и без своего черновика текст будет «Build <тег>»), приложит jar, допишет таблицу SHA-256 и только потом опубликует.
5. Если в теге есть дефис (`v1.2.0-rc.1`), релиз помечается как prerelease и не становится Latest. otter: кроме одного суффикса `-packmate` (раньше `-otter`): `v1.3.4-packmate` — обычный релиз.
6. После публикации GitHub-релиза тот же workflow выкладывает каждый jar на Modrinth
   отдельной версией (`<версия>+<mc>-<лоадер>`), если в репозитории задан секрет
   `MODRINTH_TOKEN`, а затем на CurseForge (если заданы `CURSEFORGE_TOKEN` и `CURSEFORGE_PROJECT_ID`). Если секрета или ID нет, шаг пишет предупреждение и не валит уже
   вышедший GitHub-релиз. Повтор той же версии или того же файла
   пропускается. Как тег превращается в `version_type` / `releaseType` — в [`RELEASES.md`](RELEASES.md).
7. После этого workflow отправляет уведомление в Discord, если задан секрет
   `DISCORD_WEBHOOK_URL`. Нет секрета — предупреждение и пропуск, уже вышедший
   GitHub-релиз не откатывается. Стабильный тег и пререлиз (`v1.2.0-rc.1`) дают
   разные заголовки и цвета embed.

Если шаг Modrinth, CurseForge или Discord упал, его можно повторить без пересборки: Actions → release →
Run workflow, в поле `tag` укажите тот же тег. Gradle не запускается, GitHub-релиз
не создаётся и не меняется. Новые выпуски по-прежнему выходят только пушем тега.

Заметки релиза (changelog) на всех площадках пишутся на английском: строки берутся из заголовков PR (их пишут на английском, см. [`CONTRIBUTING.md`](CONTRIBUTING.md)), заголовки разделов и таблица сборок заданы в `.github/release-drafter.yml` и `release.yml`. Перед тегом откройте черновик и поправьте русские заголовки PR, если они всё же попали в него: после публикации релиз не изменить.

Теги `v*` может создавать только администратор. Перезаписывать и удалять их нельзя (ruleset `release-tags`).

**Не создавайте релиз кнопкой «Draft a new release» / «Publish release» в интерфейсе GitHub и не ставьте тег через эту форму.** Так публикуется пустой релиз. В репозитории включена неизменяемость релизов: после публикации нельзя ни дописать jar, ни поправить текст. Пустой релиз уже не исправить.

### Если сборка упала или релиз сломан

Опубликованный релиз не меняют и не удаляют. Исправляете код или документацию, поднимаете **следующий патч** в `version.properties` (`1.2.0` → `1.2.1`), вливаете в `main` и ставите новый тег `v1.2.1`. Сломанный выпуск оставляете, в его заметках ничего не дописываете.

Если workflow упал до публикации, черновик (если он появился) можно оставить: после исправления и нового тега выйдет уже следующий номер. Тот же тег повторно не пушат.

## CodeQL

Результаты — во вкладке Security → Code scanning. Workflow анализирует эталон Fabric 1.21.1 (в него входит `common/`).

Открытый алерт нужно либо исправить отдельным маленьким PR (как #9 и #11: поведение не менять), либо закрыть как dismissed с причиной (ложное срабатывание, не будем чинить, иная причина). Не оставляйте алерт открытым «на потом» без решения.

## Разбор задач (Triage)

У роли Triage есть доступ к Issues и обсуждениям, без записи в код.

Новый Issue сначала осматривают: хватает ли шагов и лога, относится ли это к моду. Потом ставят лейблы.

otter: в форке две формы, `bug.yml` (лейбл `bug`) и `feature.yml` (лейбл `enhancement`) в `.github/ISSUE_TEMPLATE/`, обе на английском и русском; пустой Issue тоже можно открыть. Список целей в `bug.yml` - пять выпускаемых сборок: если они меняются, поправьте и его.

Основные лейблы:

- характер: `bug`, `enhancement`, `port`, `documentation`, `ci`;
- цель: `common`, `fabric`, `forge`, `neoforge`, `1.21.1`, `1.20.1`, `1.16.5`;
- разбор: `needs-info`, `good first issue`, `help wanted`;
- закрытие без работы: `duplicate`, `invalid`, `wontfix`.

Лейблы `bug`, `enhancement`, `port`, `documentation`, `ci` попадают в черновик заметок релиза. Чтобы следующий релиз стал minor или major, на влитый PR можно повесить лейбл `minor` или `major` (если их ещё нет в репозитории — заведите). Иначе Release Drafter предлагает patch.

## Приём в команду

В [MCFriend Team](https://github.com/orgs/Sollarix-Software/teams/mcfriend-team) добавляют человека, у которого:

1. есть **три принятых PR** в этот репозиторий;
2. есть желание дальше сопровождать проект: ревьюить PR, отвечать в Issues и обсуждениях;
3. заполнена заявка через Discussions, шаблон «В команду» (есть только в репозитории Sollarix, в этом форке его нет). Обсуждения публичные.

После этого администратор организации добавляет человека в команду. Состав команды задаёт, кто числится в `CODEOWNERS`.

## Где что настроено

| Что | Где |
|---|---|
| Защита `main` (PR, ревью, squash) | Settings → Rules → ruleset `main_protect` |
| Теги `v*`: создание только администратором, без перезаписи и удаления | Settings → Rules → ruleset `release-tags` |
| Неизменяемость опубликованных релизов | Settings → General → Releases |
| Токен публикации на Modrinth | Settings → Secrets and variables → Actions, секрет `MODRINTH_TOKEN` |
| Токен и ID проекта CurseForge | Settings → Secrets and variables → Actions: секрет `CURSEFORGE_TOKEN` и переменная (или секрет) `CURSEFORGE_PROJECT_ID` |
| Webhook уведомлений о релизе в Discord | Settings → Secrets and variables → Actions или окружение `release`: секрет `DISCORD_WEBHOOK_URL` |
| Уведомления в Telegram об Issue, PR, комментариях, звёздах, форках и упавших сборках (`telegram.yml`) | Settings → Secrets and variables → Actions: секреты `TELEGRAM_BOT_TOKEN` и `TELEGRAM_CHAT_ID`; проверка: `gh workflow run telegram.yml` |
| Приватные сообщения об уязвимостях | Settings → Code security, вкладка Security → Report a vulnerability; правила — [SECURITY.md](../.github/SECURITY.md) |
| Первый запуск Actions у внешнего контрибьютора | Settings → Actions: требуется одобрение workflow из форка |
| Обязательные статус-чеки | в ruleset `main_protect`, после того как job хотя бы раз отработал |

Workflows: `.github/workflows/ci.yml`, `live.yml`, `emotecraft.yml`, `codeql.yml`, `release.yml`, `release-drafter.yml`.
`ci.yml` на каждый PR гоняет обязательные сборки; тяжёлые живые тесты — в `live.yml`.
Сборки NeoForge 1.21.1, Forge 1.20.1 и NeoForge 1.20.1 заодно запускают юнит-тесты (`common/src/test/java`): упавший тест валит сборку.
В `ci.yml` у job `checkCommonPurity` есть шаг «Нет кириллицы в идентификаторах».
Он выключен (`if: false`) до слияния #25, #26 и #27; после них `if` меняют на `true`
(словарь — [`NAMING.md`](NAMING.md)).
У `release.yml` ручной запуск есть только как повтор шагов Modrinth / CurseForge / Discord для уже вышедшего тега.
