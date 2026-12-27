package de.teamlapen.vampirism.api.items;

import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Triple;

import java.util.List;
import java.util.Optional;

public interface IExtendedBrewingRecipeRegistry {

    /** Legacy live registration. New addons should register in the common PotionAddon entrypoint. */
    void addMix(ExtendedPotionMix potionMix);

    void addMix(ExtendedPotionMix[] mixPredicate);

    boolean brewPotions(NonNullList<ItemStack> inputs, ItemStack ingredient, ItemStack extraIngredient, IExtendedBrewingCapabilities capabilities, int[] inputIndexes, boolean onlyExtended);

    boolean canBrew(NonNullList<ItemStack> inputs, ItemStack ingredient, ItemStack extraIngredient, IExtendedBrewingCapabilities capabilities, int[] inputIndexes);

    Optional<Triple<ItemStack, Integer, Integer>> getOutput(ItemStack bottle, ItemStack ingredient, ItemStack extraIngredient, IExtendedBrewingCapabilities capabilities, boolean onlyExtended);

    List<ExtendedPotionMix> getPotionMixes();

    /** Stable addon declaration variant identifier. Built-in and legacy mixes may have no ID. */
    default Optional<ResourceLocation> getMixId(ExtendedPotionMix mix) {
        return mix.getRegistrationId();
    }

    boolean hasOutput(ItemStack input, ItemStack ingredient, ItemStack extraIngredient, IExtendedBrewingCapabilities capabilities);

    boolean isValidExtraIngredient(ItemStack stack);

    boolean isValidIngredient(ItemStack stack);

    boolean isValidInput(ItemStack stack);

    interface IExtendedBrewingCapabilities {
        default boolean isConcentratedBrewing() {
            return false;
        }

        default boolean isDurableBrewing() {
            return false;
        }

        default boolean isEfficientBrewing() {
            return false;
        }

        default boolean isMasterBrewing() {
            return false;
        }

        default boolean isMultiTaskBrewing() {
            return false;
        }

        default boolean isSwiftBrewing() {
            return false;
        }
    }

}
