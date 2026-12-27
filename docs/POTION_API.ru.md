# Potion API для аддонов Vampirism Port (Fabric 1.20.1)

В RC9 доступна общая точка регистрации собственных эффектов, зелий и рецептов
**стола зельеварения Vampirism**. Это встроенный API, а не новый обязательный
мод. Аддон компилируется против Vampirism Port (Java 17, Mojmap/официальные
имена в примере); он не должен встраивать копию классов API в свой JAR.

## Входная точка аддона

Объяви свой настоящий mod ID и зависимость от `vampirism_port` в `fabric.mod.json`.
Вызов выполняется на общей стороне, сразу после регистрации основных предметов,
эффектов и зелий Vampirism, до заморозки обычных реестров Minecraft. Не полагайся
на порядок чужих `main` entrypoints и не используй клиентские классы в вызове.
Установи одинаковую версию аддона на сервере и клиентах, как для обычных новых
предметов/эффектов Minecraft.
Для опубликованного аддона укажи минимальную версию Vampirism Port, в которой
появился этот API (официальный RC9); `*` ниже удобно только для приватного
кандидата, который до публикации сохраняет прежний внутренний номер.

```json
{
  "schemaVersion": 1,
  "id": "example_vp_addon",
  "version": "1.0.0",
  "environment": "*",
  "entrypoints": {
    "vampirism_port:potion_api": ["example.addon.ExamplePotions"]
  },
  "depends": {
    "vampirism_port": "*",
    "minecraft": "1.20.1",
    "fabricloader": ">=0.19.0"
  }
}
```

```java
package example.addon;

import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.PotionAddon;
import de.teamlapen.vampirism.api.items.PotionRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;

public final class ExamplePotions implements PotionAddon {
    private static ResourceLocation id(String path) {
        return new ResourceLocation("example_vp_addon", path);
    }

    public static MobEffect EXAMPLE_EFFECT;
    public static Potion EXAMPLE_POTION;
    public static Potion HUNTER_POTION;

    @Override public void registerPotions(PotionRegistration registration) {
        EXAMPLE_EFFECT = registration.registerEffect(id("example_effect"), new ExampleEffect());
        EXAMPLE_POTION = registration.registerPotion(id("example_potion"), null,
                new MobEffectInstance(EXAMPLE_EFFECT, 600));
        HUNTER_POTION = registration.registerHunterPotion(id("example_hunter_potion"), null,
                new MobEffectInstance(EXAMPLE_EFFECT, 1200, 1));

        registration.addMix(id("example_mix"),
                new ExtendedPotionMix.Builder(() -> Potions.AWKWARD, () -> HUNTER_POTION)
                        .ingredient(() -> Ingredient.of(Items.LAPIS_LAZULI), 4, 2)
                        .blood()
                        .durable()
                        .build());
    }

    private static final class ExampleEffect extends MobEffect {
        ExampleEffect() { super(MobEffectCategory.BENEFICIAL, 0x4466AA); }
    }
}
```

Это пример регистрации эффекта без собственной обработки тиков. Свою
логику эффекта реализуй стандартными средствами `MobEffect`; добавь обычные
локализации и ресурс иконки эффекта в namespace аддона. Можно также передать
готовый экземпляр подкласса `Potion` в `registerPotion(id, potion)`.

## Что получает рецепт

- Выше: обычный вариант требует 4 лазурита, экономичный — 2; оба требуют
  одну бутылку крови вампира и навык Durable Brewing. Если игрок владеет
  Efficient Brewing, подходящий экономичный рецепт приоритетен. `.concentrated()`
  и `.master()` аналогично требуют соответствующие навыки. Другой дополнительный
  реагент можно задать `.extraIngredient(...)`, либо не задавать вовсе.
- Главный реагент должен иметь положительное количество 1–64; дополнительный
  реагент — 0–64. Экономичный вариант может уменьшить количество дополнительного
  реагента до 0, но главный реагент остаётся положительным. Редуцированное
  количество не может быть больше обычного. Требования относятся к партии
  зельеварения, а не умножаются на число подходящих бутылок (существующая логика
  стола); расходуется максимальный необходимый объём среди выбранных рецептов.
  Обычные crafting remainders возвращаются только за фактически использованные
  предметы, включая последний в стеке. Нельзя дублировать их за неиспользованный
  дополнительный реагент.
