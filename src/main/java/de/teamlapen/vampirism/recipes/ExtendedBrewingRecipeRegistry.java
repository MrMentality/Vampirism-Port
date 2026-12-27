package de.teamlapen.vampirism.recipes;

import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.IExtendedBrewingRecipeRegistry;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.crafting.Ingredient;
import org.apache.commons.lang3.tuple.Triple;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Fabric implementation of the extended brewing API registry.
 */
public class ExtendedBrewingRecipeRegistry implements IExtendedBrewingRecipeRegistry {

    // Replacing immutable snapshots avoids clearing Ingredient's cached tag stacks
    // on a shared client/server object while another thread is reading it.
    private volatile List<ExtendedPotionMix> conversionMixes = List.of();
    private final Set<ResourceLocation> addonIds = new HashSet<>();
    private boolean managedRegistrationClosed;

    @Override
    public synchronized void addMix(ExtendedPotionMix potionMix) {
        addMix(new ExtendedPotionMix[]{potionMix});
    }

    @Override
    public synchronized void addMix(ExtendedPotionMix[] mixPredicate) {
        // Preserve the legacy live registry and its potion suppliers for existing addons,
        // including addons whose Fabric main entrypoint runs after ours.
        Objects.requireNonNull(mixPredicate);
        List<ExtendedPotionMix> checked = new ArrayList<>(mixPredicate.length);
        for (ExtendedPotionMix mix : mixPredicate) {
            checked.add(Objects.requireNonNull(mix));
        }
        append(checked);
    }

    /** One stable ID per logical addon recipe; a second variant is the efficient reduction. */
    synchronized void addAddonMix(ResourceLocation id, ExtendedPotionMix[] variants) {
        requireManagedRegistrationOpen();
        Objects.requireNonNull(id);
        Objects.requireNonNull(variants);
        if (addonIds.contains(id)) throw new IllegalArgumentException("Duplicate addon potion mix: " + id);
        if (variants.length < 1 || variants.length > 2) throw new IllegalArgumentException("Expected one normal and optional efficient variant: " + id);
        List<ExtendedPotionMix> checked = new ArrayList<>(variants.length);
        ExtendedPotionMix normal = null;
        ExtendedPotionMix efficient = null;
        for (ExtendedPotionMix raw : variants) {
            Objects.requireNonNull(raw);
            String suffix = raw.efficient ? "/efficient" : "/normal";
            ExtendedPotionMix mix = raw.registeredCopy(Optional.of(new ResourceLocation(id.getNamespace(), id.getPath() + suffix)));
            if (mix.efficient) {
                if (efficient != null) throw new IllegalArgumentException("Duplicate efficient variant: " + id);
                efficient = mix;
            } else {
                if (normal != null) throw new IllegalArgumentException("Duplicate normal variant: " + id);
                normal = mix;
            }
            checked.add(mix);
        }
        if (normal == null || (efficient != null && !isReduction(normal, efficient))) {
            throw new IllegalArgumentException("Efficient potion variant must reduce the same normal recipe: " + id);
        }
        append(checked);
        addonIds.add(id);
    }

    private static boolean isReduction(ExtendedPotionMix normal, ExtendedPotionMix efficient) {
        return normal.input.get() == efficient.input.get() && normal.output.get() == efficient.output.get()
                && normal.durable == efficient.durable && normal.concentrated == efficient.concentrated && normal.master == efficient.master
                && efficient.reagent1Count <= normal.reagent1Count && efficient.reagent2Count <= normal.reagent2Count
                && (efficient.reagent1Count < normal.reagent1Count || efficient.reagent2Count < normal.reagent2Count)
                && sameDeclaration(normal.reagent1, efficient.reagent1)
                && (efficient.reagent2Count == 0 || sameDeclaration(normal.reagent2, efficient.reagent2));
    }

    private static boolean sameDeclaration(Optional<Ingredient> first, Optional<Ingredient> second) {
        // A custom ingredient may be the very same object; don't serialize it merely
        // to compare identity. Otherwise compare its declared recipe representation.
        return first.equals(second) || first.map(Ingredient::toJson).equals(second.map(Ingredient::toJson));
    }

    private void append(List<ExtendedPotionMix> checked) {
        List<ExtendedPotionMix> updated = new ArrayList<>(conversionMixes);
        updated.addAll(checked);
        conversionMixes = List.copyOf(updated);
    }

    private void requireManagedRegistrationOpen() {
        if (managedRegistrationClosed) throw new IllegalStateException("Managed potion recipe registration is closed; use the Vampirism potion addon entrypoint");
    }

    synchronized void closeManagedRegistration() {
        requireManagedRegistrationOpen();
        managedRegistrationClosed = true;
    }

    /**
     * Tag values may change on world load, sync or datapack reload. Rebuild only
     * our declarations into a fresh snapshot; retain the potion identities and IDs.
     */
    synchronized void refreshIngredients() {
        List<ExtendedPotionMix> refreshed = new ArrayList<>(conversionMixes.size());
        for (ExtendedPotionMix mix : conversionMixes) refreshed.add(mix.refreshedIngredients());
        conversionMixes = List.copyOf(refreshed);
    }

