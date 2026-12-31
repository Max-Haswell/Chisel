# Анализ репозитория Chisel (GTNH fork)

Дата: 2026-12-30 · Ветка: `arena/60473b89-chisel` (от `e2490b7` — «Add API to allow overiding color multiplier (#120)»)
Тип анализа: статический (чтение кода, метрики, сверка с исходниками Forge 1.7.10). Сборка не запускалась — см. раздел «Ограничения».

---

## 1. Кратко (TL;DR)

**Что это.** Chisel — мод для Minecraft 1.7.10 (Forge 10.13.4.1614), добавляющий декоративные блоки и «резьбу» по ним; поддерживается командой GTNH. Версия в changelog — `2.9.7-GTNH`.

**Объём.** 180 Java-файлов, ~23.8 тыс. строк кода, 4022 PNG-текстуры (~15 МБ в RGBA), 31 звук, 8 языковых файлов. Репозиторий ~22 МБ.

**Общая оценка.** Код зрелый и аккуратный для 1.7.10-мода: почти нет рефлексии (0 вызовов), почти нет «проглоченных» исключений (3), нет `printStackTrace`/`System.out` в рабочем коде, статического изменяемого состояния мало (7 полей), есть выделенный `api`-пакет с версией (`ChiselAPIProps.VERSION = 0.1.1`), современный тулинг (Gradle 9.4, Jabel, GTNH-конвенции, конфиг-кэш).

**Статус:** проблемы ниже разобраны в разделе 4; что исправлено в релизе `v1` — раздел 6, что нашлось и исправлено во втором проходе (релиз `v2`) — раздел 8.

**Главные проблемы (по убыванию важности):**

| # | Приоритет | Проблема | Где |
|---|---|---|---|
| 1 | P1 | Обработчики сетевых пакетов выполняются в Netty-потоке и трогают мир/TileEntity без передачи в игровой поток; в `MessageChiselMode` нет валидации клиентской строки (`ChiselMode.valueOf`) → исключение/краш по пакету от клиента | `network/message/*`, `network/PacketHandler.java` |
| 2 | P1 | `TileEntityPresent.connectTo()/disconnect()` отправляют пакет **безусловно**, в т.ч. из клиентского обработчика пакета (Side.CLIENT) — изменяемое клиентом состояние + отправка пакета «на серверном канале» с клиента | `block/tileentity/TileEntityPresent.java:59-60, 89-91` |
| 3 | P1 | `GroupList.removeVariation(block, meta, group)` удаляет **всю группу** из реестра вместо одной вариации; при этом `lookup` остаётся «грязным» → реестр в несогласованном состоянии | `carving/GroupList.java:226-250` |
| 4 | P2 | Производительность: `TileEntityAutoChisel` дважды за тик пересобирает список вариаций (`getItemsForChiseling`) с аллокациями; `getGroupByOre` — линейный поиск по всем группам при каждом `getGroup` | `TileEntityAutoChisel.java:128-205`, `Carving.java:110`, `GroupList.java:213` |
| 5 | P2 | AOE-режимы резьбы (`PANEL`, `ROW`, `COLUMN`) меняют соседние блоки без проверки прав на каждый блок и без `BlockEvent`-хуков | `item/chisel/ChiselMode.java:99-134` |
| 6 | P2 | Новый API `IColorAccess` (HEAD) подключён только в `RenderBlocksCTM`/`RenderBlocksColumn`; панели и road line по-прежнему красятся через `Block#colorMultiplier` → неконсистентный тинт | `ctmlib/Drawing.java:28`, `client/render/RendererCTMPane.java:222`, `RendererRoadLine.java:50` |
| 7 | P3 | `GroupList.clear()` не чистит `lookup`; `retainAll` бросает `UnsupportedOperationException` (нарушение контракта `Set`) | `carving/GroupList.java:192, 187` |
| 8 | P3 | Локализация: `en_US` — 2820 ключей, остальные языки ~1490 (≈47% не переведено); дублирующийся ключ `tile.chisel.sunstoneBlock.name` | `resources/.../lang/*` |
| 9 | P3 | `Features.java` — god-enum на 6305 строк / 176 констант; регистрация блоков, текстур, рецептов и ore-dict вперемешку | `Features.java` |
| 10 | P3 | Ассеты: в jar попадают исходники `.psd/.pdn` (~0.5 МБ), 50 анимированных текстур, ~15 МБ RGBA в атласе | `resources/.../textures` |

---

## 2. Стек и сборка

| Параметр | Значение |
|---|---|
| Игра / Forge | 1.7.10 / 10.13.4.1614, mappings 12, remote mappings FML 1.7.10 |
| Сборка | RetroFuturaGradle + `com.gtnewhorizons.gtnhconvention` (+ `gtnhsettingsconvention 2.0.24`), `autoUpdateBuildScript = false` |
| Gradle / JDK | wrapper **9.4.0**, toolchain **Java 25**, `enableModernJavaSyntax = jabel` (современный синтаксис → байткод 8) |
| Оптимизации сборки | `org.gradle.configuration-cache = true`, `org.gradle.parallel = true` |
| Зависимости (dev) | CodeChickenCore 1.4.12, NotEnoughItems 2.8.84-GTNH, ForgeMultipart 2.0.0; `compileOnly`: EE3 (curse), Angelica 2.1.15 (api), Lombok 1.18.24 |
| Шейдинг | `usesShadowedDependencies`, `minimizeShadowedDependencies = true` |
| CI | `build-and-test.yml` → reusable workflow `GTNewHorizons/GTNH-Actions-Workflows`; плюс генерируемые label-test workflow-ы, `optimize-images.yml`, `release-tags.yml` |
| Тесты | **отсутствуют** (`src/test` нет). В CI есть проверка «нет crash-report и сервер стартовал» (`test_no_error_reports`) |
| API-пакет | `com.cricketcraft.chisel.api`, версия `0.1.1`, публикуется (`usesMavenPublishing = true`) |

Замечания по сборке:
- Сборка **не воспроизводима офлайн**: репозитории `nexus.gtnewhorizons.com` + `mavenLocal`, зависимости `dev`-классификаторов. В этой песочнице доступа к nexus нет, поэтому компиляция не проверялась.
- `usesShadowedDependencies = true`, но в `dependencies.gradle` нет ничего для шейдинга — флаг либо наследие, либо вводит в заблуждение.
- Toolchain Java 25 при таргете 1.7.10 — работает благодаря Jabel, но повышает требования к среде разработки (нужен именно JDK 25 или auto-provisioning).

---

## 3. Архитектура

```
com.cricketcraft.chisel.api      — публичный API: ICarvable, IChiselItem, IAdvancedChisel,
                                   IColorAccess, ICarvingRegistry/Group/Variation, TextureType,
                                   CarvableHelper, ChiselTabs, Statistics, FMP/IMC
team.chisel
├── Chisel                       — @Mod-класс: preInit/init/postInit, worldgen, GUI, config
├── Features                     — enum из 176 «фич»: каждая регистрирует блоки/текстуры/рецепты
├── init/                        — ChiselBlocks (@ObjectHolder), ChiselItems, TabsInit
├── carving/                     — Carving (ICarvingRegistry) + GroupList (индексы групп и вариаций)
├── block/ (44) + tileentity/    — BlockCarvable + ~30 специализированных блоков, 3 TE
├── ctmlib/ (13)                 — собственная CTM-библиотека (CTM, RenderBlocksCTM, Drawing, TextureSubmap…)
├── client/render/ (22)          — рендереры (CTM, панели, дорожные линии, многослойные и т.д.)
├── client/gui/                  — GuiChisel, GuiAutoChisel, GuiFactory, виджеты
├── inventory/                   — контейнеры/слоты/инвентарь резчика и автолезчика
├── item/ (9) + item/chisel (3)  — предметы, ItemChisel, ChiselMode (SINGLE/PANEL/COLUMN/ROW), ChiselController
├── network/ (6+1)               — SimpleNetworkWrapper, 6 сообщений
├── config/                      — Configurations (единый Forge Configuration)
├── compat/                      — FMP, NEI, EE3/Thaumcraft/TConstruct/ProjRed… интеграции
└── entity/, entity/fx, utils/, world/
```

**Сильные стороны архитектуры**
- Чёткое разделение «API ↔ реализация»; сторонние моды могут добавлять группы и вариации.
- Реестр резьбы (`Carving`/`GroupList`) — единая точка правды для блоков, ore-dict и звуков; есть обратный индекс `Block+meta → group`.
- Собственная CTM-библиотека вынесена и переиспользуется (`TextureType` как enum стратегий: `TOPBOTSIDE`, `CTMV`, `CTMH`, `Eldritch`, `CUSTOM`…).
- Прокси-паттерн `CommonProxy/ClientProxy` соблюдён; клиентский код отделён `@SideOnly`.

**Слабые места**
- `Features` — монолит: 6305 строк, 176 констант, ~1900 вызовов `addVariation`, 176 `registerAll/registerBlock`. Каждая фича = анонимный подкласс enum с `addBlocks/addItems/addRecipes/enabled()`. Это работает, но: любое изменение = правка одного огромного файла, нет данных в ресурсах (имена текстур — строки в коде), нет валидации «16 вариантов на блок» до рантайма.
- Конфиг — единый `Configuration` + `Map<String,Boolean> features` на 176 записей; GUI-конфиг есть, но изменение `allowChiselDamage`/`*MaxDamage` в рантайме не применяется (значения читаются в конструкторе `ItemChisel.ChiselType`).
- Статическое состояние: `Chisel.instance`, `ItemChisel.carving`, `General.rand`, `PacketHandler.INSTANCE`, `Features.meta` (используется как «параметр» при генерации meta-рецептов — не потокобезопасно и плохо пахнет).

---

## 4. Находки по приоритетам

### P1. Сеть: обработчики в Netty-потоке и отсутствие валидации входа

`PacketHandler.init()` регистрирует 6 сообщений. В 1.7.10 `SimpleNetworkWrapper` ставит обработчик прямо в netty-pipeline (`channel.pipeline().addAfter(...)`), т.е. `onMessage` выполняется **в сетевом потоке**, без переключения на игровой.

Что это даёт на практике:
- `MessageSlotUpdate.Handler` (`:44-50`) — вызывается на клиенте и пишет в `IInventory` TE: `setInventorySlotContents(message.slot, ...)`. Индекс слота и содержимое не валидируются: сервер с модом другой версии (или иной отправитель) → `ArrayIndexOutOfBoundsException`/порча состояния TE. Кроме того, `MessageCoords.getWorld()` для клиента берёт `Chisel.proxy.getClientWorld()` — при нестандартном мире возможен NPE.
- `MessageAutoChisel.Handler` → `doChiselAnim(...)` — мутирует поля TE и запускает анимацию/звук из сетевого потока.
- `MessagePresentConnect.Handler` → `connectTo()/disconnect()` — см. P1-2, плюс отправка пакета из обработчика.
- `MessageChiselMode.Handler` (`:41-47`) — **серверная** сторона, и это самая неприятная точка: `message.mode` — произвольная строка из клиента, которая идёт в `ChiselMode.valueOf(message.mode)`. Любой клиент может отправить `"Foo"` → `IllegalArgumentException` в netty-потоке. Как минимум это спам исключениями в лог/`FMLProxyPacket`-ошибки, как максимум — обрыв соединения и «шумный» эксплойт. Аналогично `IAdvancedChisel.getMode(stack, message.mode)` не обязан быть устойчивым к мусору.
- `MessageScrollUpdate.Handler` — `inventory.setCurrentScroll(int)` принимает любое число без границ (в GUI это важно: см. `InventoryChiselSelection`), затем вызывается `updateItems()`; отрицательные/огромные значения стоит проверять.

Рекомендации:
1. Валидировать всё, что приходит из сети: `mode` — через `try/catch IllegalArgumentException` + whitelist; `slot` — `0 <= slot < getSizeInventory()`; `scroll` — clamp.
2. Передавать работу в игровой поток: в 1.7.10 это делается через `MinecraftServer.getServer().func_152344_a(Runnable)` (server) / `Minecraft.getMinecraft().func_152344_a(Runnable)` (client) — обёртка в `MessageCoords`/новом `MessageBase` даст единообразие.
3. Для `MessageSlotUpdate` (клиент) — проверять `te instanceof IInventory` уже есть, добавить проверку границ и отбрасывать «чужие» пакеты.

### P1. `TileEntityPresent`: пакеты отправляются без проверки стороны

```java
// TileEntityPresent.java:59-60, в private connectTo(TileEntityPresent, dir)
PacketHandler.INSTANCE.sendToDimension(new MessagePresentConnect(this, dir, true), worldObj.provider.dimensionId);
// :89-91, в disconnect(boolean)
PacketHandler.INSTANCE.sendToDimension(new MessagePresentConnect(this, ForgeDirection.UNKNOWN, false, preserveDir), ...);
```

`MessagePresentConnect` зарегистрирован как `Side.CLIENT` (сервер → клиент). Но его обработчик вызывает те же `connectTo()`/`disconnect()`, которые **всегда** отправляют пакет. То есть:
- на клиенте выполняется «серверная» логика (мутация связи, `markDirty`) — состояние подарка становится клиент-зависимым;
- из клиентского кода вызывается `sendToDimension`, который работает с **SERVER-каналом** `SimpleNetworkWrapper` — на клиенте это как минимум бессмысленно, как максимум исключение/`NullPointerException` внутри netty (в 1.7.10 нет проверки стороны для outbound-target `DIMENSION`).

Рекомендация: добавить `if (!worldObj.isRemote)` вокруг отправки, а клиентский обработчик свести к «применить состояние» (`setConnectionState(dir, connected)`), без побочных эффектов.

### P1. `GroupList.removeVariation`: удаляет группу целиком, оставляет «мусор» в индексе

```java
// GroupList.java:226
public ICarvingVariation removeVariation(Block block, int metadata, String group) {
    ICarvingGroup g = null;
    if (group != null) {
        g = groups.get(group);
        ...
        groups.remove(g.getName());   // <— удаляется ВСЯ группа
    }
    ...
}
```

Последствия:
- `Carving.chisel.removeVariation(block, meta, "marble")` (публичный API!) уничтожает группу `marble` из реестра — при ожидании «убрать один вариант»;
- остальные `VariationWrapper` этой группы остаются в `lookup`, поэтому `getGroup(block, meta)` продолжает возвращать уже «удалённую» группу, а `getGroupByName(name)` — `null`. Дальше `Carving.getItemsForChiseling` работает по «фантомной» группе.
- `clear()` (`:192`) чистит только `groups`, `lookup` остаётся — тот же класс ошибки.

Рекомендация: в `removeVariation` не трогать `groups`, а удалять запись из `lookup` + `group.removeVariation(v)`; в `clear()` чистить оба индекса; добавить регрессионный тест (сейчас тестов нет вообще — это как раз тот слой, который легко покрыть JUnit без Minecraft-рантайма, если вынести `GroupList` из зависимости от `Block`… либо покрыть интеграционно).

### P2. Производительность

| Место | Что происходит | Оценка |
|---|---|---|
| `TileEntityAutoChisel.updateEntity()` → `getTarget()` → `canBeMadeFrom()` (`:128-205`) | 2 вызова `Carving.getItemsForChiseling(...)` **на каждый тик** каждого автолезчика: обход ore-dict, `new ItemStack(...)` на каждую вариацию, `HashSet` ключей | при 20 автолезчиках — 40 полных пересборок списка/тик. Кэш по `(block, meta)` с инвалидацией при изменении реестра даст порядок величины |
| `Carving.getGroup(block, meta)` (`:110`) | `new ItemStack(block, 1, metadata)` + `OreDictionary.getOreIDs` + линейный `getGroupByOre` по **всем** группам | вызывается на каждый клик, на каждый звук, в NEI. Индекс `oreName → group` (Map) убирает линейность |
| `ChiselController.onInteract` (`:99-110`) | на каждый левый клик: копия списка вариаций (`SimpleCarvingGroup.getVariations()` возвращает копию), затем `OreDictionary.getOres` + двойной цикл дедупликации O(ores × variations) | до нескольких сотен сравнений на клик; плюс аллокации. Кэш «вариации группы = группа + ore-dict» на 1 клик/на реестр |
| `ChiselMode.setVariation` (`:99-134`) | на **каждый** блок AOE — отдельный `MessageChiselSound` | 9 пакетов на клик вместо одного; батчинг (список координат) снизит нагрузку на сеть |
| `GroupList.VariationWrapper.hashCode()` (`:46-49`) | `hashCode = block.hashCode()` — все метаданные одного блока в одном бакете | **оставлено осознанно**: `equals` считает вариации равными при совпадении block-meta *или* item-meta, поэтому hash не может зависеть от meta (иначе нарушится контракт). При желании ускорить — сначала нормализовать `equals` до `block + blockMeta` |

Отдельно: `GeneratorChisel.generate()` игнорирует `dimensionId` — мрамор/известняк/гранит генерируются в **любом** измерении (включая Незер/сторонние измерения). Для GTNH это, вероятно, осознанно, но стоит зафиксировать в комментарии/конфиге, иначе это выглядит как недосмотр.

### P2. AOE-резьба и права на изменение блоков

`ChiselMode.PANEL/ROW/COLUMN` вызывают `setVariation` для соседних блоков. В `setVariation` нет:
- проверки `player.canPlayerEdit(x, y, z, side, held)` / `theItemInWorldManager` (в ваниле это обязательный чек);
- `BlockEvent.BreakEvent`/`PlayerInteractEvent` для каждого затронутого блока;
- проверки `world.isRemote` (метод рассчитывает, что вызывается на сервере — так и есть, но защита отсутствует).

Практический риск: AOE-режим может изменить блок, который находится в защищённом регионе (клик по границе региона), а также работать в adventure-режиме. Формально событие клика отменяемо плагинами, но «соседи» уже не проверяются.

Рекомендация: в `setVariation` добавить `if (!player.worldObj.isRemote && player.canPlayerEdit(...))`, а также проверку `world.getGameRules`/`IChiselItem.canChiselBlock` per-block.

### P2. Новый API `IColorAccess` (коммит HEAD) применён непоследовательно

Сделано хорошо: интерфейс минимальный и документированный, в `Drawing` есть явный предиктор `hasColorAccess(world)` (включая проверку «Chisel загружен»), `RenderBlocksCTM`/`RenderBlocksColumn` аккуратно ветвятся.

Но:
- `RendererCTMPane.java:222` и `RendererRoadLine.java:50` продолжают использовать `block.colorMultiplier(world, x, y, z)` — т.е. панели и дорожные линии **не участвуют** в новом механизме тинта. Для мода, который добавляет API «перекрыть множитель цвета», это заметная дыра: часть CTM-блоков будет крашена иначе, чем остальные.
- `Drawing.renderStandardBlock` делает жёсткий каст `(IColorAccess) renderer.blockAccess` и рассчитывает на предварительный `hasColorAccess`. Контракт «вызывай только если…» — источник будущих `ClassCastException` при стороннем вызове. Дешевле: `if (!hasColorAccess(...)) return false;` внутри самого метода.

### P3. Качество API и мелкие дефекты

- `CarvableHelper.addVariation` (`:98`) — `if (infoList.size() >= 16) return;` молча. Опечатка в metadata `> 15` при <16 вариантах → `infoMap[metadata]` (`:106`) кинет `ArrayIndexOutOfBoundsException` без внятного сообщения. Стоит: проверять `0 <= metadata <= 15`, логировать пропуски, бросать `IllegalArgumentException` с именем блока/текстуры.
- `ICarvingGroup.getVariations()` возвращает копию (`SimpleCarvingGroup`) — хорошо; но `GroupList.add()` (`:126`) итерируется по копии, а `Features` подменяет `getVariations()` в анонимном классе (`Features.java:2320`) — неочевидное поведение для потребителей API.
- `ItemChisel` (common-класс) импортирует **клиентский** `net.minecraft.client.resources.I18n` (`:7`) и использует его в `addInformation` (`:99`) — потенциальный `NoClassDefFoundError` при вызове на сервере; правильно — `StatCollector.translateToLocal`.
- ~~`ItemChisel.getAttributeModifiers` использует один UUID для всех типов~~ — **не дефект**: `field_111210_e` — это ванильный «Weapon modifier», и его совместное использование как раз повторяет поведение ванильных инструментов. Оставлено как есть.
- `ItemChisel.hitEntity` вызывает `super.hitEntity(stack, attacker, target)` — аргументы перепутаны (`target`, `attacker`).
- `Compatibility` (общий класс) напрямую импортирует `codechicken.nei.api.GuiInfo` и `com.pahimar.ee3.api.exchange.RecipeRegistryProxy` (compileOnly) — работает только за счёт ленивой резолюции; любое обращение вне guard-а (или вызов из другого места) даст `NoClassDefFoundError`. Классика 1.7.10, но лучше вынести в отдельные классы и грузить через `Class.forName`/прокси.
- `Configurations`: `chiselStoneToCobbleBricks` объявлен с дефолтом `true` (`:107-110`), а читается как `.getBoolean(false)` (`:113`). Не баг (Forge использует значение, fallback — только при невалидном), но литералы противоречат друг другу и путают читателя. Таких мест стоит избегать.
- Дубликат ключа локализации: `tile.chisel.sunstoneBlock.name` (`en_US.lang:3079` и `:3081`).
- `General.rand` — статический `Random`, общий для клиента и сервера (контеншн + невоспроизводимость).

### P3. Локализация и ассеты

- `en_US.lang` — 2820 ключей; `de_DE/en_GB/en_PT/fr_FR/ko_KR/ru_RU/zh_CN` — по ~1477–1490 (≈47% ключей отсутствует). Для GTNH-пака это нормальная ситуация (переводы приходят от сообщества), но стоит: (а) добавить CI-проверку «нет лишних/недостающих ключей» (скрипт на 20 строк), (б) не терять `en_US` как fallback.
- Текстуры: 4022 PNG, 3.88 млн пикселей ≈ 14.8 МБ в RGBA — это ~1.5 атласа 2048², плюс 50 анимированных (`frametime`/`interpolate`) и 11 «полос» 32×512. Практический вывод: требования к `GL_MAX_TEXTURE_SIZE`/размеру атласа высокие (в GTNH это решается Angelica/большим атласом) — при добавлении контента стоит помнить о бюджете.
- В `src/main/resources` лежат исходники: `bookcase.psd` (316 КБ), `temple/a.psd` (128 КБ), `vetrices.psd` (88 КБ), `autoChisel.pdn` — они попадают в jar (и в git). Лучше вынести в отдельную ветку/LFS или исключить из ресурсов.

---

## 5. Безопасность и стабильность: сводка

| Вектор | Оценка | Комментарий |
|---|---|---|
| Пакеты клиент→сервер | ⚠️ | `MessageChiselMode` (`valueOf`), `MessageScrollUpdate` (без границ) — не валидируются; DoS/спам исключениями |
| Пакеты сервер→клиент | ⚠️ | клиентские обработчики пишут в TE/инвентарь из netty-потока; `MessageSlotUpdate` без границ слота |
| Изменение мира | ⚠️ | AOE-режимы без per-block permission/`canPlayerEdit` |
| NBT из предмета (`chiselTarget`) | ✅ | `ItemStack.loadItemStackFromNBT` с проверками на `hasTagCompound`; риск ограничен клиентским NBT |
| Рефлексия / загрузка классов | ⚠️ | нет рефлексии, но compileOnly-классы (EE3, NEI) импортированы в общий код |
| Память/утечки | ⚠️ | `lookup` в `GroupList` не чистится (`clear`, `removeVariation`), `ThreadLocal`-рендереры переиспользуются (это ок), статические кэши текстур у CTM — стабильны |
| Потокобезопасность | ⚠️ | `synchronized` — 0 вхождений; изменяемое статическое состояние (`Features.meta`, `General.rand`) + netty-поток = потенциальные гонки |

---

## 6. Что исправлено (эта ветка)

Все правки — в ветке `arena/60473b89-chisel`. Сборка локально не запускалась (см. раздел 7), поэтому правки
проверены статически: разбор AST всех изменённых файлов, сверка сигнатур используемых API с исходниками Forge/FML
1.7.10, ручная вычитка диффа.

### P1 — сеть и целостность состояния

| Было | Стало | Файлы |
|---|---|---|
| Обработчики `SimpleNetworkWrapper` работали в netty-потоке и трогали мир/TE/инвентари | `PacketHandler.scheduleServerTask/scheduleClientTask` + очереди, дренируемые в `ServerTickEvent.End` / `ClientTickEvent.End`; **все** 6 сообщений переведены на них; исключение внутри задачи ловится и логируется, тик не падает | `network/PacketHandler.java`, все `network/message/*` |
| `ChiselMode.valueOf(message.mode)` → `IllegalArgumentException` по пакету от клиента | `ChiselMode.fromName(String)` (whitelist, без исключений) + `null`/empty-проверки; `General.getChiselMode` больше не использует `Enum.valueOf` и чинит битый NBT-ключ на `SINGLE` | `item/chisel/ChiselMode.java`, `utils/General.java`, `MessageChiselMode` |
| Клиент мог включить AOE-режим (`PANEL`/`ROW`/`COLUMN`) на резце, которому режимы не положены (например, железный при `ironChiselHasModes=false`) — обход конфига | серверный обработчик проверяет `IChiselItem.hasModes(...)` перед применением; в `ChiselController` добавлена та же проверка как defense in depth | `MessageChiselMode`, `ChiselController` |
| `MessageSlotUpdate` писал в слот без проверки границ | проверка `0 <= slot < getSizeInventory()`, `null`-мир, лог при отказе | `MessageSlotUpdate` |
| `MessageScrollUpdate` принимал любое число | значение клампится в `InventoryChiselSelection.setCurrentScroll` к реальному числу вариаций | `MessageScrollUpdate`, `InventoryChiselSelection` |
| `MessagePresentConnect` декодировал `ForgeDirection.values()[i]` | `ForgeDirection.getOrientation(i)` (возвращает `UNKNOWN`, не бросает) + проверки | `MessagePresentConnect` |
| `TileEntityPresent` отправлял пакет из клиентского обработчика (и вообще всегда) | `if (!worldObj.isRemote)` вокруг отправки; клиент только применяет состояние | `TileEntityPresent` |
| Пакеты уходили на всю **дименсию** (`sendToDimension`) | `PacketHandler.sendToNearby(...)` через `sendToAllAround(TargetPoint(..., 64))` | `PacketHandler`, `TileEntityAutoChisel`, `ContainerAutoChisel`, `TileEntityPresent` |

### P1/P2 — реестр резьбы и рендер

| Было | Стало | Файлы |
|---|---|---|
| `GroupList.removeVariation(block, meta, group)` удалял **всю группу** (по этому пути, в частности, шёл IMC `REMOVE_VARIATION`) | группа остаётся, удаляется только запрошенная вариация + запись в `lookup` | `carving/GroupList.java` |
| `clear()` не чистил `lookup` | чистит оба индекса | там же |
| `retainAll` бросал `UnsupportedOperationException` | реализован через `remove(...)` | там же |
| `getGroupByOre` — линейный поиск по всем группам на каждый `getGroup` | ленивый `oreName → group` индекс с инвалидацией на любое структурное изменение и на `registerOre` | `GroupList`, `Carving` |
| `getItemsForChiseling` смешивал block-id и item-id в одном ключе дедупликации | единый ключ `(itemId << 32) \| damage`; ore-стеки копируются, а не отдаются наружу | `carving/Carving.java` |
| цикл в `InventoryChiselSelection.updateItems` мог **зациклиться навсегда** (вариация без зарегистрированного имени блока) | индекс всегда инкрементируется | `InventoryChiselSelection` |
| `IColorAccess` работал только в `RenderBlocksCTM`/`Column` | общий `Drawing.colorMultiplier(world, block, x, y, z)`, подключён в `RendererCTMPane` и `RendererRoadLine`; `Drawing.renderStandardBlock` больше не падает с `ClassCastException`, если его вызвали без `hasColorAccess` | `ctmlib/Drawing.java`, `RendererCTMPane`, `RendererRoadLine` |

### P2 — производительность и права

- `TileEntityAutoChisel`: вместо двух полных пересборок списка вариаций на каждый тик — одна, с кэшем на 20 тиков
  (`getChiselableResults`). Ключ кэша — item + damage + NBT.
- `ChiselController.onInteract`: дедупликация ore-словаря через `HashSet<Long>` вместо двойного цикла на каждый клик;
  добавлены `null`-проверки ore-имени и пустого списка вариаций.
- `ChiselMode.setVariation`: добавлена проверка `player.capabilities.allowEdit`, чтобы AOE-режимы не обходили
  adventure-режим. *Полноценная* проверка на защищённые регионы (`canPlayerEdit`/`BlockEvent`) не добавлена —
  требует сверки с точной сигнатурой 1.7.10 API, которую я не могу подтвердить без компилятора.

### P3 — гигиена

- `CarvableHelper.addVariation`: метаданные вне `[0, 15]` и переполнение «>16 вариантов» больше не приводят к
  `ArrayIndexOutOfBoundsException`/тихому пропуску — есть `error`/`warn` в лог с именем блока и текстурой.
- `ItemChisel`: убран клиентский `I18n` из common-класса (`StatCollector`), поправлен порядок аргументов в
  `super.hitEntity`.
- `TileEntityAutoChisel.getSlotTooltipUnloc`: больше не транслирует `null`-ключ и не выходит за границы массива
  апгрейдов.
- `IMCHandler`: `e.printStackTrace()` → лог через log4j (с исключением).
- `Configurations`: литерал-fallback `chiselStoneToCobbleBricks` приведён к объявленному дефолту.
- `en_US.lang`: удалён дублирующийся ключ `tile.chisel.sunstoneBlock.name`.
- `build.gradle`: `.psd`/`.pdn` исключены из `processResources` (в git остаются, в jar больше не попадают).

### Что осталось (осознанно не делалось)

| Пункт | Почему |
|---|---|
| Рефакторинг `Features.java` (6305 строк, 176 фич) | Слишком большой объём для непроверяемой сборки; требует выноса данных в ресурсы + регрессионного прогона |
| Перевод 47% ключей локализации | Контентная работа для переводчиков; код тут не поможет |
| Проверка прав на каждый блок через `BlockEvent`/`canPlayerEdit` | Нужна точная сигнатура 1.7.10 API и понимание, какие ещё моды слушают `BreakEvent` |
| `sendToDimension` → генерация в конкретных измерениях (`GeneratorChisel`) | Изменение игрового поведения, а не баг-фикс: решать геймдизайнеру |
| Хард-импорты compileOnly классов (`EE3`, `NEI`) в `Compatibility` | Работает за счёт ленивой резолюции и guard-ов по `Loader.isModLoaded`; вынос в отдельные классы — отдельная задача |
| JUnit-тесты | В проекте нет тестовой инфраструктуры; добавление требует правки gradle-конвенций, которую нельзя проверить без сети |
| `General.rand` (общий `Random`) | Используется только в клиентских путях (частицы) |

---

## 7. Ограничения анализа

- **Сборка**: локально её запустить нельзя (в песочнице нет доступа к `nexus.gtnewhorizons.com` и `mavenLocal`, где лежат `dev`-зависимости), поэтому исходный аудит делался по коду. Итоговая компиляция подтверждена CI-прогоном релиза `v1` (см. ниже).
- Поведение сторонних зависимостей проверено по исходникам Forge 1.7.10 / FML 1.7.10 там, где это было важно:
  - `Property.getBoolean(_default)` возвращает реальное значение из конфига, а fallback использует только при невалидном значении (`Property.java`, ветка 1.7.10) — поэтому «несовпадающие литералы» в `Configurations` не меняют поведение;
  - `SimpleNetworkWrapper.registerMessage` добавляет обработчик в netty-pipeline (`channel.pipeline().addAfter(...)`), т.е. обработчики выполняются в сетевом потоке; `sendToDimension` пишет в **SERVER**-канал — отсюда выводы про `TileEntityPresent`.
- Клиентские рендереры (CTM, панели) анализировались статически: реальных замеров FPS/памяти не было.
- Компиляция правок **проверена CI**: релизный прогон `v1` (`Release tagged build` → `setupCIWorkspace` + `assemble`)
  прошёл успешно, то есть код компилируется против реальных Forge/FML 1.7.10 и зависимостей GTNH.
- До прогона CI правки проверялись статически: все изменённые файлы разбираются парсером Java (AST), нет
  отсутствующих импортов, а используемые методы/конструкторы существуют в 1.7.10
  (`NetworkRegistry.TargetPoint(int,double,double,double,double)`, `ForgeDirection.getOrientation(int)`,
  `SimpleNetworkWrapper.sendToAllAround`, `TickEvent.ClientTickEvent` не `@SideOnly` и т.д. — сверено с исходниками
  FML/Forge веток 1.7.10).
- Дата коммита в репозитории (2026-12-28) и «сегодняшняя» дата совпадают по контексту; история в репозитории схлопнута в один коммит, поэтому оценить эволюцию кода и «свежесть» конкретных участков нельзя.

---

## 8. Второй проход (релиз v2)

Отдельная проверка кода, который в первый проход не разбирался построчно: `block/`, `client/gui`, `entity/`,
`item/`, `inventory`, `network/ChiselGuiHandler`, `world/GeneratorChisel`, прокси. Ниже — всё, что найдено, кроме
пунктов, уже закрытых в первом проходе.

### P1 — краши и порча данных

| # | Где | Проблема | Как исправлено |
|---|---|---|---|
| 8.1 | `network/ChiselGuiHandler` | В `switch` у `case 1` не было `break`: если по координатам не автолезчик, управление проваливалось в `case 2`, и на слот-раскладку автолезчика открывался контейнер подарка. Плюс `case 0` вообще не проверял, что игрок держит резец — контейнер создавался с `chisel == null` | каждый `case` возвращает значение сам; для GUI 0 добавлена проверка `held.getItem() instanceof IChiselItem` (и на сервере, и на клиенте) |
| 8.2 | `inventory/SlotChiselSelection` | `((IChiselItem) container.chisel.getItem())` — NPE при `chisel == null` и `ClassCastException`, если в руке не резец; `crafted` (предмет из входного слота) тоже мог быть `null` → NPE в `General.getVariation` | проверки `null` + `instanceof` перед вызовом `onChisel`/`damageItem` |
| 8.3 | `block/tileentity/TileEntityPresent` | `ForgeDirection.values()[tag.getInteger("conDir")]` при чтении NBT: чужой/битый сейв с `conDir >= 7` валил загрузку чанка | `ForgeDirection.getOrientation(...)`, `UNKNOWN` трактуется как «не подключён» (`cachedDir = null`) |
| 8.4 | `block/BlockPresent` | `setBlockBoundsBasedOnState` кастовал TE без проверки → NPE при отсутствии TE (граница чанка, `/setblock`, генерация); `getSelectedBoundingBoxFromPool`/`getCollisionBoundingBoxFromPool` возвращали `null` вместо бокса | TE читается с `instanceof`, при отсутствии берётся бокс по умолчанию |
| 8.5 | `item/ItemUpgrade` | `icons[meta % VALUES.length]` и `VALUES[damage % length]` — отрицательный `Damage` в NBT (легален) даёт отрицательный индекс → AIOOBE при отрисовке иконки/тултипа; массив иконок был жёстко `new IIcon[4]` | `clampDamage(int)` с приведением к `[0, length)`, размер массива берётся из `Upgrade.VALUES.length` и пересоздаётся в `registerIcons` |
| 8.6 | `client/render/RendererRoadLine` | `fullLineIcon[meta]`/`halfLineIcon[meta]` — массивы на 5 элементов, а метаданных блока 16: `/setblock` с meta ≥ 5 валил поток рендера | метаданные клампятся к длине массива |

### P2 — логика

| # | Где | Проблема | Как исправлено |
|---|---|---|---|
| 8.7 | `entity/EntityBallOMoss`, `entity/EntitySmashingRock` | не проверялся `typeOfHit`: при попадании в сущность `blockX/Y/Z` — это позиция сущности, а `sideHit == -1`, поэтому «мох»/«дробление» применялись к куче блоков вокруг моба, а не к блоку | `setDead()` + ранний выход, если попадание не по блоку |
| 8.8 | `entity/EntityBallOMoss` | общий класс ссылался на клиентский `GeneralChiselClient` напрямую (работает только за счёт ленивой резолюции на сервере) | частицы вынесены в `CommonProxy#spawnBallOMossFX` (no-op) / `ClientProxy` (реализация); импорт клиентского класса из `entity` убран |
| 8.9 | `block/tileentity/TileEntityAutoChisel` | `getItemForRendering(TARGET)` возвращал **живой** стек из инвентаря (остальные слоты — копии), т.е. рендерер держал ссылку на состояние склада | возвращается копия, как и для остальных слотов |
| 8.10 | `item/chisel/ItemChisel` | `getIsRepairable` разыменовывал `repairMaterial.getItem()` без проверки — NPE при пустом материале ремонта | `null`-проверка |
| 8.11 | `block/BlockCarvableBeacon` | каст `world.getTileEntity(...)` в `onBlockPlacedBy` без проверки → NPE | `instanceof`-проверка |
| 8.12 | `utils/General` | `getVariation(null)` → NPE | `null`-проверка, возвращает `null` |

### Проверено и признано корректным (ложные срабатывания)

- `CarvableHelper.getIcon/getVariation`: индексация `infoMap` уже клампится к `[0, 15]`, `addVariation` валидирует
  метаданные (первый проход).
- `Configurations.configColors` — ровно 16 элементов (`ItemDye.field_150923_a.length`), индексируется метаданными.
- `RenderAutoChisel`: порядок `glPushMatrix`/`glPushAttrib` и обратный pop — для независимых стеков это корректно;
  `stackSize` правится только у копий.
- `ItemBallOMoss`: декремент стака до проверки `isRemote` — это ванильный паттерн (снежок), клиент/сервер
  предсказывают одинаково.
- `ContainerAutoChisel.mergeItemStack`, `ContainerPresent.transferStackInSlot` — индексы в границах.

### Что осталось неисправленным (и почему)

| Пункт | Почему |
|---|---|
| `GeneratorChisel` генерирует мрамор/известняк во всех измерениях (нет проверки `dimensionId`) | Это геймплейное решение, а не дефект: в конфиге нет опции «в каких измерениях», и менять поведение мира без запроса нельзя |
| `BlockSnakestone.onBlockPlacedBy` разыменовывает `entity` | В ванильном пути установки блоков `entity` всегда есть; через раздатчик этот колбэк не вызывается |
| Обфусцированные имена (`func_147453_f`, `field_111210_e`) | Работают как есть; переименование в MCP-имена зависит от маппингов GTNH и не проверяется без сборки |

Компиляция этого прохода подтверждена CI-прогоном релиза `v2`.
