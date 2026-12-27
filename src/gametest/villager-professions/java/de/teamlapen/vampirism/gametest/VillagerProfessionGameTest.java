package de.teamlapen.vampirism.gametest;

import de.teamlapen.vampirism.core.ModBlocks;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.core.ModTags;
import de.teamlapen.vampirism.core.ModVillage;
import de.teamlapen.vampirism.entity.villager.VampirismVillagerTrades;
import de.teamlapen.vampirism.blockentity.TotemBlockEntity;
import de.teamlapen.vampirism.gametest.support.GameTestFixtures;
import de.teamlapen.vampirism.world.FactionVillageData;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import java.util.LinkedHashMap;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Headless production-path checks for custom villager work sites and trades. */
public final class VillagerProfessionGameTest {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_poi_contract", timeoutTicks = 120)
    public void professionPoiAndTagContractsMatchForge(GameTestHelper helper) {
        boolean valid = id(BuiltInRegistries.POINT_OF_INTEREST_TYPE.getKey(ModVillage.HUNTER_TOTEM), "hunter_totem")
                && id(BuiltInRegistries.POINT_OF_INTEREST_TYPE.getKey(ModVillage.VAMPIRE_TOTEM), "vampire_totem")
                && id(BuiltInRegistries.POINT_OF_INTEREST_TYPE.getKey(ModVillage.NO_FACTION_TOTEM), "no_faction_totem")
                && id(BuiltInRegistries.POINT_OF_INTEREST_TYPE.getKey(ModVillage.CHURCH_ALTAR), "church_altar")
                && id(BuiltInRegistries.VILLAGER_PROFESSION.getKey(ModVillage.HUNTER_EXPERT), "hunter_expert")
                && id(BuiltInRegistries.VILLAGER_PROFESSION.getKey(ModVillage.VAMPIRE_EXPERT), "vampire_expert")
                && id(BuiltInRegistries.VILLAGER_PROFESSION.getKey(ModVillage.PRIEST), "priest")
                && ModVillage.HUNTER_TOTEM.maxTickets() == 1 && ModVillage.HUNTER_TOTEM.validRange() == 1
                && ModVillage.VAMPIRE_TOTEM.maxTickets() == 1 && ModVillage.VAMPIRE_TOTEM.validRange() == 1
                && ModVillage.NO_FACTION_TOTEM.maxTickets() == 1 && ModVillage.NO_FACTION_TOTEM.validRange() == 1
                && ModVillage.CHURCH_ALTAR.maxTickets() == 1 && ModVillage.CHURCH_ALTAR.validRange() == 1
                && hasExactStates(ModVillage.HUNTER_TOTEM, ModBlocks.TOTEM_TOP_VAMPIRISM_HUNTER,
                        ModBlocks.TOTEM_TOP_VAMPIRISM_HUNTER_CRAFTED)
                && hasExactStates(ModVillage.VAMPIRE_TOTEM, ModBlocks.TOTEM_TOP_VAMPIRISM_VAMPIRE,
                        ModBlocks.TOTEM_TOP_VAMPIRISM_VAMPIRE_CRAFTED)
                && hasExactStates(ModVillage.NO_FACTION_TOTEM, ModBlocks.TOTEM_TOP, ModBlocks.TOTEM_TOP_CRAFTED)
                && hasExactStates(ModVillage.CHURCH_ALTAR, ModBlocks.ALTAR_CLEANSING)
                && poiHolder(ModVillage.HUNTER_TOTEM).is(ModTags.PoiTypes.HAS_FACTION)
                && poiHolder(ModVillage.HUNTER_TOTEM).is(ModTags.PoiTypes.IS_HUNTER)
                && poiHolder(ModVillage.VAMPIRE_TOTEM).is(ModTags.PoiTypes.HAS_FACTION)
                && poiHolder(ModVillage.VAMPIRE_TOTEM).is(ModTags.PoiTypes.IS_VAMPIRE)
                && poiHolder(ModVillage.NO_FACTION_TOTEM).is(ModTags.PoiTypes.HAS_FACTION)
                && !poiHolder(ModVillage.NO_FACTION_TOTEM).is(PoiTypeTags.ACQUIRABLE_JOB_SITE)
                && poiHolder(ModVillage.CHURCH_ALTAR).is(PoiTypeTags.ACQUIRABLE_JOB_SITE)
                && ModVillage.HUNTER_EXPERT.workSound() == null
                && ModVillage.VAMPIRE_EXPERT.workSound() == null
                && ModVillage.PRIEST.workSound() == ModSoundsHolder.blessingMusic()
                && professionTagContains(ModVillage.HUNTER_EXPERT, ModTags.Professions.HAS_FACTION)
                && professionTagContains(ModVillage.VAMPIRE_EXPERT, ModTags.Professions.HAS_FACTION)
                && !professionTagContains(ModVillage.PRIEST, ModTags.Professions.HAS_FACTION);

        helper.assertTrue(valid,
                "Forge POI IDs/states/tickets, vanilla POI tags, profession IDs/tags, and Priest work sound must be registered with matching semantics");
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_trade_pools", timeoutTicks = 120)
    public void allProfessionTradePoolsAndOffersMatchForge(GameTestHelper helper) {
        Map<Integer, VillagerTrades.ItemListing[]> priest = table(ModVillage.PRIEST);
        Map<Integer, VillagerTrades.ItemListing[]> hunter = table(ModVillage.HUNTER_EXPERT);
        Map<Integer, VillagerTrades.ItemListing[]> vampire = table(ModVillage.VAMPIRE_EXPERT);
        boolean pools = hasLengths(priest, 2, 4, 1, 1, 1)
                && hasLengths(hunter, 6, 11, 9, 1, 4)
                && hasLengths(vampire, 4, 3, 2, 2, 4);

        ServerLevel level = helper.getLevel();
        Villager entity = EntityType.VILLAGER.create(level);
        MerchantOffer priestOffer = priest.get(1)[0].getOffer(entity, RandomSource.create(41));
        MerchantOffer hunterOffer = hunter.get(1)[0].getOffer(entity, RandomSource.create(42));
        MerchantOffer vampireOffer = vampire.get(1)[0].getOffer(entity, RandomSource.create(43));
        MerchantOffer convertedBottleOffer = ModVillage.CONVERTED_TRADES[2].getOffer(entity, RandomSource.create(44));

        boolean offerValues = priestOffer != null
                && priestOffer.getCostA().is(ModItems.PURE_SALT)
                && priestOffer.getCostA().getCount() == 25
                && priestOffer.getResult().is(Items.EMERALD) && priestOffer.getResult().getCount() == 1
                && priestOffer.getMaxUses() == 2 && priestOffer.getXp() == 4
                && hunterOffer != null
                && hunterOffer.getCostA().is(ModItems.SOUL_ORB_VAMPIRE)
                && hunterOffer.getCostA().getCount() >= 10 && hunterOffer.getCostA().getCount() < 20
                && hunterOffer.getResult().is(ModItems.ITEM_GARLIC)
                && hunterOffer.getResult().getCount() >= 2 && hunterOffer.getResult().getCount() < 5
                && hunterOffer.getMaxUses() == 8 && hunterOffer.getXp() == 2
                && Math.abs(hunterOffer.getPriceMultiplier() - 0.2F) < 0.0001F
                && vampireOffer != null
                && vampireOffer.getCostA().is(ModItems.HUMAN_HEART)
                && vampireOffer.getCostA().getCount() >= 10 && vampireOffer.getCostA().getCount() < 15
                && vampireOffer.getResult().is(ModItems.PURE_BLOOD_0)
                && vampireOffer.getResult().getCount() == 1
                && vampireOffer.getMaxUses() == 8 && vampireOffer.getXp() == 2
                && convertedBottleOffer != null
                && convertedBottleOffer.getCostA().is(Items.EMERALD)
                && convertedBottleOffer.getResult().is(ModItems.BLOOD_BOTTLE)
                && convertedBottleOffer.getResult().getCount() == 1
                && convertedBottleOffer.getResult().getDamageValue() == 9
                && convertedBottleOffer.getMaxUses() == 20 && convertedBottleOffer.getXp() == 2;

        helper.assertTrue(pools && offerValues,
                "registered candidate arrays must retain Forge counts and offer data; pool sizes="
                        + tableSummary(priest) + '/' + tableSummary(hunter) + '/' + tableSummary(vampire)
                        + " priest=" + offerSummary(priestOffer)
                        + " hunter=" + offerSummary(hunterOffer)
                        + " vampire=" + offerSummary(vampireOffer)
                        + " convertedBottle=" + offerSummary(convertedBottleOffer));
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_merchant_menu", timeoutTicks = 160)
    public void realMerchantMenuConsumesAndRewardsEachProfessionOffer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        player.setPos(anchor.getX() + 0.5D, anchor.getY() + 1.0D, anchor.getZ() + 0.5D);

        boolean priest = executeMenuTrade(helper, player, level, ModVillage.PRIEST, table(ModVillage.PRIEST).get(1)[0],
                anchor, 1001);
        boolean hunter = executeMenuTrade(helper, player, level, ModVillage.HUNTER_EXPERT,
                table(ModVillage.HUNTER_EXPERT).get(1)[0], anchor.offset(3, 0, 0), 1002);
        boolean vampire = executeMenuTrade(helper, player, level, ModVillage.VAMPIRE_EXPERT,
                table(ModVillage.VAMPIRE_EXPERT).get(1)[0], anchor.offset(6, 0, 0), 1003);

        helper.assertTrue(priest && hunter && vampire,
                "the production MerchantMenu result callback must consume the exact registered input, increment uses/XP, and deliver its offer output for all three professions");
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_hunter_claim", timeoutTicks = 420)
    public void unemployedVillagerNaturallyClaimsHunterTotemProfession(GameTestHelper helper) {
        assertNaturalProfession(helper, ModBlocks.TOTEM_TOP_VAMPIRISM_HUNTER, ModVillage.HUNTER_EXPERT, "hunter expert", true);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_vampire_claim", timeoutTicks = 420)
    public void unemployedVillagerNaturallyClaimsVampireTotemProfession(GameTestHelper helper) {
        assertNaturalProfession(helper, ModBlocks.TOTEM_TOP_VAMPIRISM_VAMPIRE, ModVillage.VAMPIRE_EXPERT, "vampire expert", true);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_priest_claim", timeoutTicks = 420)
    public void unemployedVillagerNaturallyClaimsChurchAltarProfession(GameTestHelper helper) {
        assertNaturalProfession(helper, ModBlocks.ALTAR_CLEANSING, ModVillage.PRIEST, "priest", false);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_neutral_control", timeoutTicks = 420)
    public void neutralTotemDoesNotAssignFactionProfessionAndVanillaFarmerStillWorks(GameTestHelper helper) {
        assertNaturalProfession(helper, ModBlocks.TOTEM_TOP, VillagerProfession.NONE, "neutral totem", true);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_farmer_control", timeoutTicks = 420)
    public void vanillaFarmerProfessionStillAcquiresComposter(GameTestHelper helper) {
        assertNaturalProfession(helper, Blocks.COMPOSTER, VillagerProfession.FARMER, "vanilla farmer", false);
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "f42_offer_serialization", timeoutTicks = 120)
    public void offerSerializationPreservesDamageAndUsageState(GameTestHelper helper) {
        Villager villager = EntityType.VILLAGER.create(helper.getLevel());
        MerchantOffer original = ModVillage.CONVERTED_TRADES[2].getOffer(villager, RandomSource.create(90));
        original.increaseUses();
        MerchantOffer restored = new MerchantOffer(original.createTag());
        helper.assertTrue(restored.getCostA().is(Items.EMERALD)
                        && restored.getResult().is(ModItems.BLOOD_BOTTLE)
                        && restored.getResult().getDamageValue() == 9
                        && restored.getUses() == 1
                        && restored.getMaxUses() == 20
                        && restored.getXp() == 2,
                "vanilla offer NBT must preserve damaged bottle stack and usage progression");
        helper.succeed();
    }

    private static void assertNaturalProfession(GameTestHelper helper, Block jobBlock,
                                                VillagerProfession expected, String label, boolean totem) {
        ProfessionArena arena = new ProfessionArena(helper, totem);
        ServerLevel level = helper.getLevel();
        BlockPos jobPos = arena.floor.offset(5, totem ? 2 : 1, 5);
        PoiType expectedPoi = expected == ModVillage.HUNTER_EXPERT ? ModVillage.HUNTER_TOTEM
                : expected == ModVillage.VAMPIRE_EXPERT ? ModVillage.VAMPIRE_TOTEM
                : expected == ModVillage.PRIEST ? ModVillage.CHURCH_ALTAR
                : expected == VillagerProfession.NONE ? ModVillage.NO_FACTION_TOTEM : null;
        // Real block placement registers POIs asynchronously on the level. Wait for a fixed
        // server-tick boundary before installing the faction totem; it must see the village.
        helper.runAfterDelay(20, () -> {
            arena.assertVillagePoiFixture(totem);
            if (totem) {
                arena.set(jobPos.below(), ModBlocks.TOTEM_BASE.defaultBlockState());
                arena.set(jobPos.east().below(), Blocks.STONE.defaultBlockState());
            }
            arena.set(jobPos, jobBlock.defaultBlockState());
            Runnable assertJob = () -> {
                helper.assertTrue(level.getBlockState(jobPos).is(jobBlock), label + " original job block remains");
                var poi = level.getPoiManager().getType(jobPos);
                helper.assertTrue(poi.isPresent() && (expectedPoi == null ? poi.get().is(PoiTypes.FARMER)
                                : poi.get().value() == expectedPoi),
                        label + " real expected POI is present at " + jobPos + " actual=" + poi);
                if (totem) {
                    helper.assertTrue(level.getBlockEntity(jobPos) instanceof TotemBlockEntity t
                                    && t.isComplete() && t.isInsideVillage() && !t.isDisabled(),
                            label + " real totem is a valid, non-overlapping village controller");
                }
            };
            helper.runAfterDelay(60, () -> {
                assertJob.run();
                if (totem && expected != VillagerProfession.NONE) {
                    TotemBlockEntity controller = (TotemBlockEntity) level.getBlockEntity(jobPos);
                    helper.assertTrue(controller.getControllingFaction() != null
                                    && FactionVillageData.get(level).isPopulationConvertedFor(jobPos,
                                    controller.getControllingFaction().getID()),
                            "existing faction village completed its ordinary generated-population lifecycle before the new resident arrives");
                }
                // Place an ordinary, newly arrived villager beside the actual job site on
                // the walkable platform. Never assign this subject a profession or job memory.
                Villager villager = arena.villagerAt(jobPos.east(), false);
                helper.assertTrue(villager.getVillagerData().getProfession() == VillagerProfession.NONE
                                && !villager.isBaby()
                                && !villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE),
                        "natural acquisition fixture starts with an adult unemployed villager without a job memory");
                helper.runAfterDelay(100, assertJob);
                helper.runAfterDelay(200, assertJob);
                helper.runAfterDelay(300, () -> {
                    assertJob.run();
                    var poi = level.getPoiManager().getType(jobPos);
                    helper.assertTrue(villager.isAlive() && !villager.isRemoved()
                                    && villager.getVillagerData().getProfession() == expected,
                            "an unemployed adult villager must claim the real registered job site through vanilla AI: expected "
                                    + label + ", got " + BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                                    villager.getVillagerData().getProfession()) + ", jobPoi=" + poi
                                    + ", position=" + jobPos + ", villager=" + villager.blockPosition());
                    if (expected != VillagerProfession.NONE) {
                        helper.assertTrue(villager.getBrain().getMemory(MemoryModuleType.JOB_SITE)
                                        .filter(site -> site.dimension().equals(level.dimension()) && site.pos().equals(jobPos))
                                        .isPresent(),
                                "the real acquired JOB_SITE points to the exact registered profession block");
                    } else {
                        helper.assertTrue(villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).isEmpty(),
                                "neutral totem is not an acquirable faction profession");
                    }
                    helper.succeed();
                });
            });
        });
    }

    /** One actual isolated village arena, removed even on timeout/failure.
     * Other resident villagers are nitwits, not competing unemployed subjects.
     * Two real non-faction workstations count toward village validity, but are
     * in a separate enclosed room, so the new resident must path to the job tested. */
    private static final class ProfessionArena {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos floor;
        final Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        final java.util.List<BlockPos> beds = new java.util.ArrayList<>();
        final java.util.List<BlockPos> workstations = new java.util.ArrayList<>();

        ProfessionArena(GameTestHelper helper, boolean village) {
            this.helper = helper;
            this.level = helper.getLevel();
            // The empty structure's flat ground is too small; use a covered, bounded arena
            // in the same loaded chunk columns, high above unrelated test structures.
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            floor = new BlockPos((origin.getX() & ~15), origin.getY() + 140, (origin.getZ() & ~15));
            long oldTime = level.getDayTime();
            level.setDayTime(6000L);
            GameTestFixtures.onFinish(helper, () -> {
                // Remove the initial residents' actual converted replacements too, only
                // inside this enclosed disposable arena; no unbounded global cleanup.
                level.getEntitiesOfClass(Villager.class, new AABB(floor, floor.offset(16, 5, 16)))
                        .forEach(Villager::discard);
                var reversed = new java.util.ArrayList<>(previous.entrySet());
                java.util.Collections.reverse(reversed);
                reversed.forEach(e -> level.setBlock(e.getKey(), e.getValue(), 3));
                level.setDayTime(oldTime);
            });
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                set(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                set(floor.offset(x, 4, z), Blocks.STONE.defaultBlockState());
                for (int y = 1; y < 4; y++) {
                    if (x == 0 || z == 0 || x == 15 || z == 15 || (village && x == 10)) {
                        set(floor.offset(x, y, z), Blocks.STONE.defaultBlockState());
                    } else {
                        set(floor.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            int bedCount = village ? 4 : 1;
            for (int i = 0; i < bedCount; i++) {
                BlockPos foot = floor.offset(2 + i * 2, 1, 12);
                BlockPos head = foot.relative(Direction.SOUTH);
                var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
                set(foot, state.setValue(BedBlock.PART, BedPart.FOOT));
                set(head, state.setValue(BedBlock.PART, BedPart.HEAD));
                beds.add(head);
            }
            if (village) {
                BlockPos first = floor.offset(12, 1, 4), second = floor.offset(12, 1, 10);
                set(first, Blocks.COMPOSTER.defaultBlockState()); workstations.add(first);
                set(second, Blocks.BARREL.defaultBlockState()); workstations.add(second);
                for (int i = 0; i < 4; i++) villagerAt(floor.offset(12, 1, 5 + i), true);
            }
        }

        void set(BlockPos pos, BlockState state) {
            previous.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlock(pos, state, 3);
        }

        void assertVillagePoiFixture(boolean village) {
            for (BlockPos bed : beds) {
                helper.assertTrue(level.getBlockState(bed).is(Blocks.RED_BED)
                                && level.getBlockState(bed).getValue(BedBlock.PART) == BedPart.HEAD
                                && level.getPoiManager().getType(bed).filter(poi -> poi.is(PoiTypes.HOME)).isPresent(),
                        "valid bed head is a real registered HOME POI at " + bed);
            }
            if (village) {
                helper.assertTrue(beds.size() == 4 && workstations.size() == 2,
                        "four real homes and two separate workstations support the village");
                for (BlockPos pos : workstations) {
                    helper.assertTrue(level.getPoiManager().getType(pos).filter(poi -> poi.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).isPresent(),
                            "actual non-faction workstation registered: " + pos);
                }
            }
        }

        Villager villagerAt(BlockPos pos, boolean resident) {
            Villager villager = EntityType.VILLAGER.create(level);
            helper.assertTrue(villager != null, "vanilla villager fixture exists");
            villager.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
            villager.setVillagerData(new VillagerData(VillagerType.PLAINS,
                    resident ? VillagerProfession.NITWIT : VillagerProfession.NONE, 1));
            villager.setPersistenceRequired();
            villager.setNoAi(resident);
            helper.assertTrue(level.addFreshEntity(villager), "registered actual villager in owned arena");
            GameTestFixtures.cleanUp(helper, villager);
            return villager;
        }
    }

    private static boolean executeMenuTrade(GameTestHelper helper, ServerPlayer player, ServerLevel level,
                                            VillagerProfession profession, VillagerTrades.ItemListing listing,
                                            BlockPos pos, int containerId) {
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setPos(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, profession, 1));
        MerchantOffer offer = listing.getOffer(villager, RandomSource.create(containerId));
        if (offer == null || !offer.getCostB().isEmpty()) {
            return false;
        }
        MerchantOffers offers = new MerchantOffers();
        offers.add(offer);
        villager.setOffers(offers);
        level.addFreshEntity(villager);

        player.setPos(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 1.5D);
        player.getInventory().setItem(0, offer.getCostA().copy());
        MerchantMenu menu = new MerchantMenu(containerId, player.getInventory(), villager);
        player.containerMenu = menu;
        int xpBefore = villager.getVillagerXp();
        menu.clicked(30, 0, ClickType.PICKUP, player);
        menu.clicked(0, 0, ClickType.PICKUP, player);
        boolean resultReady = menu.getSlot(2).hasItem()
                && ItemStack.isSameItemSameTags(menu.getSlot(2).getItem(), offer.getResult());
        if (resultReady) {
            menu.clicked(2, 0, ClickType.PICKUP, player);
        }
        ItemStack received = menu.getCarried();
        boolean outputMatches = received.getItem() == offer.getResult().getItem()
                && received.getCount() == offer.getResult().getCount()
                && received.getDamageValue() == offer.getResult().getDamageValue();
        boolean inputsConsumed = menu.getSlot(0).getItem().isEmpty() && menu.getSlot(1).getItem().isEmpty();
        boolean committed = offer.getUses() == 1 && villager.getVillagerXp() > xpBefore;
        menu.removed(player);
        return resultReady && outputMatches && inputsConsumed && committed;
    }

    private static Map<Integer, VillagerTrades.ItemListing[]> table(VillagerProfession profession) {
        return VillagerTrades.TRADES.get(profession);
    }

    private static boolean hasLengths(Map<Integer, VillagerTrades.ItemListing[]> table, int... expected) {
        if (table == null || table.size() != expected.length) {
            return false;
        }
        for (int level = 1; level <= expected.length; level++) {
            VillagerTrades.ItemListing[] entries = table.get(level);
            if (entries == null || entries.length != expected[level - 1]) {
                return false;
            }
        }
        return true;
    }

    private static String tableSummary(Map<Integer, VillagerTrades.ItemListing[]> table) {
        if (table == null) {
            return "null";
        }
        return table.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + ":" + entry.getValue().length)
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private static String offerSummary(MerchantOffer offer) {
        if (offer == null) {
            return "null";
        }
        return "buy=" + offer.getCostA() + " sell=" + offer.getResult() + " uses=" + offer.getMaxUses()
                + " xp=" + offer.getXp() + " mult=" + offer.getPriceMultiplier();
    }

    private static boolean hasExactStates(PoiType poi, Block... blocks) {
        Set<BlockState> states = Arrays.stream(blocks)
                .flatMap(block -> block.getStateDefinition().getPossibleStates().stream())
                .collect(java.util.stream.Collectors.toSet());
        return poi.matchingStates().equals(states);
    }

    private static Holder<PoiType> poiHolder(PoiType poi) {
        ResourceKey<PoiType> key = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE,
                BuiltInRegistries.POINT_OF_INTEREST_TYPE.getKey(poi));
        return BuiltInRegistries.POINT_OF_INTEREST_TYPE.getHolderOrThrow(key);
    }

    private static boolean professionTagContains(VillagerProfession profession,
                                                 net.minecraft.tags.TagKey<VillagerProfession> tag) {
        return BuiltInRegistries.VILLAGER_PROFESSION.getResourceKey(profession)
                .flatMap(BuiltInRegistries.VILLAGER_PROFESSION::getHolder)
                .map(holder -> holder.is(tag))
                .orElse(false);
    }

    private static boolean id(ResourceLocation id, String path) {
        return id != null && "vampirism".equals(id.getNamespace()) && path.equals(id.getPath());
    }

    /** Avoids the test fixture gaining a sound dependency other than the registered production event. */
    private static final class ModSoundsHolder {
        private static net.minecraft.sounds.SoundEvent blessingMusic() {
            return de.teamlapen.vampirism.core.ModSounds.BLESSING_MUSIC;
        }
    }
}
