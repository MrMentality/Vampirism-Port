package de.teamlapen.vampirism.entity.player;

import de.teamlapen.vampirism.api.VReference;
import de.teamlapen.vampirism.api.entity.player.actions.IAction;
import de.teamlapen.vampirism.api.entity.player.vampire.IVampirePlayer;
import de.teamlapen.vampirism.config.VampirismConfig;
import de.teamlapen.vampirism.gametest.support.FixtureFields;
import de.teamlapen.vampirism.gametest.support.GameTestFixtures;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import java.util.LinkedHashMap;
import java.util.Map;
import de.teamlapen.vampirism.core.VampirismComponentKeys;
import de.teamlapen.vampirism.entity.factions.FactionPlayerHandler;
import de.teamlapen.vampirism.entity.player.actions.ActionHandler;
import de.teamlapen.vampirism.entity.player.vampire.VampirePlayer;
import de.teamlapen.vampirism.entity.player.vampire.actions.VampireActions;
import de.teamlapen.vampirism.entity.player.vampire.skills.VampireSkills;
import de.teamlapen.vampirism.entity.player.LevelAttributeModifier;
import de.teamlapen.vampirism.entity.ai.goals.NearestTargetGoalModifier;
import de.teamlapen.vampirism.mixin.MobGoalSelectorAccessor;
import de.teamlapen.vampirism.mixin.TargetingConditionsSelectorAccessor;
import de.teamlapen.vampirism.util.Helper;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Registered production-path checks for human disguise options. */
public final class DisguiseIdentityGameTest {
    private static final UUID FOREIGN_SPEED = UUID.fromString("76dbad38-f5eb-4c27-ae02-33d68a9da143");
    private static final int FIXTURE_Y = 250;
    private static final int SKELETON_FIXTURE_Y = 280;
    private static final int CREEPER_FIXTURE_Y = 320;
    private static final long CREEPER_FLEE_TEST_SEED = 0x05EEDC0FFEE77L;

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_registeredDisguiseSupportsFiniteInfiniteAndZeroCooldown", timeoutTicks = 240)
    public void registeredDisguiseSupportsFiniteInfiniteAndZeroCooldown(GameTestHelper helper) {
        ServerPlayer owner = vampireAt(helper, 2.5D, 2.0D, 2.5D);
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(owner);
        @SuppressWarnings("unchecked")
        ActionHandler<IVampirePlayer> actions = (ActionHandler<IVampirePlayer>) vampire.getActionHandler();
        ActionHandler<IVampirePlayer> reloaded = null;
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        int oldDuration = VampirismConfig.BALANCE.vaDisguiseDuration.get();
        boolean oldInfinite = VampirismConfig.BALANCE.vaDisguiseInfinite.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        try {
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            VampirismConfig.BALANCE.vaDisguiseDuration.set(2);
            VampirismConfig.BALANCE.vaDisguiseInfinite.set(false);
            actions.unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));

            helper.assertTrue(actions.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED,
                    "the registered production disguise action activates with finite duration and zero cooldown");
            for (int tick = 0; tick < 39; tick++) actions.updateActionsServer();
            helper.assertTrue(actions.isActionActive(VampireActions.DISGUISE_VAMPIRE),
                    "finite disguise remains active one tick before its configured duration expires");
            actions.updateActionsServer();
            helper.assertTrue(!actions.isActionActive(VampireActions.DISGUISE_VAMPIRE)
                            && !actions.isActionOnCooldown(VampireActions.DISGUISE_VAMPIRE),
                    "the finite action expires at 40 ticks and zero cooldown creates no cooldown entry");
            helper.assertTrue(actions.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED,
                    "zero cooldown permits immediate reactivation after natural expiry");
            helper.assertTrue(actions.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED
                            && !actions.isActionActive(VampireActions.DISGUISE_VAMPIRE),
                    "manual toggle-off follows the normal registered action deactivation path");

