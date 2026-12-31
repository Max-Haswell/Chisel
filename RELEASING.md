# Релизы Chisel (этот форк)

Каждый релиз собирается GitHub Actions по **тегу**, руками ничего собирать и заливать не нужно.

## Как определяется версия

Имя тега задаёт имя релиза и артефактов, а внутренняя версия мода получается из номера релиза
как `N.0.0`: тег `v1` → релиз `Chisel - v1`, `@Mod(version = "1.0.0")`, артефакт `Chisel-v1.jar`.
Внутреннюю версию считает `build.gradle` (`ext.modVersion` + правка `mcmod.info`), руками её менять не нужно;
сборки не по тегу (ветки, грязное дерево) сохраняют подробную версию, которую вычислил плагин.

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

# 2. описание релиза по правилу из раздела ниже (файл обязателен)
python3 tools/release_notes.py --tag v3 > .changelogs/v3.md
$EDITOR .changelogs/v3.md
python3 tools/release_notes.py --check .changelogs/v3.md --tag v3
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

## Правило оформления релизов

**Это обязательный формат для каждого релиза** (эталон — релиз [v2](https://github.com/Max-Haswell/Chisel/releases/tag/v2)).
Заголовок и тело должны выглядеть так:

* **Заголовок релиза:** `Chisel - vN` (не пустой, не голый тег).
* **Имя файла** — с заглавной буквы: `Chisel-vN.jar` (рядом `Chisel-vN-dev.jar`, `-dev-preshadow`, `-sources`,
  `-api`). Это задаётся в `gradle.properties` через `customArchiveBaseName = Chisel`; без него GTNH-конвенция берёт
  `modId` (`chisel`) и файл получается со строчной.
* **Тело** — ровно эта структура, порядок и уровни заголовков не меняются:

```markdown
### Внесённые изменения

| # | Описание изменений | Коммит |
| --- | --- | --- |
| 1 | **Короткий заголовок.** Что было не так, почему, что сделано. | [abc1234](https://github.com/Max-Haswell/Chisel/commit/abc1234) |

---

### Установка

1. Скачайте `Chisel-vN.jar` (раздел Assets ниже).
2. Поместите его в папку `mods/` профиля Minecraft 1.7.10 (Forge 10.13.4.1614 или новее, Java 8).
3. Убедитесь, что в `mods/` лежит только один файл мода: `-api`, `-dev`, `-dev-preshadow` и `-sources` — это
   вспомогательные артефакты для разработки, а не для игры.

```

Чек-лист (по нему же проверяет `tools/release_notes.py --check`):

- [ ] заголовок `### Внесённые изменения` (именно `###`, не `##`);
- [ ] таблица с шапкой `| # | Описание изменений | Коммит |` и строками `| N | … | [хеш](ссылка на коммит) |`,
      нумерация сквозная с 1, подпись ссылки равна первым 7 символам хеша;
- [ ] одна строка таблицы = одно логическое изменение, а не один коммит: в первой фразе — короткий жирный
      заголовок, дальше симптом, причина и что сделано;
- [ ] горизонтальная линия `---` между таблицей и разделом установки;
- [ ] заголовок `### Установка` и три пункта, в первом — имя артефакта `Chisel-vN.jar`;
- [ ] после блока установки ничего нет: ссылка «Полный список коммитов» с `compare` больше не печатается
      (проверка считает её нарушением);
- [ ] в тексте нет сырых символов `|` внутри ячеек (ломают таблицу) и нет английских заголовков.

Проверка выполняется автоматически: на пуш тега запускается воркфлоу **Release notes format**
(`.github/workflows/release-notes.yml`), который вызывает
`python3 tools/release_notes.py --check .changelogs/<тег>.md --tag <тег>` и краснеет, если файла нет или формат
нарушен. Локально — та же команда.

### Черновик описания

`tools/release_notes.py` собирает черновик по правилам выше из коммитов между предыдущим и текущим тегом: по одной
строке на каждое изменение (bullet из тела коммита или заголовок), жирный лид-ин, ссылка на коммит и блок
установки. Текст коммитов черновой — формулировки правятся руками.

```bash
python3 tools/release_notes.py --tag v3 > .changelogs/v3.md   # черновик
$EDITOR .changelogs/v3.md                                      # вычитать формулировки
python3 tools/release_notes.py --check .changelogs/v3.md --tag v3
```

Полезные флаги: `--previous v2` (явно указать предыдущий тег), `--all` (не выкидывать docs-коммиты),
`--repo owner/name`, `--jar-prefix chisel`.

Если файла `.changelogs/<тег>.md` нет, переиспользуемый workflow попросит GitHub сгенерировать заметки сам — они
получатся в произвольном виде, без таблицы и блока установки, то есть нарушат правило.

## Перерелиз той же версии

Удалить тег локально и на сервере — workflow сам удалит существующий GitHub Release перед созданием нового:

```bash
gh release delete v3 --yes
git push origin :refs/tags/v3
git tag -d v3
# ... правки, коммит, пуш ...
git tag -a v3 -m "Chisel v3" && git push origin v3
```
