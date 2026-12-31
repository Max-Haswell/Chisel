# Релизы Chisel (этот форк)

Каждый релиз собирается GitHub Actions по **тегу**, руками ничего собирать и заливать не нужно.

## Как определяется версия

Версия мода берётся из git-тега, то есть имя тега и есть версия релиза
(`v1` → релиз `Chisel - v1`, `@Mod(version = "v1")`, артефакт `chisel-v1.jar`).

Суффиксы влияют на публикацию:

| Тег | Результат |
|---|---|
| `v1`, `v1.1` | полный релиз, плюс публикация в Modrinth/CurseForge, если заведены их токены |
| `v1-snapshot` | GitHub **pre-release**, публикация в Modrinth/CurseForge пропускается |
| `v1-pre` | обычный релиз, но публикация в Modrinth/CurseForge пропускается |

## Порядок выпуска

```bash
# 1. всё, что уходит в релиз, закоммичено и запушено
git push origin HEAD

# 2. описание релиза (обязательно: без файла workflow сгенерирует своё)
python3 tools/release_notes.py --tag v3 > .changelogs/v3.md
$EDITOR .changelogs/v3.md
git add .changelogs/v3.md && git commit -m "docs: add release notes for v3" && git push origin HEAD

# 3. тег на этот же коммит и пуш тега — запускается .github/workflows/release-tags.yml
git tag -a v3 -m "Chisel v3"
git push origin v3
```

Дальше workflow `Release tagged build` вызывает переиспользуемый
[GTNH-воркфлоу](https://github.com/GTNewHorizons/GTNH-Actions-Workflows/blob/master/.github/workflows/release-tags.yml)
и делает следующее:

1. `./gradlew setupCIWorkspace` + `./gradlew assemble` на раннере (JDK 8/17/21/25, кэш Gradle);
2. создаёт (или пересоздаёт) GitHub Release по тегу, прикладывает `build/libs/*.jar`;
3. опционально публикует в GTNH Maven, Modrinth и CurseForge — каждый шаг тихо пропускается, если нет
   соответствующих секретов (`MAVEN_USER`/`MAVEN_PASSWORD`, `MODRINTH_TOKEN`, `CURSEFORGE_TOKEN`) и не заполнены
   `modrinthProjectId`/`curseForgeProjectId` в `gradle.properties` (сейчас пустые, поэтому получается только
   GitHub Release).

После прогона проверьте и поправьте заголовок релиза (workflow ставит вместо него имя тега):

```bash
gh release edit v3 --title "Chisel - v3"
gh release view v3
gh run list --workflow "Release tagged build"
```

## Формат описания релиза

Описания оформляются в том же стиле, что и релизы [Biomes O' Plenty](https://github.com/Max-Haswell/Biomes-O-Plenty/releases):

```markdown
## Внесённые изменения

| # | Описание изменений | Коммит |
| --- | --- | --- |
| 1 | **Короткий заголовок.** Что было не так, почему, что сделано. | [abc1234](https://github.com/Max-Haswell/Chisel/commit/abc1234…) |

## Установка

1. Скачайте `chisel-v3.jar` (раздел Assets ниже).
2. Поместите его в папку `mods/` профиля Minecraft 1.7.10 (Forge 10.13.4.1614 или новее, Java 8).
3. Убедитесь, что в `mods/` лежит только один файл мода: `-api`, `-dev`, `-dev-preshadow` и `-sources` — это
   вспомогательные артефакты для разработки, а не для игры.

* * *

Полный список коммитов: [v2...v3](https://github.com/Max-Haswell/Chisel/compare/v2...v3)
```

`tools/release_notes.py` собирает черновик такого описания из коммитов между предыдущим тегом и текущим: по одной
строке на каждое логическое изменение, с жирным заголовком, ссылкой на коммит, блоком «Установка» и футером со
сравнением тегов. Текст коммитов черновой — формулировки правятся руками. Полезные флаги:

```bash
python3 tools/release_notes.py --tag v3                 # черновик для v3
python3 tools/release_notes.py --tag v3 --previous v2   # явно указать предыдущий тег
python3 tools/release_notes.py --tag v3 --all           # не выкидывать docs-коммиты
python3 tools/release_notes.py --tag v3 --repo owner/name
```

Если файла `.changelogs/<тег>.md` нет, переиспользуемый workflow попросит GitHub сгенерировать заметки сам — они
получатся в произвольном виде, без таблицы и блока установки.

## Перерелиз той же версии

Удалить тег локально и на сервере — workflow сам удалит существующий GitHub Release перед созданием нового:

```bash
gh release delete v3 --yes
git push origin :refs/tags/v3
git tag -d v3
# ... правки, коммит, пуш ...
git tag -a v3 -m "Chisel v3" && git push origin v3
```
