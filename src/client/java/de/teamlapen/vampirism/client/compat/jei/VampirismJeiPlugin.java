package de.teamlapen.vampirism.client.compat.jei;

import de.teamlapen.vampirism.REFERENCE;
import de.teamlapen.vampirism.client.compat.viewer.RecipeCatalog;
import de.teamlapen.vampirism.api.VampirismAPI;
import de.teamlapen.vampirism.api.VampirismRegistries;
import de.teamlapen.vampirism.api.items.IFactionExclusiveItem;
import de.teamlapen.vampirism.api.items.IWeaponTableRecipe;
import de.teamlapen.vampirism.api.items.IOilItem;
import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.oil.IApplicableOil;
import de.teamlapen.vampirism.api.items.oil.IOil;
import de.teamlapen.vampirism.core.ModBlocks;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.core.ModMenus;
import de.teamlapen.vampirism.core.ModRecipes;
import de.teamlapen.vampirism.items.BlessableItem;
import de.teamlapen.vampirism.inventory.AlchemicalCauldronMenu;
import de.teamlapen.vampirism.inventory.WeaponTableMenu;
import de.teamlapen.vampirism.entity.player.tasks.reward.ItemReward;
import de.teamlapen.vampirism.api.entity.player.task.Task;
import de.teamlapen.vampirism.util.OilUtils;
import de.teamlapen.vampirism.util.RegUtil;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.ingredients.subtypes.IIngredientSubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.vanilla.IJeiAnvilRecipe;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;
import mezz.jei.api.recipe.vanilla.IVanillaRecipeFactory;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

/** Optional JEI integration. This class is discovered through Fabric's jei_mod_plugin entrypoint. */
@JeiPlugin
public final class VampirismJeiPlugin implements IModPlugin {
    public static final RecipeType<IWeaponTableRecipe> WEAPON_TABLE = RecipeType.create("vampirism", "hunter_weapon", IWeaponTableRecipe.class);
    public static final RecipeType<de.teamlapen.vampirism.recipes.AlchemicalCauldronRecipe> ALCHEMICAL_CAULDRON = RecipeType.create("vampirism", "alchemical_cauldron", de.teamlapen.vampirism.recipes.AlchemicalCauldronRecipe.class);
    public static final RecipeType<Task> TASK = RecipeType.create("vampirism", "task", Task.class);
    public static final RecipeType<BlessableItem.Recipe> BLESSING = RecipeType.create("vampirism", "blessing", BlessableItem.Recipe.class);
    public static final RecipeType<JeiPotionMix> POTION = RecipeType.create("vampirism", "potion", JeiPotionMix.class);
    public static final RecipeType<de.teamlapen.vampirism.recipes.AlchemyTableRecipe> ALCHEMY_TABLE = RecipeType.create("vampirism", "alchemy_table", de.teamlapen.vampirism.recipes.AlchemyTableRecipe.class);

    public static final RecipeType<ShapelessRecipe> OIL = RecipeType.create("vampirism", "oil_crafting", ShapelessRecipe.class);

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return new ResourceLocation(REFERENCE.MODID, "plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var helper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new VampirismJeiCategories.Cauldron(helper),
                new VampirismJeiCategories.WeaponTable(helper),
                new VampirismJeiCategories.TaskRewards(helper),
                new VampirismJeiCategories.PotionTable(helper),
                new VampirismJeiCategories.AlchemyTable(helper),
                new VampirismJeiCategories.Blessing(helper),
                new VampirismJeiCategories.OilCrafting(helper));
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addRecipeClickArea(de.teamlapen.vampirism.client.gui.screens.AlchemicalCauldronScreen.class, 80, 34, 20, 15, ALCHEMICAL_CAULDRON);
        registration.addRecipeClickArea(de.teamlapen.vampirism.client.gui.screens.WeaponTableScreen.class, 114, 46, 20, 15, WEAPON_TABLE);
        registration.addRecipeClickArea(de.teamlapen.vampirism.client.gui.screens.PotionTableScreen.class, 145, 17, 9, 28, POTION);
        registration.addRecipeClickArea(de.teamlapen.vampirism.client.gui.screens.AlchemyTableScreen.class, 73, 57, 28, 8, ALCHEMY_TABLE);
        registration.addRecipeClickArea(de.teamlapen.vampirism.client.gui.screens.AlchemyTableScreen.class, 104, 36, 32, 32, ALCHEMY_TABLE);
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(AlchemicalCauldronMenu.class, ModMenus.ALCHEMICAL_CAULDRON,
                ALCHEMICAL_CAULDRON, 0, 2, 4, 36);
        registration.addRecipeTransferHandler(AlchemicalCauldronMenu.class, ModMenus.ALCHEMICAL_CAULDRON,
                RecipeTypes.FUELING, 3, 1, 4, 36);
        registration.addRecipeTransferHandler(WeaponTableMenu.class, ModMenus.WEAPON_TABLE,
                WEAPON_TABLE, 1, 16, 17, 36);
    }

    @Override
    public void registerRecipeCatalysts(mezz.jei.api.registration.IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(Items.CRAFTING_TABLE), OIL);
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(ModItems.OIL_BOTTLE, (stack, context) -> {
            if (!(stack.getItem() instanceof IOilItem oilItem)) {
                return IIngredientSubtypeInterpreter.NONE;
            }
            return RegUtil.id(oilItem.getOil(stack)).toString();
        });
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        var manager = level.getRecipeManager();
        registration.addRecipes(ALCHEMICAL_CAULDRON, manager.getAllRecipesFor(ModRecipes.ALCHEMICAL_CAULDRON_TYPE));
        registration.addRecipes(WEAPON_TABLE, manager.getAllRecipesFor(ModRecipes.WEAPONTABLE_CRAFTING_TYPE));
        registration.addRecipes(ALCHEMY_TABLE, manager.getAllRecipesFor(ModRecipes.ALCHEMICAL_TABLE_TYPE));
        level.registryAccess().registry(VampirismRegistries.TASK_ID).ifPresent(tasks -> registration.addRecipes(TASK, tasks.stream()
                .filter(task -> task.getReward() instanceof ItemReward).toList()));
        registration.addRecipes(POTION, VampirismAPI.extendedBrewingRecipeRegistry().getPotionMixes().stream()
                .map(JeiPotionMix::createFromMix)
                .flatMap(java.util.Collection::stream)
                .toList());
        registration.addRecipes(RecipeTypes.BREWING, createHolyWaterBrewingRecipes(registration.getVanillaRecipeFactory()));
        registration.addRecipes(BLESSING, BlessableItem.getBlessableRecipes());
        registration.addRecipes(RecipeTypes.ANVIL, getRepairRecipes(registration.getVanillaRecipeFactory()));

        registration.addRecipes(OIL, RecipeCatalog.oilRecipes(level.registryAccess()));
    }

    private static List<IJeiBrewingRecipe> createHolyWaterBrewingRecipes(IVanillaRecipeFactory factory) {
        return RecipeCatalog.holyWater().stream().map(r -> factory.createBrewingRecipe(
                List.of(r.reagent()), List.of(r.input()), r.output(), r.id())).toList();
    }

    private static List<IJeiAnvilRecipe> getRepairRecipes(IVanillaRecipeFactory factory) {
        return RecipeCatalog.repairs().stream().map(r -> factory.createAnvilRecipe(
                List.of(r.left()), r.right(), List.of(r.output()))).toList();
    }
}
