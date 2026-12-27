package de.teamlapen.vampirism.gametest.potion;

import de.teamlapen.vampirism.api.VReference;
import de.teamlapen.vampirism.api.VampirismAPI;
import de.teamlapen.vampirism.api.entity.effect.EffectInstanceWithSource;
import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.IExtendedBrewingRecipeRegistry;
import de.teamlapen.vampirism.blockentity.PotionTableBlockEntity;
import de.teamlapen.vampirism.core.ModBlocks;
import de.teamlapen.vampirism.core.ModEffects;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.core.VampirismComponentKeys;
import de.teamlapen.vampirism.effects.VampirismPotion;
import de.teamlapen.vampirism.entity.player.hunter.skills.HunterSkills;
import de.teamlapen.vampirism.inventory.PotionTableMenu;
import de.teamlapen.vampirism.recipes.ExtendedBrewingRecipeRegistry;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.concurrent.atomic.AtomicReference;

/** All recipes and addon registration tested against production server registry/menu/blocks. */
public final class PotionApiGameTest implements FabricGameTest {
    private static final IExtendedBrewingRecipeRegistry.IExtendedBrewingCapabilities NONE = new IExtendedBrewingRecipeRegistry.IExtendedBrewingCapabilities() {};
    private static IExtendedBrewingRecipeRegistry.IExtendedBrewingCapabilities caps(ExtendedPotionMix mix) {
        return new IExtendedBrewingRecipeRegistry.IExtendedBrewingCapabilities() {
            public boolean isDurableBrewing() { return mix.durable; }
            public boolean isConcentratedBrewing() { return mix.concentrated; }
            public boolean isMasterBrewing() { return mix.master; }
            public boolean isEfficientBrewing() { return mix.efficient; }
        };
    }
    private static ItemStack bottle(Potion potion) { return PotionUtils.setPotion(new ItemStack(Items.POTION), potion); }
    private static ItemStack blood() { return new ItemStack(ModItems.VAMPIRE_BLOOD_BOTTLE); }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 100)
    public void allBuiltinMixesUseRealBloodAndPreserveGates(GameTestHelper helper) {
        var registry = VampirismAPI.extendedBrewingRecipeRegistry();
        var builtins = registry.getPotionMixes().stream().filter(mix -> registry.getMixId(mix).isEmpty()).toList();
        helper.assertTrue(BuiltInRegistries.POTION.keySet().stream().filter(id -> id.getNamespace().equals("vampirism")).count() == 41,
                "retain exactly 41 Vampirism potion IDs");
        helper.assertTrue(builtins.size() == 86 && registry.isValidExtraIngredient(blood()), "all 86 recipes registered, blood admitted");
        int checked = 0;
        for (ExtendedPotionMix mix : builtins) {
            String label = BuiltInRegistries.POTION.getKey(mix.input.get()) + " -> " + BuiltInRegistries.POTION.getKey(mix.output.get())
                    + " efficient=" + mix.efficient;
            helper.assertTrue(mix.reagent2Count == 1 && mix.reagent2.orElseThrow().test(blood()), "blood ingredient must match: " + label);
            ItemStack[] choices = mix.reagent1.orElseThrow().getItems();
            helper.assertTrue(choices.length > 0, "main ingredient tag must resolve: " + label);
            for (ItemStack choice : choices) {
                ItemStack input = bottle(mix.input.get());
                ItemStack ingredient = choice.copyWithCount(mix.reagent1Count);
                var result = registry.getOutput(input, ingredient, blood(), caps(mix), true);
                helper.assertTrue(result.isPresent() && PotionUtils.getPotion(result.get().getLeft()) == mix.output.get()
                                && result.get().getMiddle() == mix.reagent1Count && result.get().getRight() == mix.reagent2Count,
                        "correct exact output and counts: " + label);
                helper.assertTrue(registry.getOutput(input, ingredient, ItemStack.EMPTY, caps(mix), true).isEmpty(), "no blood must refuse: " + label);
                helper.assertTrue(registry.getOutput(input, new ItemStack(Items.BEDROCK), blood(), caps(mix), true).isEmpty(), "wrong reagent: " + label);
                helper.assertTrue(registry.getOutput(input, choice.copyWithCount(mix.reagent1Count - 1), blood(), caps(mix), true).isEmpty(), "insufficient reagent: " + label);
                if (mix.durable || mix.concentrated || mix.master || mix.efficient) {
                    helper.assertTrue(registry.getOutput(input, ingredient, blood(), NONE, true).isEmpty(), "missing required skill: " + label);
                }
                checked++;
            }
        }
        var vanilla = registry.getOutput(bottle(Potions.WATER), new ItemStack(Items.NETHER_WART), ItemStack.EMPTY, NONE, false);
        helper.assertTrue(vanilla.isPresent() && PotionUtils.getPotion(vanilla.get().getLeft()) == Potions.AWKWARD && vanilla.get().getMiddle() == 1
                        && vanilla.get().getRight() == 0, "vanilla fallback unchanged");
        helper.assertTrue(registry.getOutput(bottle(Potions.WATER), new ItemStack(Items.NETHER_WART), ItemStack.EMPTY, NONE, true).isEmpty(), "onlyExtended must not fall through");
        System.out.println("POTION_API_BUILTINS: potions=41 mixes=86 testedReagentAlternatives=" + checked + " all gates pass");
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 100)
    public void separateAddonScopeIdsTagsAndCustomIngredients(GameTestHelper helper) {
        var registry = VampirismAPI.extendedBrewingRecipeRegistry();
        helper.assertTrue(PotionApiAddonFixture.invocations == 1 && PotionApiAddonFixture.rejected == 8, "one managed callback, all eight invalid declarations rejected");
        helper.assertTrue(BuiltInRegistries.MOB_EFFECT.get(PotionApiAddonFixture.id("probe_effect")) == PotionApiAddonFixture.EFFECT
                        && BuiltInRegistries.POTION.get(PotionApiAddonFixture.id("normal_potion")) == PotionApiAddonFixture.NORMAL
                        && BuiltInRegistries.POTION.get(PotionApiAddonFixture.id("hunter_potion")) == PotionApiAddonFixture.HUNTER,
                "independent addon namespaced vanilla registry content");
        helper.assertTrue(PotionApiAddonFixture.HUNTER instanceof VampirismPotion.HunterPotion
                        && !(PotionApiAddonFixture.NORMAL instanceof VampirismPotion.HunterPotion), "factory classification");
        var addons = registry.getPotionMixes().stream().filter(m -> registry.getMixId(m).isPresent()).toList();
        helper.assertTrue(addons.size() == 5 && registry.getPotionMixes().size() == 91, "addon has five variants, no rejected declarations leaked");
        for (String id : new String[]{"hunter_mix/normal", "hunter_mix/efficient", "normal_mix/normal", "custom_mix/normal", "late_mix/normal"}) {
            helper.assertTrue(addons.stream().anyMatch(m -> registry.getMixId(m).orElseThrow().equals(PotionApiAddonFixture.id(id))), "stable addon ID " + id);
        }
        var normal = addons.stream().filter(m -> m.getRegistrationId().orElseThrow().equals(PotionApiAddonFixture.id("hunter_mix/normal"))).findFirst().orElseThrow();
        var eff = addons.stream().filter(m -> m.getRegistrationId().orElseThrow().equals(PotionApiAddonFixture.id("hunter_mix/efficient"))).findFirst().orElseThrow();
        for (ItemStack item : new ItemStack[]{new ItemStack(Items.LAPIS_LAZULI, 4), new ItemStack(Items.AMETHYST_SHARD, 4)}) {
            var normalOut = registry.getOutput(bottle(Potions.AWKWARD), item, blood(), caps(normal), true);
            var efficient = registry.getOutput(bottle(Potions.AWKWARD), item, blood(), caps(eff), true);
            helper.assertTrue(normalOut.isPresent() && normalOut.get().getMiddle() == 4 && efficient.isPresent()
                            && efficient.get().getMiddle() == 2 && PotionUtils.getPotion(efficient.get().getLeft()) == PotionApiAddonFixture.HUNTER,
                    "tagged addon recipe matches after load, efficient priority");
        }
        var custom = addons.stream().filter(m -> m.getRegistrationId().orElseThrow().equals(PotionApiAddonFixture.id("custom_mix/normal"))).findFirst().orElseThrow();
        helper.assertTrue(custom.reagent1.orElseThrow() != PotionApiAddonFixture.customIngredient
                        && custom.reagent1.orElseThrow().toJson().equals(PotionApiAddonFixture.customIngredient.toJson()),
                "Fabric custom ingredient serializer preserves NBT predicate and rebuilds nested tag caches");
        helper.assertTrue(registry.getOutput(bottle(Potions.THICK), PotionApiAddonFixture.markedPaper(), new ItemStack(Items.DRAGON_BREATH), NONE, true).isPresent()
                        && registry.getOutput(bottle(Potions.THICK), new ItemStack(Items.PAPER), new ItemStack(Items.DRAGON_BREATH), NONE, true).isEmpty(),
                "Fabric NBT custom ingredient retains predicate semantics");
        ItemStack taggedMap = new ItemStack(Items.MAP);
        taggedMap.getOrCreateTag().putString("potion_api_probe", "required");
        helper.assertTrue(registry.getOutput(bottle(Potions.THICK), taggedMap, new ItemStack(Items.DRAGON_BREATH), NONE, true).isPresent(),
                "Fabric custom NBT predicate also accepts the second resolved nested tag member");
        helper.assertTrue(registry.getOutput(bottle(Potions.MUNDANE), PotionApiAddonFixture.markedPaper(), ItemStack.EMPTY, NONE, true).isPresent()
                        && registry.getOutput(bottle(Potions.MUNDANE), new ItemStack(Items.PAPER), ItemStack.EMPTY, NONE, true).isEmpty()
                        && registry.getOutput(bottle(Potions.MUNDANE), new ItemStack(Items.BEDROCK), ItemStack.EMPTY, NONE, true).isEmpty(),
                "late serializer decodes the frozen nested NBT/tag declaration, not a mutable addon object");
        helper.assertTrue(PotionApiAddonFixture.rejects(() -> PotionApiAddonFixture.closedHandle.addMix(PotionApiAddonFixture.id("late"), normal)) == 1,
                "managed handle must close after callback");
        // Independent legacy-registry control: potion suppliers may resolve later and old API remains callable.
        var legacy = new ExtendedBrewingRecipeRegistry();
        AtomicReference<Potion> input = new AtomicReference<>(), output = new AtomicReference<>();
        legacy.addMix(new ExtendedPotionMix.Builder(input::get, output::get).ingredient(() -> Ingredient.of(Items.PAPER)).build());
        helper.assertTrue(legacy.getPotionMixes().size() == 1, "legacy addMix does not eagerly resolve potion suppliers");
        input.set(Potions.AWKWARD); output.set(PotionApiAddonFixture.NORMAL);
        helper.assertTrue(legacy.getOutput(bottle(Potions.AWKWARD), new ItemStack(Items.PAPER), ItemStack.EMPTY, NONE, true).isPresent(), "legacy registry still usable once suppliers resolve");
        // Distinguish the existing table input-side rule from ordinary brewing stand conversion.
        ItemStack neutralSplash = PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.AWKWARD);
        var existingThrowable = registry.getOutput(neutralSplash, new ItemStack(Items.LAPIS_LAZULI, 4), blood(), caps(normal), true);
        helper.assertTrue(existingThrowable.isPresent() && existingThrowable.get().getLeft().is(Items.SPLASH_POTION)
                        && PotionUtils.getPotion(existingThrowable.get().getLeft()) == PotionApiAddonFixture.HUNTER,
                "retain historical neutral throwable input to hunter potion table rule");
        helper.assertTrue(registry.getOutput(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.LONG_SWIFTNESS),
                new ItemStack(Items.REDSTONE_BLOCK, 32), blood(), caps(normal), true).isEmpty(), "beneficial throwable input remains disallowed");
        System.out.println("POTION_API_ADDON: 5 stable variants (late serializer and frozen nested predicate), 8 rejected operations, tag and NBT predicates retained, legacy late supplier OK");
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 280)
    public void addonPotionTableBrewsNormalBatch(GameTestHelper helper) { testBatch(helper, false); }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 280)
    public void addonPotionTableBrewsEfficientBatch(GameTestHelper helper) { testBatch(helper, true); }

    private static PotionTableBlockEntity placeTable(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        helper.getLevel().setBlock(pos, ModBlocks.POTION_TABLE.defaultBlockState(), 3);
        BlockEntity be = helper.getLevel().getBlockEntity(pos);
        helper.assertTrue(be instanceof PotionTableBlockEntity, "production Potion Table block entity");
        return (PotionTableBlockEntity) be;
    }

    private static ServerPlayer hunter(GameTestHelper helper, BlockPos pos, boolean efficient) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        owner.setPos(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 1.5D);
        helper.assertTrue(VampirismComponentKeys.FACTION_HANDLER.get(owner).setFactionAndLevel(VReference.HUNTER_FACTION, 14), "Hunter owner fixture");
        var skills = VampirismComponentKeys.HUNTER_PLAYER.get(owner).getSkillHandler();
        skills.enableSkill(HunterSkills.DURABLE_BREWING);
        if (efficient) skills.enableSkill(HunterSkills.EFFICIENT_BREWING);
        helper.assertTrue(skills.isSkillEnabled(HunterSkills.DURABLE_BREWING)
                        && skills.isSkillEnabled(HunterSkills.EFFICIENT_BREWING) == efficient, "expected actual Hunter capabilities");
        return owner;
    }

    private static void testBatch(GameTestHelper helper, boolean efficient) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var table = placeTable(helper, pos);
        ServerPlayer owner = hunter(helper, pos, efficient);
        table.setOwner(owner);
        PotionTableMenu menu = new PotionTableMenu(55, owner.getInventory(), ContainerLevelAccess.create(helper.getLevel(), pos), table, false, new SimpleContainerData(2));
        ItemStack ingredient = new ItemStack(Items.LAPIS_LAZULI, 4);
        ItemStack extra = new ItemStack(ModItems.VAMPIRE_BLOOD_BOTTLE, 2);
        helper.assertTrue(menu.getSlot(1).mayPlace(extra) && menu.getSlot(2).mayPlace(ingredient) && menu.getSlot(3).mayPlace(bottle(Potions.AWKWARD)), "production menu recognizes registered addon mix");
        table.setItem(0, new ItemStack(Items.BLAZE_POWDER));
        table.setItem(1, extra);
        table.setItem(2, ingredient);
        for (int i = 3; i <= 5; i++) table.setItem(i, bottle(Potions.AWKWARD));
        helper.runAtTickTime(205, () -> {
            for (int i = 3; i <= 5; i++) helper.assertTrue(PotionUtils.getPotion(table.getItem(i)) == PotionApiAddonFixture.HUNTER, "every table bottle has addon potion");
            helper.assertTrue(table.getItem(2).getCount() == (efficient ? 2 : 0)
                            && table.getItem(1).is(ModItems.VAMPIRE_BLOOD_BOTTLE) && table.getItem(1).getCount() == 1
                            && table.getFuel() == 19 && table.getBrewTime() == 0,
                    "one shared normal/efficient ingredient batch, blood and fuel consumed exactly once");
            owner.discard();
            helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 280)
    public void addonPotionTableReturnsOnlyConsumedRemainders(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var table = placeTable(helper, pos);
        ServerPlayer owner = hunter(helper, pos, false);
        table.setOwner(owner);
        PotionTableMenu menu = new PotionTableMenu(56, owner.getInventory(), ContainerLevelAccess.create(helper.getLevel(), pos), table, false, new SimpleContainerData(2));
        helper.assertTrue(Items.DRAGON_BREATH.hasCraftingRemainingItem() && Items.DRAGON_BREATH.getCraftingRemainingItem() == Items.GLASS_BOTTLE,
                "real vanilla reagent with crafting remainder");
        helper.assertTrue(menu.getSlot(1).mayPlace(new ItemStack(Items.DRAGON_BREATH)) && menu.getSlot(2).mayPlace(new ItemStack(Items.DRAGON_BREATH)), "addon accepts main and extra ingredient from its declared recipes");
        table.setItem(0, new ItemStack(Items.BLAZE_POWDER));
        table.setItem(1, new ItemStack(Items.DRAGON_BREATH)); // intentionally unused by normal_mix
        table.setItem(2, new ItemStack(Items.DRAGON_BREATH, 2));
        table.setItem(3, bottle(Potions.WATER));
        helper.runAtTickTime(205, () -> {
            helper.assertTrue(PotionUtils.getPotion(table.getItem(3)) == PotionApiAddonFixture.NORMAL, "ordinary addon potion produced");
            helper.assertTrue(table.getItem(2).is(Items.GLASS_BOTTLE) && table.getItem(2).getCount() == 2, "return one remainder for each of the two consumed ingredients");
            helper.assertTrue(table.getItem(1).is(Items.DRAGON_BREATH) && table.getItem(1).getCount() == 1, "unused extra ingredient preserved");
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2), entity -> entity.getItem().is(Items.GLASS_BOTTLE)).isEmpty(), "no duplicate remainder dropped beside table");
            owner.discard(); helper.succeed();
        });
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 280)
    public void addonPotionTableReturnsRemainderFromPartlyConsumedExtra(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var table = placeTable(helper, pos);
        ServerPlayer owner = hunter(helper, pos, false);
        table.setOwner(owner);
        table.setItem(0, new ItemStack(Items.BLAZE_POWDER));
        table.setItem(1, new ItemStack(Items.DRAGON_BREATH, 2));
        table.setItem(2, PotionApiAddonFixture.markedPaper());
        table.setItem(3, bottle(Potions.THICK));
        // Wait for the actual server tick completion; count the nearby remainder
        // immediately, before the dropped bottle can leave the test arena.
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(PotionUtils.getPotion(table.getItem(3)) == PotionApiAddonFixture.NORMAL, "custom NBT/tag recipe produced"))
                .thenExecute(() -> {
            helper.assertTrue(table.getItem(1).is(Items.DRAGON_BREATH) && table.getItem(1).getCount() == 1 && table.getItem(2).isEmpty(),
                    "main consumed once, extra partly consumed");
            int bottles = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2), entity -> entity.getItem().is(Items.GLASS_BOTTLE))
                    .stream().mapToInt(entity -> entity.getItem().getCount()).sum();
            helper.assertTrue(bottles == 1, "exactly one remainder returned from the partially consumed extra stack");
            owner.discard();
        }).thenSucceed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 100)
    public void addonPotionEffectAndFactionConsumption(GameTestHelper helper) {
        for (int type = 0; type < 3; type++) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            if (type != 0) helper.assertTrue(VampirismComponentKeys.FACTION_HANDLER.get(player).setFactionAndLevel(type == 1 ? VReference.HUNTER_FACTION : VReference.VAMPIRE_FACTION, 1), "faction fixture");
            ItemStack ordinary = bottle(PotionApiAddonFixture.NORMAL);
            ordinary.getItem().finishUsingItem(ordinary, helper.getLevel(), player);
            helper.assertTrue(player.hasEffect(PotionApiAddonFixture.EFFECT) && !player.hasEffect(ModEffects.POISON.get()), "ordinary addon effect has no HunterPotion penalty");
            player.removeEffect(PotionApiAddonFixture.EFFECT);
            ItemStack hunter = bottle(PotionApiAddonFixture.HUNTER);
            hunter.getItem().finishUsingItem(hunter, helper.getLevel(), player);
            helper.assertTrue(player.hasEffect(PotionApiAddonFixture.EFFECT), "managed hunter potion has its own registered effect");
            helper.assertTrue(player.hasEffect(ModEffects.POISON.get()) == (type != 1), "existing hunter/nonhunter consequence retained");
            helper.assertTrue(!PotionBrewingGuard.canSplash(bottle(PotionApiAddonFixture.HUNTER)), "beneficial hunter potion not convertible to splash");
            player.removeAllEffects(); player.discard();
        }
        MobEffectInstance effect = new MobEffectInstance(PotionApiAddonFixture.EFFECT, 123, 1);
        ((EffectInstanceWithSource) effect).setSource(PotionApiAddonFixture.id("probe_source"));
        var loaded = MobEffectInstance.load(effect.save(new CompoundTag()));
        helper.assertTrue(loaded != null && loaded.getEffect() == PotionApiAddonFixture.EFFECT && loaded.getDuration() == 123
                        && PotionApiAddonFixture.id("probe_source").equals(((EffectInstanceWithSource) loaded).getSource()), "registered addon effect/source survives real NBT serialization");
        helper.succeed();
    }

    private static final class PotionBrewingGuard {
        static boolean canSplash(ItemStack stack) {
            return net.minecraft.world.item.alchemy.PotionBrewing.hasMix(stack, new ItemStack(Items.GUNPOWDER));
        }
    }
}