            VampirismConfig.BALANCE.vaDisguiseInfinite.set(true);
            helper.assertTrue(actions.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED,
                    "infinite disguise activates through the same production handler");
            for (int tick = 0; tick < 100; tick++) actions.updateActionsServer();
            CompoundTag saved = new CompoundTag();
            actions.saveToNbt(saved);
            String actionId = "vampirism:disguise_vampire";
            helper.assertTrue(actions.isActionActive(VampireActions.DISGUISE_VAMPIRE)
                            && saved.getCompound("actions_active").getInt(actionId) == 0
                            && saved.getCompound("actions_unbounded").getBoolean(actionId),
                    "infinite duration uses a distinct saved marker and zero active timer, never a large/negative timer");
            reloaded = new ActionHandler<>(vampire);
            reloaded.loadFromNbt(saved);
            // A standalone handler fixture does not restore the separately owned
            // faction unlock list; production player load does that in its owner.
            reloaded.unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            reloaded.reactivateActiveActions();
            for (int tick = 0; tick < 100; tick++) reloaded.updateActionsServer();
            helper.assertTrue(reloaded.isActionActive(VampireActions.DISGUISE_VAMPIRE),
                    "rejoining/re-activation restores an unbounded action without elapsed-time expiry");
            helper.assertTrue(reloaded.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED
                            && !reloaded.isActionActive(VampireActions.DISGUISE_VAMPIRE),
                    "manual toggle-off still terminates an unbounded disguise");
            helper.assertTrue(reloaded.toggleAction(VampireActions.DISGUISE_VAMPIRE, new ActionHandler.ActivationContext())
                            == IAction.PERM.ALLOWED,
                    "zero cooldown remains effective after unbounded toggle-off");
            CompoundTag oldFiniteSave = new CompoundTag();
            CompoundTag oldActive = new CompoundTag();
            oldActive.putInt(actionId, 73);
            oldFiniteSave.put("actions_active", oldActive);
            VampirismConfig.BALANCE.vaDisguiseInfinite.set(true);
            ActionHandler<IVampirePlayer> migratedToInfinite = new ActionHandler<>(vampire);
            migratedToInfinite.loadFromNbt(oldFiniteSave);
            migratedToInfinite.unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            migratedToInfinite.reactivateActiveActions();
            CompoundTag migratedSave = new CompoundTag();
            migratedToInfinite.saveToNbt(migratedSave);
            helper.assertTrue(migratedSave.getCompound("actions_active").getInt(actionId) == 0
                            && migratedSave.getCompound("actions_unbounded").getBoolean(actionId),
                    "old finite active timer migrates to the explicit unbounded marker only when the option is enabled");
            VampirismConfig.BALANCE.vaDisguiseInfinite.set(false);
            ActionHandler<IVampirePlayer> migratedToFinite = new ActionHandler<>(vampire);
            migratedToFinite.loadFromNbt(migratedSave);
            migratedToFinite.unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            migratedToFinite.reactivateActiveActions();
            CompoundTag finiteAfterPolicyChange = new CompoundTag();
            migratedToFinite.saveToNbt(finiteAfterPolicyChange);
            helper.assertTrue(finiteAfterPolicyChange.getCompound("actions_active").getInt(actionId) == 40
                            && !finiteAfterPolicyChange.getCompound("actions_unbounded").contains(actionId),
                    "disabling the option converts a saved unbounded disguise to a fresh configured finite duration");
            migratedToInfinite.resetTimers();
            migratedToFinite.resetTimers();
            System.out.println("[RC4-05-ACTION] finiteTicks=40 infiniteTicks=200 cooldown=0 savedMarker=true");
            helper.succeed();
        } finally {
            if (reloaded != null) reloaded.resetTimers();
            actions.resetTimers();
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
            VampirismConfig.BALANCE.vaDisguiseDuration.set(oldDuration);
            VampirismConfig.BALANCE.vaDisguiseInfinite.set(oldInfinite);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_serverDisplayModesKeepChatAndTabIndependent", timeoutTicks = 120)
    public void serverDisplayModesKeepChatAndTabIndependent(GameTestHelper helper) {
        ServerPlayer owner = vampireAt(helper, 2.5D, 2.0D, 2.5D);
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(owner);
        FactionPlayerHandler faction = FactionPlayerHandler.getOpt(owner).orElseThrow();
        var server = VampirismConfig.SERVER;
        var oldChatColor = server.chatFactionColorMode.get();
        var oldChatPrefix = server.chatFactionPrefixMode.get();
        var oldChatLord = server.chatLordPrefixMode.get();
        var oldTabColor = server.tabFactionColorMode.get();
        var oldTabPrefix = server.tabFactionPrefixMode.get();
        var oldTabLord = server.tabLordPrefixMode.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        try {
            helper.assertTrue(faction.setLordLevel(1), "vampire fixture reaches its first lord rank");
            server.chatFactionColorMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            server.chatFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            server.chatLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            server.tabFactionColorMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            server.tabFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            server.tabLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            Component chat = FactionDisplayFormatter.formatChatName(owner, Component.literal("Player"));
            helper.assertTrue(chat.getString().contains(faction.getCurrentFaction().getName().getString()),
                    "explicit chat faction prefix is independent of faction color and lord-title switches");
            Component teamName = Component.literal("[Team] Player");
            helper.assertTrue(FactionDisplayFormatter.formatTabName(owner, teamName) == null,
                    "default/never TAB modes leave the actual vanilla/team display path untouched");
            server.tabFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            Component labeledTab = FactionDisplayFormatter.formatTabName(owner, teamName);
            helper.assertTrue(labeledTab != null
                            && labeledTab.getString().contains(faction.getCurrentFaction().getName().getString())
                            && labeledTab.getString().contains("[Team] Player"),
                    "explicit TAB identity adds faction label while retaining supplied team text");
            var scoreboard = helper.getLevel().getScoreboard();
            var scoreboardTeam = scoreboard.addPlayerTeam("rc405-tab-fixture");
            scoreboardTeam.setPlayerPrefix(Component.literal("[Team] "));
            helper.assertTrue(scoreboard.addPlayerToTeam(owner.getScoreboardName(), scoreboardTeam),
                    "the fallback TAB fixture receives the real scoreboard team");
            Component fallbackTab = FactionDisplayFormatter.formatTabName(owner, null);
            helper.assertTrue(fallbackTab != null
                            && fallbackTab.getString().contains("[Team] ")
                            && fallbackTab.getString().contains(owner.getGameProfile().getName())
                            && fallbackTab.getString().contains(faction.getCurrentFaction().getName().getString()),
                    "the vanilla null tab-name contract uses the scoreboard-formatted profile name before faction labels");
            scoreboard.removePlayerFromTeam(owner.getScoreboardName(), scoreboardTeam);
            scoreboard.removePlayerTeam(scoreboardTeam);

            // Exercise the actual mixed-in entry points (not just the shared formatter).
            server.chatFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            server.chatLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            server.tabFactionColorMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            server.tabFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.NEVER);
            server.tabLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.ALWAYS);
            String titledName = "[" + faction.getLordTitle().getString() + "] " + owner.getGameProfile().getName();
            TextColor factionColor = faction.getCurrentFaction().getChatColor();
            assertUniformNameColor(helper, owner.getDisplayName(), titledName, factionColor);
            assertUniformNameColor(helper, owner.getTabListDisplayName(), titledName, factionColor);

            server.chatFactionColorMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            server.chatFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            server.chatLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            server.tabFactionColorMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            server.tabFactionPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            server.tabLordPrefixMode.set(VampirismConfig.Server.FactionDisplayMode.HIDE_WHEN_DISGUISED);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "server action activates the disguise for formatter validation");
            Component hiddenChat = FactionDisplayFormatter.formatChatName(owner, Component.literal("Player"));
            Component hiddenTab = FactionDisplayFormatter.formatTabName(owner, teamName);
            helper.assertTrue(!hiddenChat.getString().contains(faction.getCurrentFaction().getName().getString())
                            && hiddenChat.getString().equals("Player"),
                    "HIDE_WHEN_DISGUISED removes chat faction label and title while the action is active");
            helper.assertTrue(hiddenTab != null && hiddenTab.getString().equals("[Team] Player"),
                    "HIDE_WHEN_DISGUISED keeps the supplied unrelated scoreboard/team text");
            helper.succeed();
        } finally {
            vampire.getActionHandler().resetTimers();
            server.chatFactionColorMode.set(oldChatColor);
            server.chatFactionPrefixMode.set(oldChatPrefix);
            server.chatLordPrefixMode.set(oldChatLord);
            server.tabFactionColorMode.set(oldTabColor);
            server.tabFactionPrefixMode.set(oldTabPrefix);
            server.tabLordPrefixMode.set(oldTabLord);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_configuredDisguiseSuppressionPreservesForeignModifiersAndGear", timeoutTicks = 120)
    public void configuredDisguiseSuppressionPreservesForeignModifiersAndGear(GameTestHelper helper) {
        ServerPlayer owner = vampireAt(helper, 2.5D, 2.0D, 2.5D);
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(owner);
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        boolean oldSpeed = VampirismConfig.BALANCE.vaDisguiseSuppressMovementSpeed.get();
        boolean oldDamage = VampirismConfig.BALANCE.vaDisguiseSuppressAttackDamage.get();
        boolean oldAttackSpeed = VampirismConfig.BALANCE.vaDisguiseSuppressAttackSpeed.get();
        boolean oldArmor = VampirismConfig.BALANCE.vaDisguiseSuppressNaturalArmor.get();
        int oldArmorBase = VampirismConfig.BALANCE.vpNaturalArmorBaseValue.get();
        int oldArmorIncrease = VampirismConfig.BALANCE.vpNaturalArmorIncrease.get();
        int oldToughnessIncrease = VampirismConfig.BALANCE.vpNaturalArmorToughnessIncrease.get();
        AttributeInstance movement = owner.getAttribute(Attributes.MOVEMENT_SPEED);
        AttributeInstance damage = owner.getAttribute(Attributes.ATTACK_DAMAGE);
        AttributeInstance attackSpeed = owner.getAttribute(Attributes.ATTACK_SPEED);
        AttributeInstance armor = owner.getAttribute(Attributes.ARMOR);
        AttributeInstance toughness = owner.getAttribute(Attributes.ARMOR_TOUGHNESS);
        try {
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            VampirismConfig.BALANCE.vaDisguiseSuppressMovementSpeed.set(true);
            VampirismConfig.BALANCE.vaDisguiseSuppressAttackDamage.set(true);
            VampirismConfig.BALANCE.vaDisguiseSuppressAttackSpeed.set(true);
            VampirismConfig.BALANCE.vaDisguiseSuppressNaturalArmor.set(true);
            VampirismConfig.BALANCE.vpNaturalArmorBaseValue.set(12);
            VampirismConfig.BALANCE.vpNaturalArmorIncrease.set(6);
            VampirismConfig.BALANCE.vpNaturalArmorToughnessIncrease.set(4);
            vampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_SPEED);
            vampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_ATTACK_SPEED);
            vampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_ATTACK_DAMAGE);
            owner.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            applyEquippedItemModifiers(owner, EquipmentSlot.CHEST, owner.getItemBySlot(EquipmentSlot.CHEST));
            movement.addTransientModifier(new AttributeModifier(FOREIGN_SPEED, "foreign test speed", 0.2D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
            helper.assertTrue(hasModifier(movement, LevelAttributeModifier.getUUID(Attributes.MOVEMENT_SPEED))
                            && hasModifier(movement, UUID.fromString("96dc968d-818f-4271-8dbf-6b799d603ad8"))
                            && hasModifier(damage, UUID.fromString("9314d3f4-f73f-458f-86ae-139f5714cee7"))
                            && hasModifier(attackSpeed, LevelAttributeModifier.getUUID(Attributes.ATTACK_SPEED))
                            && hasModifier(armor, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5"))
                            && hasModifier(toughness, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5")),
                    "level, skill and natural armor modifiers are present before disguise activation");
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "registered disguise activation drives the attribute transition");

            helper.assertTrue(!hasModifier(movement, LevelAttributeModifier.getUUID(Attributes.MOVEMENT_SPEED))
                            && !hasModifier(movement, UUID.fromString("96dc968d-818f-4271-8dbf-6b799d603ad8"))
                            && !hasModifier(damage, UUID.fromString("9314d3f4-f73f-458f-86ae-139f5714cee7"))
                            && !hasModifier(damage, UUID.fromString("4c62083a-eb77-4371-9826-695302822fd9"))
                            && !hasModifier(attackSpeed, LevelAttributeModifier.getUUID(Attributes.ATTACK_SPEED))
                            && !hasModifier(attackSpeed, UUID.fromString("d4aa1d08-5e0e-4946-86dc-95a1e6f5be20"))
                            && !hasModifier(armor, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5"))
                            && !hasModifier(toughness, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5")),
                    "only configured Vampirism-owned passive modifier UUIDs are suppressed during disguise");
            helper.assertTrue(hasModifier(movement, FOREIGN_SPEED)
                            && owner.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                            && armor.getValue() >= 6.0D,
                    "foreign modifiers and worn armor remain effective while natural armor is suppressed");

            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "manual action exit restores the current eligible modifiers");
            helper.assertTrue(hasModifier(movement, LevelAttributeModifier.getUUID(Attributes.MOVEMENT_SPEED))
                            && hasModifier(movement, UUID.fromString("96dc968d-818f-4271-8dbf-6b799d603ad8"))
                            && hasModifier(damage, UUID.fromString("9314d3f4-f73f-458f-86ae-139f5714cee7"))
                            && hasModifier(attackSpeed, LevelAttributeModifier.getUUID(Attributes.ATTACK_SPEED))
                            && hasModifier(armor, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5"))
                            && hasModifier(toughness, UUID.fromString("17dcf6d2-30ac-4730-b16a-528353d0abe5"))
                            && hasModifier(movement, FOREIGN_SPEED),
                    "leaving disguise restores Vampirism bonuses without replacing foreign modifiers");
            System.out.println("[RC4-05-ATTRIBUTES] suppressed=movement,damage,attack_speed,natural_armor foreignSpeed=true gear=iron_chestplate");
            helper.succeed();
        } finally {
            vampire.getActionHandler().resetTimers();
            movement.removeModifier(FOREIGN_SPEED);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseSuppressMovementSpeed.set(oldSpeed);
            VampirismConfig.BALANCE.vaDisguiseSuppressAttackDamage.set(oldDamage);
            VampirismConfig.BALANCE.vaDisguiseSuppressAttackSpeed.set(oldAttackSpeed);
            VampirismConfig.BALANCE.vaDisguiseSuppressNaturalArmor.set(oldArmor);
            VampirismConfig.BALANCE.vpNaturalArmorBaseValue.set(oldArmorBase);
            VampirismConfig.BALANCE.vpNaturalArmorIncrease.set(oldArmorIncrease);
            VampirismConfig.BALANCE.vpNaturalArmorToughnessIncrease.set(oldToughnessIncrease);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_disguise_max_health_fraction", timeoutTicks = 120)
    public void disguiseMaxHealthPreservesFractionAndForeignModifiers(GameTestHelper helper) {
        configureDisguiseHealthFixture(helper);
        ServerPlayer owner = vampireAt(helper, 2.5D, 2.0D, 2.5D);
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(owner);
        vampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_DISGUISE);
        var attribute = owner.getAttribute(Attributes.MAX_HEALTH);
        UUID levelId = LevelAttributeModifier.getUUID(Attributes.MAX_HEALTH);
        helper.assertTrue(levelId.equals(UUID.fromString("56C17EFE-E3EC-4E27-A12F-99D2FE927B70"))
                        && owner.getMaxHealth() == 40F && attribute.getModifier(levelId).getAmount() == 20D,
                "real configured max-level passive starts at 40 HP, precise level UUID +20");
        owner.setHealth(10F);
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getMaxHealth() == 20F && owner.getHealth() == 5F && !hasModifier(attribute, levelId),
                "10/40 becomes 5/20, only level bonus removed");
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getMaxHealth() == 40F && owner.getHealth() == 10F && hasModifier(attribute, levelId),
                "leaving disguise preserves 25 percent and restores +20, not full heal");

        attribute.setBaseValue(22D);
        UUID foreignAdd = UUID.fromString("3f428d26-4908-4394-9078-c6b7111de842");
        UUID foreignMultiply = UUID.fromString("64d41973-591d-4c36-ab69-7a878ddfd658");
        UUID gearId = UUID.fromString("08567e08-af35-4bb3-bc70-4b297a215f22");
        attribute.addTransientModifier(new AttributeModifier(foreignAdd, "external addition", 7D, AttributeModifier.Operation.ADDITION));
        attribute.addPermanentModifier(new AttributeModifier(foreignMultiply, "external multiplier", 0.125D, AttributeModifier.Operation.MULTIPLY_TOTAL));
        ItemStack armor = new ItemStack(Items.IRON_CHESTPLATE);
        armor.addAttributeModifier(Attributes.MAX_HEALTH, new AttributeModifier(gearId, "external gear", 3.25D,
                AttributeModifier.Operation.ADDITION), EquipmentSlot.CHEST);
        owner.setItemSlot(EquipmentSlot.CHEST, armor);
        applyEquippedItemModifiers(owner, EquipmentSlot.CHEST, armor);
        owner.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HEALTH_BOOST, 600, 0));
        owner.setAbsorptionAmount(3.5F);
        equipHealthRefinement(helper, vampire, de.teamlapen.vampirism.core.ModItems.AMULET, "health1");
        equipHealthRefinement(helper, vampire, de.teamlapen.vampirism.core.ModItems.RING, "armor2_n_health2");
        helper.assertTrue(hasModifier(attribute, foreignAdd) && hasModifier(attribute, foreignMultiply)
                        && hasModifier(attribute, gearId)
                        && hasModifier(attribute, UUID.fromString("a1dd8cca-9283-461a-a33c-59dcee1967eb"))
                        && hasModifier(attribute, UUID.fromString("ac88dfb6-68d7-4ac4-96bc-d1906c023378"))
                        && owner.hasEffect(net.minecraft.world.effect.MobEffects.HEALTH_BOOST),
                "foreign, gear, real wearable positive/detrimental refinements and vanilla boost are all installed");
        var foreignModifiers = nonLevelHealthModifiers(attribute, levelId);
        float fullMax = owner.getMaxHealth();
        helper.assertTrue(fullMax == 61.59375F, "real nontrivial composed maximum; actual=" + fullMax);
        owner.setHealth(17.12345F);
        float before = owner.getHealth();
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getMaxHealth() == 39.09375F && attribute.getBaseValue() == 22D
                        && foreignModifiers.equals(nonLevelHealthModifiers(attribute, levelId))
                        && owner.getAbsorptionAmount() == 3.5F && !hasModifier(attribute, levelId),
                "only level UUID removed; exact remaining effective max and modifiers preserved");
        assertHealthFraction(helper, before, fullMax, owner, "fractional activation");

        // Real damage and healing while disguised affect the actual fraction at
        // exit, never a cached pre-disguise health amount. Void damage bypasses
        // spawn protection and armor; this small hit exceeds the absorption but
        // must not be lethal. Absorption changes only from actual damage.
        float beforeDamage = owner.getHealth();
        helper.assertTrue(owner.hurt(helper.getLevel().damageSources().fellOutOfWorld(), 5F)
                        && owner.getHealth() < beforeDamage && owner.isAlive() && !vampire.isDBNO(),
                "real disguised damage lowers current health despite prior absorption");
        float hurtHealth = owner.getHealth();
        owner.heal(1.25F);
        helper.assertTrue(owner.getHealth() > hurtHealth && owner.getHealth() < owner.getMaxHealth(),
                "real healing increases current health while disguised");
        float maskedHealth = owner.getHealth(), maskedMax = owner.getMaxHealth(), remainingAbsorption = owner.getAbsorptionAmount();
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getMaxHealth() == fullMax && foreignModifiers.equals(nonLevelHealthModifiers(attribute, levelId))
                        && owner.getAbsorptionAmount() == remainingAbsorption && hasModifier(attribute, levelId),
                "restoration retains every external source and absorption");
        assertHealthFraction(helper, maskedHealth, maskedMax, owner, "fractional exit after damage or healing");
        float original = owner.getHealth();
        for (int i = 0; i < 100; i++) {
            float oldHealth = owner.getHealth(), oldMax = owner.getMaxHealth();
            toggleDisguise(helper, vampire);
            assertHealthFraction(helper, oldHealth, oldMax, owner, "repeated toggle " + i);
        }
        helper.assertTrue(!vampire.isDisguised() && owner.getHealth() <= original,
                "50 complete activation cycles cannot create health");
        VampirismConfig.BALANCE.vaDisguiseSuppressMaxHealth.set(false);
        before = owner.getHealth();
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getMaxHealth() == fullMax && owner.getHealth() == before && hasModifier(attribute, levelId),
                "explicit false keeps both maximum and current health unchanged");
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getHealth() == before && owner.getMaxHealth() == fullMax, "false also preserves exit");
        VampirismConfig.BALANCE.vaDisguiseSuppressMaxHealth.set(true);
        VampirismConfig.BALANCE.vaDisguiseDuration.set(1);
        toggleDisguise(helper, vampire);
        maskedHealth = owner.getHealth(); maskedMax = owner.getMaxHealth();
        ActionHandler<?> handler = (ActionHandler<?>) vampire.getActionHandler();
        for (int elapsed = 0; elapsed < 20; elapsed++) handler.updateActionsServer();
        helper.assertTrue(!vampire.isDisguised() && owner.getMaxHealth() == fullMax && hasModifier(attribute, levelId),
                "finite registered action expiration restores the level bonus");
        assertHealthFraction(helper, maskedHealth, maskedMax, owner, "automatic expiry");

        // The helper UUID can be shared by other faction/legacy code. Simulate
        // an existing modifier with that UUID but a different owner name.
        attribute.removeModifier(levelId);
        AttributeModifier otherOwner = new AttributeModifier(levelId, Attributes.MAX_HEALTH.getDescriptionId() + " Hunter Boost", 5D,
                AttributeModifier.Operation.ADDITION);
        attribute.addPermanentModifier(otherOwner);
        float otherMax = owner.getMaxHealth();
        owner.setHealth(otherMax / 2F);
        before = owner.getHealth();
        toggleDisguise(helper, vampire);
        helper.assertTrue(attribute.getModifier(levelId) == otherOwner && owner.getMaxHealth() == otherMax && owner.getHealth() == before,
                "suppression must not remove a different owner sharing the level UUID");
        toggleDisguise(helper, vampire);
        helper.assertTrue(attribute.getModifier(levelId) == otherOwner && owner.getHealth() == before,
                "exit must not replace a different owner at the shared UUID");
        helper.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_disguise_max_health_lifecycle", timeoutTicks = 180)
    public void disguiseMaxHealthRejoinAndDeathLifecycle(GameTestHelper helper) {
        configureDisguiseHealthFixture(helper);
        ServerPlayer owner = vampireAt(helper, 2.5D, 2.0D, 2.5D);
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(owner);
        vampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_DISGUISE);
        VampirismConfig.BALANCE.vaDisguiseSuppressMaxHealth.set(false);
        VampirismConfig.BALANCE.vaDisguiseInfinite.set(true);
        owner.setHealth(17.25F);
        toggleDisguise(helper, vampire);
        helper.assertTrue(owner.getHealth() == 17.25F && owner.getMaxHealth() == 40F,
                "legacy persisted active disguise with the option disabled");
        ServerPlayer first = rejoinDisguiseOwner(helper, owner, true);
        VampirePlayer firstVampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(first);
        helper.assertTrue(firstVampire.getActionHandler().isActionActive(VampireActions.DISGUISE_VAMPIRE)
                        && firstVampire.isDisguised() && first.getMaxHealth() == 20F && first.getHealth() == 8.625F,
                "actual saved player load and JOIN reactivation applies newly enabled option once");
        ServerPlayer second = rejoinDisguiseOwner(helper, first, true);
        helper.assertTrue(second.getMaxHealth() == 20F && second.getHealth() == 8.625F,
                "saved masked player loads again without duplicate scaling");
        ServerPlayer third = rejoinDisguiseOwner(helper, second, false);
        VampirePlayer thirdVampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(third);
        helper.assertTrue(thirdVampire.isDisguised() && third.getMaxHealth() == 40F && third.getHealth() == 17.25F,
                "actual rejoin after disabling option restores same 43.125 percent");
        toggleDisguise(helper, thirdVampire);
        VampirismConfig.BALANCE.vaDisguiseSuppressMaxHealth.set(true);
        // Explicit inconsistent persisted fixture: visual flag true but no action
        // timer, as can happen with legacy/malformed state. Real JOIN repairs it.
        thirdVampire.setDisguiseActive(true);
        helper.assertTrue(!thirdVampire.getActionHandler().isActionActive(VampireActions.DISGUISE_VAMPIRE)
                        && third.getMaxHealth() == 20F && third.getHealth() == 8.625F, "stale saved flag fixture");
        ServerPlayer repaired = rejoinDisguiseOwner(helper, third, true);
        VampirePlayer repairedVampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(repaired);
        helper.assertTrue(!repairedVampire.isDisguised() && repaired.getMaxHealth() == 40F && repaired.getHealth() == 17.25F,
                "stale persisted flag without action is cleared on actual JOIN and restores exact fraction");
        toggleDisguise(helper, repairedVampire);
        repaired.removeEffect(de.teamlapen.vampirism.core.ModEffects.NEONATAL.get());
        helper.assertTrue(repairedVampire.onDeadlyHit(helper.getLevel().damageSources().magic())
                        && repairedVampire.isDBNO() && repaired.getHealth() == 0.5F,
                "real DBNO entry retains its own fixed half-heart sentinel");
        repairedVampire.getActionHandler().resetTimers();
        helper.assertTrue(repairedVampire.isDBNO() && repaired.getMaxHealth() == 40F && repaired.getHealth() == 0.5F,
                "deactivating disguise while DBNO cannot inflate the half-heart sentinel");

        ServerPlayer deathOwner = vampireAt(helper, 6.5D, 2.0D, 2.5D);
        VampirePlayer deathVampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(deathOwner);
        deathVampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_DISGUISE);
        toggleDisguise(helper, deathVampire);
        helper.assertTrue(deathOwner.getMaxHealth() == 20F && deathVampire.isDisguised(), "real lethal fixture starts masked");
        helper.runAfterDelay(61, () -> {
            helper.assertTrue(deathOwner.hurt(helper.getLevel().damageSources().fellOutOfWorld(), 1000F)
                            && !deathOwner.isAlive() && deathOwner.getHealth() == 0F,
                    "actual lethal damage through normal player/death events kills without disguise restoring health");
            helper.assertTrue(!deathVampire.isDisguised() && !deathVampire.getActionHandler().isActionActive(VampireActions.DISGUISE_VAMPIRE),
                    "actual death event ends registered disguise");
            ServerPlayer respawned = helper.getLevel().getServer().getPlayerList().respawn(deathOwner, false);
            GameTestFixtures.onFinish(helper, () -> GameTestFixtures.removePlayer(respawned));
            GameTestFixtures.setMode(helper, respawned, GameType.SURVIVAL);
            VampirePlayer respawnVampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(respawned);
            helper.assertTrue(respawned.isAlive() && respawned.getHealth() > 0F && respawned.getMaxHealth() == 40F
                            && respawnVampire.getLevel() == respawnVampire.getMaxLevel() && !respawnVampire.isDisguised(),
                    "vanilla PlayerList.respawn plus Fabric COPY_FROM restores ordinary Vampire level bonus");
            respawnVampire.getSkillHandler().enableSkill(VampireSkills.VAMPIRE_DISGUISE);
            toggleDisguise(helper, respawnVampire);
            helper.assertTrue(respawned.getMaxHealth() == 20F, "respawned player can still enter disguise");
            float healthBeforeLeave = respawned.getHealth();
            helper.assertTrue(FactionPlayerHandler.getOpt(respawned).orElseThrow().setFactionAndLevel(null, 0)
                            && respawnVampire.getLevel() == 0 && !respawnVampire.isDisguised()
                            && !hasModifier(respawned.getAttribute(Attributes.MAX_HEALTH), LevelAttributeModifier.getUUID(Attributes.MAX_HEALTH))
                            && respawned.getMaxHealth() == 20F && respawned.getHealth() <= healthBeforeLeave,
                    "leaving vampire faction clears disguise without resurrecting level bonus or healing");
            helper.succeed();
        });
    }

    private static void configureDisguiseHealthFixture(GameTestHelper helper) {
        var balance = VampirismConfig.BALANCE;
        boolean oldEnabled = balance.vaDisguiseEnabled.get(), oldInfinite = balance.vaDisguiseInfinite.get(), oldSuppress = balance.vaDisguiseSuppressMaxHealth.get();
        int oldCooldown = balance.vaDisguiseCooldown.get(), oldDuration = balance.vaDisguiseDuration.get();
        double oldMax = balance.vpHealthMaxMod.get();
        GameTestFixtures.onFinish(helper, () -> {
            balance.vaDisguiseEnabled.set(oldEnabled);
            balance.vaDisguiseInfinite.set(oldInfinite);
            balance.vaDisguiseSuppressMaxHealth.set(oldSuppress);
            balance.vaDisguiseCooldown.set(oldCooldown);
            balance.vaDisguiseDuration.set(oldDuration);
            balance.vpHealthMaxMod.set(oldMax);
        });
        balance.vaDisguiseEnabled.set(true);
        balance.vaDisguiseInfinite.set(false);
        balance.vaDisguiseSuppressMaxHealth.set(true);
        balance.vaDisguiseCooldown.set(0);
        balance.vaDisguiseDuration.set(60);
        balance.vpHealthMaxMod.set(20D);
    }

    private static void toggleDisguise(GameTestHelper helper, VampirePlayer vampire) {
        helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                        new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                "registered disguise action transition allowed");
    }

    private static void equipHealthRefinement(GameTestHelper helper, VampirePlayer vampire, net.minecraft.world.item.Item item, String id) {
        ItemStack stack = new ItemStack(item);
        var refinement = (de.teamlapen.vampirism.api.items.IRefinementItem) item;
        var set = de.teamlapen.vampirism.util.RegUtil.getRefinementSet(new net.minecraft.resources.ResourceLocation("vampirism", id));
        helper.assertTrue(set != null && refinement.applyRefinementSet(stack, set)
                        && vampire.getSkillHandler().equipRefinementItem(stack), "actual registered wearable refinement " + id);
    }

    private record HealthModifierState(String name, double amount, AttributeModifier.Operation operation) {}

    private static Map<UUID, HealthModifierState> nonLevelHealthModifiers(AttributeInstance attribute, UUID levelId) {
        Map<UUID, HealthModifierState> result = new LinkedHashMap<>();
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (!modifier.getId().equals(levelId)) result.put(modifier.getId(),
                    new HealthModifierState(modifier.getName(), modifier.getAmount(), modifier.getOperation()));
        }
        return result;
    }

    private static void assertHealthFraction(GameTestHelper helper, float previousHealth, float previousMax, ServerPlayer player, String phase) {
        double oldScaled = (double) previousHealth * player.getMaxHealth();
        double newScaled = (double) player.getHealth() * previousMax;
        helper.assertTrue(newScaled <= oldScaled && oldScaled - newScaled <= (double) Math.ulp(player.getHealth()) * previousMax,
                phase + " retains exact relative health to within one float ULP, never rounds upward; previous="
                        + previousHealth + "/" + previousMax + " current=" + player.getHealth() + "/" + player.getMaxHealth());
    }

    private static ServerPlayer rejoinDisguiseOwner(GameTestHelper helper, ServerPlayer previous, boolean suppressAfterReload) {
        var server = helper.getLevel().getServer();
        var profile = previous.getGameProfile();
        GameTestFixtures.removePlayer(previous); // real player-data save in the disposable GameTest world
        VampirismConfig.BALANCE.vaDisguiseSuppressMaxHealth.set(suppressAfterReload);
        ServerPlayer replacement = new ServerPlayer(server, helper.getLevel(), profile);
        server.getPlayerList().placeNewPlayer(new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), replacement);
        GameTestFixtures.onFinish(helper, () -> GameTestFixtures.removePlayer(replacement));
        GameTestFixtures.setMode(helper, replacement, GameType.SURVIVAL);
        helper.assertTrue(replacement != previous && replacement.getUUID().equals(previous.getUUID())
                        && server.getPlayerList().getPlayer(profile.getId()) == replacement,
                "genuine PlayerList disconnect/save and fresh ServerPlayer load/join with same UUID");
        return replacement;
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_zombieTargetGoalTreatsOnlyConfiguredDisguisedVampireAsHuman", timeoutTicks = 100)
    public void zombieTargetGoalTreatsOnlyConfiguredDisguisedVampireAsHuman(GameTestHelper helper) {
        boolean oldIgnore = VampirismConfig.SERVER.zombieIgnoreVampire.get();
        boolean oldTreatAsHuman = VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        try {
            VampirismConfig.SERVER.zombieIgnoreVampire.set(true);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            prepareTargetFloor(helper, SKELETON_FIXTURE_Y, 0, 24, 0, 16);
            ServerPlayer vampirePlayer = vampireAt(helper, 4.5D, SKELETON_FIXTURE_Y + 2.0D, 2.5D);
            VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(vampirePlayer);
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
            helper.assertTrue(zombie != null, "vanilla zombie target goal fixture must exist");
            zombie.setPos(vampirePlayer.getX() + 4.0D, vampirePlayer.getY(), vampirePlayer.getZ());
            helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "registered zombie must load with its production targeting goals");
            GameTestFixtures.cleanUp(helper, zombie);
            NearestAttackableTargetGoal<?> playerGoal = zombie.targetSelector.getAvailableGoals().stream()
                    .filter(wrapped -> wrapped.getGoal() instanceof NearestAttackableTargetGoal<?> goal
                            && goal instanceof NearestTargetGoalModifier modifier
                            && modifier.vampirism$getTargetType() == Player.class)
                    .map(wrapped -> (NearestAttackableTargetGoal<?>) wrapped.getGoal())
                    .findFirst().orElse(null);
            helper.assertTrue(playerGoal != null, "the live zombie must have its registered vanilla player-target goal");
            // The real vanilla goal uses randomInterval=10. Make the predicate check
            // deterministic without replacing the registered goal or its selector.
            setRandomIntervalForFixture(playerGoal, 0);
            helper.assertTrue(!playerGoal.canUse(),
                    "Vampirism zombieIgnoreVampire protects a normal vampire from the real goal predicate");
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "the registered disguise action enters active human appearance");
            helper.assertTrue(!playerGoal.canUse(), "the default-off option preserves vampire immunity while disguised");
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(true);
            boolean liveGoalCanUse = playerGoal.canUse();
            helper.assertTrue(liveGoalCanUse,
                    "with the option enabled, an already-loaded zombie goal can acquire the disguised vampire via its real selector");
            playerGoal.start();
            helper.assertTrue(zombie.getTarget() == vampirePlayer,
                    "the registered target goal start assigns its selected disguised player as the actual target");
            playerGoal.stop();
            zombie.setTarget(null);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            helper.assertTrue(!playerGoal.canUse(), "turning the option off restores the goal's vampire exclusion");
            helper.assertTrue(Helper.isVampire(zombie) == false,
                    "the change does not redefine global faction identity for non-player entities");
            helper.assertTrue(Helper.isVampire(vampirePlayer),
                    "a disguised player retains true vampire faction identity");
            ServerPlayer human = GameTestFixtures.player(helper, GameType.SURVIVAL);
            human.setPos(zombie.getX() + 1.0D, zombie.getY(), zombie.getZ());
            human.getAbilities().instabuild = false;
            human.getAbilities().invulnerable = false;
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            helper.assertTrue(playerGoal.canUse(),
                    "vanilla zombie player targeting still accepts an ordinary human while vampire protection stays enabled");
            playerGoal.start();
            helper.assertTrue(zombie.getTarget() == human,
                    "the live goal selects the nearby ordinary human through the unchanged vanilla predicate");
            System.out.println("[RC4-05-TARGET] goal=vanilla_zombie/player optionOff=excluded optionOn=disguised_player_acquired");
            helper.succeed();
        } finally {
            VampirismConfig.SERVER.zombieIgnoreVampire.set(oldIgnore);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(oldTreatAsHuman);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_skeletonTargetGoalTreatsOnlyConfiguredDisguisedVampireAsHuman", timeoutTicks = 100)
    public void skeletonTargetGoalTreatsOnlyConfiguredDisguisedVampireAsHuman(GameTestHelper helper) {
        boolean oldIgnore = VampirismConfig.SERVER.skeletonIgnoreVampire.get();
        boolean oldTreatAsHuman = VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        try {
            VampirismConfig.SERVER.skeletonIgnoreVampire.set(true);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            prepareTargetFloor(helper);
            ServerPlayer vampirePlayer = vampireAt(helper, 4.5D, FIXTURE_Y + 2.0D, 2.5D);
            VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(vampirePlayer);
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            Skeleton skeleton = EntityType.SKELETON.create(helper.getLevel());
            helper.assertTrue(skeleton != null, "vanilla skeleton target goal fixture must exist");
            skeleton.setPos(vampirePlayer.getX() + 4.0D, vampirePlayer.getY(), vampirePlayer.getZ());
            helper.assertTrue(helper.getLevel().addFreshEntity(skeleton), "registered skeleton must load with production goals");
            GameTestFixtures.cleanUp(helper, skeleton);
            NearestAttackableTargetGoal<?> playerGoal = playerTargetGoal(skeleton);
            helper.assertTrue(playerGoal != null, "the live skeleton must have its registered vanilla player-target goal");
            setRandomIntervalForFixture(playerGoal, 0);
            double followRange = skeleton.getAttributeValue(Attributes.FOLLOW_RANGE);
            List<ServerPlayer> nearbyCandidates = helper.getLevel().players().stream()
                    .filter(candidate -> candidate.distanceToSqr(skeleton) <= followRange * followRange)
                    .toList();
            helper.assertTrue(nearbyCandidates.size() == 1 && nearbyCandidates.get(0) == vampirePlayer,
                    "the skeleton fixture's actual follow-range census contains only its vampire subject");
            boolean skeletonCanUse = playerGoal.canUse();
            helper.assertTrue(!skeletonCanUse, "configured skeleton immunity rejects an ordinary vampire");
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "the registered disguise action activates for the skeleton control");
            helper.assertTrue(!playerGoal.canUse(), "default-off disguise targeting preserves skeleton immunity");
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(true);
            helper.assertTrue(playerGoal.canUse(), "enabled disguise option changes the registered skeleton target predicate");
            helper.assertTrue(targetForFixture(playerGoal) == vampirePlayer,
                    "the goal cached the actual configured disguised-vampire subject, not another mock player");
            playerGoal.start();
            helper.assertTrue(skeleton.getTarget() == vampirePlayer, "the real skeleton goal selects the disguised vampire");
            playerGoal.stop();
            skeleton.setTarget(null);
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "turning off the production disguise action restores the ordinary-vampire control");
            helper.assertTrue(!playerGoal.canUse(), "removing disguise restores the configured skeleton vampire exclusion");

            ServerPlayer human = GameTestFixtures.player(helper, GameType.SURVIVAL);
            human.setPos(skeleton.getX() + 1.0D, skeleton.getY(), skeleton.getZ());
            human.getAbilities().instabuild = false;
            human.getAbilities().invulnerable = false;
            helper.assertTrue(playerGoal.canUse() && targetForFixture(playerGoal) == human,
                    "the registered skeleton goal still selects a nearby ordinary human");
            System.out.println("[RC4-05-TARGET] goal=vanilla_skeleton/player optionOff=excluded optionOn=selected");
            helper.succeed();
        } finally {
            VampirismConfig.SERVER.skeletonIgnoreVampire.set(oldIgnore);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(oldTreatAsHuman);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_creeperAvoidanceEligibilityUsesRegisteredGoalPredicate", timeoutTicks = 120)
    public void creeperAvoidanceEligibilityUsesRegisteredGoalPredicate(GameTestHelper helper) {
        boolean oldIgnore = VampirismConfig.SERVER.creeperIgnoreVampire.get();
        boolean oldTreatAsHuman = VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        VampirePlayer vampire = null;
        try {
            VampirismConfig.SERVER.creeperIgnoreVampire.set(true);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            prepareTargetFloor(helper, CREEPER_FIXTURE_Y, -16, 48, -16, 48);

            ServerPlayer vampirePlayer = vampireAt(helper, 4.5D, CREEPER_FIXTURE_Y + 2.0D, 2.5D);
            vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(vampirePlayer);
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            Creeper creeper = EntityType.CREEPER.create(helper.getLevel());
            helper.assertTrue(creeper != null, "vanilla Creeper fixture must exist");
            creeper.setPos(vampirePlayer.getX() + 8.0D, vampirePlayer.getY(), vampirePlayer.getZ());
            helper.assertTrue(helper.getLevel().addFreshEntity(creeper),
                    "registered Creeper must receive the production avoidance goal");
            GameTestFixtures.cleanUp(helper, creeper);

            var selector = ((MobGoalSelectorAccessor) (Object) creeper).vampirism$getGoalSelector();
            AvoidEntityGoal<?> avoidance = selector.getAvailableGoals().stream()
                    .map(wrapped -> wrapped.getGoal())
                    .filter(goal -> goal.getClass().getName().endsWith("$AvoidVampiresGoal"))
                    .map(goal -> (AvoidEntityGoal<?>) goal)
                    .findFirst().orElse(null);
            helper.assertTrue(avoidance != null, "the production selector contains Vampirism's avoidance goal");
            var wrappedAvoidance = selector.getAvailableGoals().stream()
                    .filter(wrapped -> wrapped.getGoal() == avoidance)
                    .findFirst().orElse(null);
            helper.assertTrue(wrappedAvoidance != null, "the tested goal is owned by the live selector");
            TargetingConditions targeting = avoidanceTargetConditionsForFixture(avoidance);

            helper.assertTrue(targeting.test(creeper, vampirePlayer),
                    "the production goal's own targeting condition accepts an ordinary Vampire");
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "the real registered disguise action becomes active");
            helper.assertTrue(targeting.test(creeper, vampirePlayer),
                    "with disguise targeting disabled, the production goal still accepts the disguised Vampire");
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(true);
            helper.assertTrue(!targeting.test(creeper, vampirePlayer),
                    "with the option enabled, that same production condition excludes the disguised Vampire");
            helper.assertTrue(Helper.isVampire(vampirePlayer),
                    "changing apparent faction presentation does not rewrite Vampire identity");
            helper.assertTrue(vampire.getActionHandler().toggleAction(VampireActions.DISGUISE_VAMPIRE,
                            new ActionHandler.ActivationContext()) == IAction.PERM.ALLOWED,
                    "toggling the registered disguise action off restores the ordinary state");
            helper.assertTrue(targeting.test(creeper, vampirePlayer),
                    "removing disguise restores the production goal's Vampire eligibility");

            ServerPlayer human = GameTestFixtures.player(helper, GameType.SURVIVAL);
            human.setPos(creeper.getX() + 4.0D, creeper.getY(), creeper.getZ());
            human.getAbilities().instabuild = false;
            human.getAbilities().invulnerable = false;
            helper.assertTrue(!targeting.test(creeper, human),
                    "the same production target condition rejects an ordinary human");
            helper.succeed();
        } finally {
            if (vampire != null) vampire.getActionHandler().resetTimers();
            VampirismConfig.SERVER.creeperIgnoreVampire.set(oldIgnore);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(oldTreatAsHuman);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "rc9_creeperAvoidanceRespectsConfiguredVampireDisguise", timeoutTicks = 180)
    public void creeperAvoidanceRespectsConfiguredVampireDisguise(GameTestHelper helper) {
        boolean oldIgnore = VampirismConfig.SERVER.creeperIgnoreVampire.get();
        boolean oldTreatAsHuman = VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.get();
        boolean oldEnabled = VampirismConfig.BALANCE.vaDisguiseEnabled.get();
        int oldCooldown = VampirismConfig.BALANCE.vaDisguiseCooldown.get();
        boolean[] delayedCheckScheduled = {false};
        Runnable restore = () -> {
            VampirismConfig.SERVER.creeperIgnoreVampire.set(oldIgnore);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(oldTreatAsHuman);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(oldEnabled);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(oldCooldown);
        };
        GameTestFixtures.onFinish(helper, restore);
        ServerPlayer vampirePlayer = null;
        try {
            VampirismConfig.SERVER.creeperIgnoreVampire.set(true);
            VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
            VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
            VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
            prepareTargetFloor(helper, CREEPER_FIXTURE_Y, -16, 48, -16, 48, true);
            vampirePlayer = vampireAt(helper, 4.5D, CREEPER_FIXTURE_Y + 2.0D, 2.5D);
            VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(vampirePlayer);
            vampire.getActionHandler().unlockActions(List.of(VampireActions.DISGUISE_VAMPIRE));
            Creeper creeper = EntityType.CREEPER.create(helper.getLevel());
            helper.assertTrue(creeper != null, "vanilla creeper fixture must exist");
            creeper.setPos(vampirePlayer.getX() + 8.0D, vampirePlayer.getY(), vampirePlayer.getZ());
            helper.assertTrue(helper.getLevel().addFreshEntity(creeper), "registered creeper must load with production avoidance goal");
            GameTestFixtures.cleanUp(helper, creeper);
            var selector = ((MobGoalSelectorAccessor) (Object) creeper).vampirism$getGoalSelector();
            AvoidEntityGoal<?> avoidance = selector.getAvailableGoals().stream()
                    .map(wrapped -> wrapped.getGoal())
                    .filter(goal -> goal.getClass().getName().endsWith("$AvoidVampiresGoal"))
                    .map(goal -> (AvoidEntityGoal<?>) goal)
                    .findFirst().orElse(null);
            helper.assertTrue(avoidance != null, "configured creeper must receive the Vampirism avoidance goal");
            var wrappedAvoidance = selector.getAvailableGoals().stream()
                    .filter(wrapped -> wrapped.getGoal() == avoidance)
                    .findFirst().orElse(null);
            helper.assertTrue(wrappedAvoidance != null, "the production avoidance goal is owned by the live selector");
            final ServerPlayer subject = vampirePlayer;
            final VampirePlayer vampireComponent = vampire;
            final Creeper liveCreeper = creeper;
            final AvoidEntityGoal<?> liveAvoidance = avoidance;
            final var liveWrappedAvoidance = wrappedAvoidance;
            final boolean initialIgnore = oldIgnore;
            final boolean initialTreatAsHuman = oldTreatAsHuman;
            final boolean initialEnabled = oldEnabled;
            final int initialCooldown = oldCooldown;
            Runnable cleanup = () -> {
                vampireComponent.getActionHandler().resetTimers();
                VampirismConfig.SERVER.creeperIgnoreVampire.set(initialIgnore);
                VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(initialTreatAsHuman);
                VampirismConfig.BALANCE.vaDisguiseEnabled.set(initialEnabled);
                VampirismConfig.BALANCE.vaDisguiseCooldown.set(initialCooldown);
            };
            helper.runAfterDelay(2, () -> {
                boolean movementCheckScheduled = false;
                try {
                    VampirismConfig.SERVER.creeperIgnoreVampire.set(true);
                    VampirismConfig.BALANCE.vaDisguiseMobsTreatAsHuman.set(false);
                    VampirismConfig.BALANCE.vaDisguiseEnabled.set(true);
                    VampirismConfig.BALANCE.vaDisguiseCooldown.set(0);
                    helper.assertTrue(liveCreeper.onGround(),
                            "the creeper has completed a real server tick and settled on the stone floor");
                    List<ServerPlayer> nearby = helper.getLevel().players().stream()
                            .filter(player -> player.distanceToSqr(liveCreeper) <= 20.0D * 20.0D)
                            .toList();
                    helper.assertTrue(nearby.size() == 1 && nearby.get(0) == subject,
                            "the creeper fixture contains only its ordinary-vampire subject within the registered 20-block range");
                    helper.assertTrue(helper.getLevel().isPositionEntityTicking(liveCreeper.blockPosition())
                                    && helper.getLevel().isPositionEntityTicking(subject.blockPosition())
                                    && liveCreeper.hasLineOfSight(subject)
                                    && avoidanceTargetConditionsForFixture(liveAvoidance).test(liveCreeper, subject),
                            "real Creeper and ordinary vampire are in loaded ticking chunks with clear sight and eligible target");
                    if (liveWrappedAvoidance.isRunning()) liveWrappedAvoidance.stop();
                    liveCreeper.getNavigation().stop();
                    // Sample from the exact declared start on the upper landing, after the
                    // genuine grounding tick. The subject remains stationary; only Creeper
                    // navigation may produce movement in the measured interval.
                    BlockPos origin = helper.absolutePos(BlockPos.ZERO);
                    subject.setPos(origin.getX() + 4.5D, origin.getY() + CREEPER_FIXTURE_Y + 2.0D,
                            origin.getZ() + 2.5D);
                    subject.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    liveCreeper.setPos(origin.getX() + 12.5D, origin.getY() + CREEPER_FIXTURE_Y + 2.0D,
                            origin.getZ() + 2.5D);
                    liveCreeper.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    // Predeclared test-only seed: fix the mob RNG before one real goal sample.
                    liveCreeper.getRandom().setSeed(CREEPER_FLEE_TEST_SEED);
                    boolean initialGoalCanUse = liveAvoidance.canUse();
                    helper.assertTrue(initialGoalCanUse
                                    && avoidedTargetForFixture(liveAvoidance) == subject,
                            "the registered production goal finds a real flee path away from the ordinary vampire");
                    liveWrappedAvoidance.start();
                    helper.assertTrue(liveWrappedAvoidance.isRunning() && liveCreeper.getNavigation().getPath() != null,
                            "the live selector starts the generated flee path");
                    double initialDistance = liveCreeper.distanceTo(subject);
                    var subjectStart = subject.position();
                    var creeperStart = liveCreeper.position();
                    helper.runAfterDelay(4, () -> {
                        try {
                            var traversed = liveCreeper.position().subtract(creeperStart);
                            helper.assertTrue(liveCreeper.distanceTo(subject) > initialDistance
                                            && liveCreeper.position().distanceToSqr(subjectStart) > initialDistance * initialDistance
                                            && traversed.horizontalDistanceSqr() > 0.000001,
                                    "ordinary vampire positive control causes actual horizontal creeper movement away over server ticks");
                            if (liveWrappedAvoidance.isRunning()) liveWrappedAvoidance.stop();
                            helper.succeed();
                        } finally {
                            cleanup.run();
                        }
                    });
                    movementCheckScheduled = true;
                } finally {
                    if (!movementCheckScheduled) cleanup.run();
                }
            });
            delayedCheckScheduled[0] = true;
        } finally {
            if (!delayedCheckScheduled[0]) {
                if (vampirePlayer != null) {
                    ((VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(vampirePlayer))
                            .getActionHandler().resetTimers();
                }
                restore.run();
            }
        }
    }

    private static void assertUniformNameColor(GameTestHelper helper, Component name, String expected, TextColor color) {
        helper.assertTrue(name != null && name.getString().equals(expected), "lord title and profile name are visible");
        Optional<String> wrongColor = name.visit((style, text) -> !text.isEmpty() && !color.equals(style.getColor())
                ? Optional.of(text) : Optional.empty(), Style.EMPTY);
        helper.assertTrue(wrongColor.isEmpty(), "every visible glyph of the lord title and nickname uses faction color");
    }

    private static ServerPlayer vampireAt(GameTestHelper helper, double xOffset, double yOffset, double zOffset) {
        ServerPlayer player = GameTestFixtures.player(helper, GameType.SURVIVAL);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        player.setPos(origin.getX() + xOffset, origin.getY() + yOffset, origin.getZ() + zOffset);
        player.getAbilities().instabuild = false;
        // Fabric GameTest's mock player is invulnerable by default; vanilla
        // TargetingConditions correctly rejects it until the fixture opts into
        // ordinary Survival targetability.
        player.getAbilities().invulnerable = false;
        FactionPlayerHandler handler = FactionPlayerHandler.getOpt(player).orElseThrow();
        helper.assertTrue(handler.setFactionAndLevel(VReference.VAMPIRE_FACTION,
                        VReference.VAMPIRE_FACTION.getHighestReachableLevel()),
                "the server player fixture enters the registered Vampire faction at maximum level");
        VampirePlayer vampire = (VampirePlayer) VampirismComponentKeys.VAMPIRE_PLAYER.get(player);
        GameTestFixtures.onFinish(helper, () -> vampire.getActionHandler().resetTimers());
        return player;
    }

    private static NearestAttackableTargetGoal<?> playerTargetGoal(Mob mob) {
        return mob.targetSelector.getAvailableGoals().stream()
                .filter(wrapped -> wrapped.getPriority() == 2
                        && wrapped.getGoal() instanceof NearestAttackableTargetGoal<?> goal
                        && goal instanceof NearestTargetGoalModifier modifier
                        && modifier.vampirism$getTargetType() == Player.class)
                .map(wrapped -> (NearestAttackableTargetGoal<?>) wrapped.getGoal())
                .findFirst().orElse(null);
    }

    private static void prepareTargetFloor(GameTestHelper helper) {
        prepareTargetFloor(helper, FIXTURE_Y, 0, 24, 0, 16);
    }

    private static void prepareTargetFloor(GameTestHelper helper, int fixtureY,
                                           int minX, int maxX, int minZ, int maxZ) {
        prepareTargetFloor(helper, fixtureY, minX, maxX, minZ, maxZ, false);
    }

    private static void prepareTargetFloor(GameTestHelper helper, int fixtureY,
                                           int minX, int maxX, int minZ, int maxZ, boolean terrace) {
        Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
        GameTestFixtures.onFinish(helper, () -> previous.forEach((pos, state) ->
                helper.getLevel().setBlock(pos, state, 3)));
        for (int x = minX; x < maxX; x++) {
            for (int z = minZ; z < maxZ; z++) {
                // Vanilla RandomPos with the original fixed seed produces no Y=0
                // offset out of ten samples. Its (12,-1,-16) offset lands on this
                // reachable one-block-lower terrace, preserving real pathfinding.
                int height = terrace && x >= 16 ? fixtureY : fixtureY + 1;
                BlockPos absolute = helper.absolutePos(new BlockPos(x, height, z));
                previous.put(absolute, helper.getLevel().getBlockState(absolute));
                helper.getLevel().setBlock(absolute, Blocks.STONE.defaultBlockState(), 3);
            }
        }
    }

    private static Object targetForFixture(NearestAttackableTargetGoal<?> goal) {
        return FixtureFields.get(goal, NearestAttackableTargetGoal.class, LivingEntity.class, "target", "field_6644");
    }

    private static TargetingConditions avoidanceTargetConditionsForFixture(AvoidEntityGoal<?> goal) {
        return (TargetingConditions) FixtureFields.get(goal, AvoidEntityGoal.class, TargetingConditions.class,
                "avoidEntityTargeting", "field_18084");
    }

    private static Object avoidedTargetForFixture(AvoidEntityGoal<?> goal) {
        return FixtureFields.get(goal, AvoidEntityGoal.class, LivingEntity.class, "toAvoid", "field_6390");
    }

    private static TargetingConditions targetConditionsForFixture(NearestAttackableTargetGoal<?> goal) {
        return (TargetingConditions) FixtureFields.get(goal, NearestAttackableTargetGoal.class, TargetingConditions.class,
                "targetConditions", "field_6642");
    }

    private static boolean hasModifier(AttributeInstance attribute, UUID id) {
        return attribute != null && attribute.getModifier(id) != null;
    }

    private static void applyEquippedItemModifiers(ServerPlayer player, EquipmentSlot slot, ItemStack stack) {
        stack.getAttributeModifiers(slot).forEach((attribute, modifier) -> {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null && instance.getModifier(modifier.getId()) == null) {
                instance.addTransientModifier(modifier);
            }
        });
    }

    private static void setRandomIntervalForFixture(NearestAttackableTargetGoal<?> goal, int interval) {
        FixtureFields.setInt(goal, NearestAttackableTargetGoal.class, "randomInterval", "field_6641", interval);
    }
}