    @Override
    public boolean brewPotions(@NotNull NonNullList<ItemStack> inputs, @NotNull ItemStack ingredient,
                               @NotNull ItemStack extraIngredient, @NotNull IExtendedBrewingCapabilities capabilities,
                               int @NotNull [] inputIndexes, boolean onlyExtended) {
        boolean brewed = false;
        int useMain = 0;
        int useExtra = 0;
        List<ExtendedPotionMix> snapshot = conversionMixes;
        for (int index : inputIndexes) {
            Optional<Triple<ItemStack, Integer, Integer>> output =
                    getOutput(snapshot, inputs.get(index), ingredient, extraIngredient, capabilities, onlyExtended);
            if (output.isPresent()) {
                Triple<ItemStack, Integer, Integer> triple = output.get();
                inputs.set(index, triple.getLeft());
                useMain = Math.max(useMain, triple.getMiddle());
                useExtra = Math.max(useExtra, triple.getRight());
                brewed = true;
            }
        }
        ingredient.shrink(useMain);
        extraIngredient.shrink(useExtra);
        return brewed;
    }

    @Override
    public boolean canBrew(@NotNull NonNullList<ItemStack> inputs, @NotNull ItemStack ingredient,
                           @NotNull ItemStack extraIngredient, @NotNull IExtendedBrewingCapabilities capabilities,
                           int @NotNull [] inputIndexes) {
        if (ingredient.isEmpty()) return false;
        for (int index : inputIndexes) {
            if (hasOutput(inputs.get(index), ingredient, extraIngredient, capabilities)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public @NotNull Optional<Triple<ItemStack, Integer, Integer>> getOutput(@NotNull ItemStack bottle,
                                                                            @NotNull ItemStack ingredient,
                                                                            @NotNull ItemStack extraIngredient,
                                                                            @NotNull IExtendedBrewingCapabilities capabilities,
                                                                            boolean onlyExtended) {
        return getOutput(conversionMixes, bottle, ingredient, extraIngredient, capabilities, onlyExtended);
    }

    private Optional<Triple<ItemStack, Integer, Integer>> getOutput(List<ExtendedPotionMix> snapshot, ItemStack bottle,
                                                                      ItemStack ingredient, ItemStack extraIngredient,
                                                                      IExtendedBrewingCapabilities capabilities, boolean onlyExtended) {
        if (bottle.isEmpty() || bottle.getCount() != 1 || ingredient.isEmpty()) {
            return Optional.empty();
        }
        Potion potion = PotionUtils.getPotion(bottle);
        if (bottle.getItem() instanceof ThrowablePotionItem
                && potion.getEffects().stream().anyMatch(effect -> effect.getEffect().getCategory() == MobEffectCategory.BENEFICIAL)) {
            return Optional.empty();
        }

        Item item = bottle.getItem();
        List<ExtendedPotionMix> possibleResults = new ArrayList<>();
        for (ExtendedPotionMix mix : snapshot) {
            if (mix.input.get() == potion
                    && mix.reagent1.filter(reagent -> reagent.test(ingredient)).isPresent()
                    && ingredient.getCount() >= mix.reagent1Count
                    && (mix.reagent2Count <= 0
                    || (mix.reagent2.filter(reagent -> reagent.test(extraIngredient)).isPresent()
                    && extraIngredient.getCount() >= mix.reagent2Count))
                    && mix.canBrew(capabilities)) {
                possibleResults.add(mix);
            }
        }
        if (!possibleResults.isEmpty()) {
            possibleResults.sort((mix1, mix2) ->
                    mix1.efficient ? (mix2.efficient ? 0 : -1) : (mix2.efficient ? 1 : 0));
            ExtendedPotionMix mix = possibleResults.get(0);
            return Optional.of(Triple.of(PotionUtils.setPotion(new ItemStack(item), mix.output.get()),
                    mix.reagent1Count, mix.reagent2Count));
        }

        if (onlyExtended || !PotionBrewing.hasMix(bottle, ingredient)) {
            return Optional.empty();
        }
        return Optional.of(Triple.of(PotionBrewing.mix(ingredient, bottle), 1, 0));
    }

    @Override
    public @NotNull List<ExtendedPotionMix> getPotionMixes() {
        return conversionMixes;
    }

    @Override
    public boolean hasOutput(@NotNull ItemStack input, @NotNull ItemStack ingredient,
                             @NotNull ItemStack extraIngredient, @NotNull IExtendedBrewingCapabilities capabilities) {
        return getOutput(input, ingredient, extraIngredient, capabilities, false).isPresent();
    }

    @Override
    public boolean isValidExtraIngredient(@NotNull ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (ExtendedPotionMix mix : conversionMixes) {
            if (mix.reagent2.filter(reagent -> reagent.test(stack)).isPresent()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isValidIngredient(@NotNull ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (ExtendedPotionMix mix : conversionMixes) {
            if (mix.reagent1.filter(reagent -> reagent.test(stack)).isPresent()) {
                return true;
            }
        }
        return PotionBrewing.isIngredient(stack);
    }

    @Override
    public boolean isValidInput(@NotNull ItemStack stack) {
        if (stack.getCount() != 1) return false;
        Item item = stack.getItem();
        return item == Items.POTION
                || item == Items.SPLASH_POTION
                || item == Items.LINGERING_POTION
                || item == Items.GLASS_BOTTLE
                || PotionBrewing.isIngredient(stack);
    }
}