- Рецепт и его ID уникальны в пределах managed API. Вызов принимает один
  обычный и, если нужно, один экономичный вариант того же рецепта. Stable ID
  варианта доступен через `getMixId(mix)` с суффиксом `/normal` или `/efficient`.
  Не объявляй перекрывающиеся входы/реагенты/навыки с другим аддоном: порядок
  выбора по-прежнему определяется подходящим efficient-вариантом и затем
  порядком регистрации (managed callback отсортирован по mod ID, внутри одного
  аддона сохраняется порядок объявлений). API не разрешает перезапись чужих ID.
- Item tag, например `Ingredient.of(TagKey.create(Registries.ITEM, id("reagents")))`,
  задаётся обычным datapack JSON. Не растворяй его вручную в список стеков в
  момент регистрации. Managed API сохраняет декларации и пересоздаёт их при
  загрузке/синхронизации тегов: пустой тогда тег не превращается в «бесплатный
  рецепт». Fabric custom ingredient должен иметь рабочий зарегистрированный
  сериализатор; managed API сохраняет его полный тип и JSON при roundtrip, а не
  сводит к списку ItemStack. Нельзя гарантировать поведение любого стороннего
  custom serializer; недействительная/необратимая декларация отклоняется.
  Снимок JSON и идентичности зелий фиксируются в callback, но обратное чтение
  custom ingredient выполняется при первом запросе рецептов или при
  `TAGS_LOADED`. Это не зависит от того, чей Fabric `main` исполнился первым.
  Регистрируй свой сериализатор до первого чтения рецептов: преждевременное
  чтение выдаст ошибку с ID рецепта, а не неполный список. Ошибка декодирования
  не публикует частичный снимок. Для обычной игры и просмотрщиков рецептов
  после инициализации модов дополнительный вызов не нужен.
- `PotionRegistration` действует только во время своего callback и на том же
  потоке. Удерживать handle для будущих вызовов нельзя. Ошибка регистрации
  останавливает запуск с ID аддона (нет незаметно частичной регистрации мира).
  Не регистрируй новый эффект или зелье после заморозки обычных реестров.
- Рецепты уже доступны через прежний `VampirismAPI.extendedBrewingRecipeRegistry()`
  и `IExtendedBrewingRecipeRegistry` (публичный интерфейс сохранён). Чтение
  `getPotionMixes()` возвращает текущий неизменяемый snapshot; после перезагрузки
  тегов получи новый список. Legacy `addMix(...)` сохраняет живую семантику и
  Supplier для существующих аддонов, но новым аддонам рекомендуется managed
  entrypoint: поздние прямые изменения списков во время игры не синхронизируются
  автоматически между сторонами/recipe viewers. Для opaque legacy custom
  ingredients управление собственным cache остаётся ответственностью их автора.

## Обычные и охотничьи зелья

`registerPotion` — обычный тип. `registerHunterPotion` — подтип существующего
`VampirismPotion.HunterPotion`, автоматически использующий текущие ограничения
фракций. Например, полезное зелье охотника при питье неохотником применяет
существующий смертельный яд, а обычное зелье не получает новый запрет. Ванильное
превращение полезного HunterPotion в splash через порох запрещено; отдельное
историческое правило стола проверяет полезность **входного** throwable-зелья,
не вводя новых запретов на его выход. Existing noninstant splash/cloud effects
HunterPotion на вампира подчиняются прежнему превращению в яд. Поведение
обычных модовых/ванильных эффектов не переписывается.

Для пометки источника существующего экземпляра эффекта можно использовать
`de.teamlapen.vampirism.api.entity.effect.EffectInstanceWithSource` (сохраняется в
NBT, применяется после регистрации мода). Это не новый глобальный GUI API;
не меняй скрытость или правила постоянной ночной видимости без необходимости.

Обычная стойка зельеварения сохраняет свои прежние правила. Этот API добавляет
рецепты Vampirism Potion Table, а не универсальный порт Forge BrewingRecipeRegistry.
Поддержка произвольных Forge JAR, дополнительных сетевых протоколов или
неустановленных серверных аддонов не заявляется. Старые save/item ID не меняются.

## Регрессионная проверка

В исходниках `src/gametest/potion-api` находится отдельный тестовый Fabric addon
с собственным mod ID, эффектами, зельями, рецептом с тегом, Fabric NBT ingredient
и тестами настоящего сервера и Potion Table. Запуск владельцем с Java 17:

```bash
./gradlew --no-daemon runPotionApiGameTest
```

Результаты для точной версии кандидата и ограничения локальной проверки см.
в QA-отчёте. Тестовый аддон не входит в основной JAR и не требуется игрокам.
