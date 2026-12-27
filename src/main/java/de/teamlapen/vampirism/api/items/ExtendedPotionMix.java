package de.teamlapen.vampirism.api.items;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.fabricmc.fabric.api.recipe.v1.ingredient.FabricIngredient;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

public class ExtendedPotionMix {
    public final Supplier<? extends Potion> input;
    public final Optional<Ingredient> reagent1;
    public final int reagent1Count;
    public final Optional<Ingredient> reagent2;
    public final int reagent2Count;
    public final Supplier<? extends Potion> output;
    public final boolean durable;
    public final boolean concentrated;
    public final boolean master;
    public final boolean efficient;
    private final Optional<ResourceLocation> registrationId;

    private ExtendedPotionMix(Supplier<? extends Potion> inputIn, Optional<Ingredient> reagentIn1, int count1,
                               Optional<Ingredient> reagentIn2, int count2, Supplier<? extends Potion> outputIn,
                               boolean durable, boolean concentrated, boolean master, boolean efficient,
                               Optional<ResourceLocation> registrationId) {
        this.input = inputIn;
        this.reagent1 = reagentIn1;
        this.reagent1Count = count1;
        this.reagent2 = reagentIn2;
        this.reagent2Count = count2;
        this.output = outputIn;
        this.durable = durable;
        this.concentrated = concentrated;
        this.master = master;
        this.efficient = efficient;
        this.registrationId = registrationId;
    }

    public boolean canBrew(IExtendedBrewingRecipeRegistry.@NotNull IExtendedBrewingCapabilities cap) {
        return (!master || cap.isMasterBrewing()) && (!durable || cap.isDurableBrewing())
                && (!concentrated || cap.isConcentratedBrewing()) && (!efficient || cap.isEfficientBrewing());
    }

    /** Addon mix variant ID, if declared through the managed addon entrypoint. */
    public Optional<ResourceLocation> getRegistrationId() {
        return registrationId;
    }

    /**
     * Snapshot registered potion identities and ingredient declarations. Do not query
     * Ingredient#getItems here: item tags are not necessarily bound during mod initialization.
     * Reconstructing from the declaration also drops vanilla Ingredient's cached tag expansion.
     */
    @ApiStatus.Internal
    public ExtendedPotionMix registeredCopy(Optional<ResourceLocation> id) {
        Potion in = requireRegisteredPotion(input.get(), "input");
        Potion out = requireRegisteredPotion(output.get(), "output");
        Optional<Ingredient> first = freshIngredient(reagent1, reagent1Count, false);
        Optional<Ingredient> second = freshIngredient(reagent2, reagent2Count, true);
        return new ExtendedPotionMix(() -> in, first, reagent1Count, second, reagent2Count,
                () -> out, durable, concentrated, master, efficient, Objects.requireNonNull(id));
    }

    /** Refresh tag caches without resolving legacy input/output suppliers. */
    @ApiStatus.Internal
    public ExtendedPotionMix refreshedIngredients() {
        boolean managed = registrationId.isPresent();
        return new ExtendedPotionMix(input, reagent1.map(value -> freshDeclaration(value, managed)), reagent1Count,
                reagent2.map(value -> freshDeclaration(value, managed)), reagent2Count, output,
                durable, concentrated, master, efficient, registrationId);
    }

    private static Ingredient freshDeclaration(Ingredient ingredient, boolean managed) {
        boolean custom = (Object) ingredient instanceof FabricIngredient fabric && fabric.getCustomIngredient() != null;
        // Legacy registrations may intentionally use opaque/caller-owned custom ingredients.
        // Managed ones must roundtrip their registered Fabric serializer, including nested tags.
        if (custom && !managed) return ingredient;
        if (!custom && ingredient.isEmpty()) return ingredient;
        var json = ingredient.toJson();
        Ingredient copy = Ingredient.fromJson(json);
        if (managed && (!json.equals(copy.toJson()) || (custom && !((Object) copy instanceof FabricIngredient fabric
                && fabric.getCustomIngredient() != null)))) {
            throw new IllegalArgumentException("Managed potion ingredient must preserve its registered declaration on serialization");
        }
        return copy;
    }

    private static Potion requireRegisteredPotion(Potion potion, String role) {
        if (potion == null || potion == Potions.EMPTY || BuiltInRegistries.POTION.getResourceKey(potion).isEmpty()) {
            throw new IllegalArgumentException("Extended potion mix " + role + " must be a registered non-empty potion");
        }
        return potion;
    }

    private static Optional<Ingredient> freshIngredient(Optional<Ingredient> ingredient, int count, boolean optional) {
        if (count < (optional ? 0 : 1) || count > 64 || ingredient.isPresent() != (count > 0)) {
            throw new IllegalArgumentException("Invalid extended potion mix ingredient count: " + count);
        }
        return ingredient.map(value -> {
            boolean custom = (Object) value instanceof FabricIngredient fabric && fabric.getCustomIngredient() != null;
            if (!custom && value.isEmpty()) throw new IllegalArgumentException("Positive-count potion ingredient must not be empty");
            Ingredient copy = freshDeclaration(value, true);
            if (!custom && copy.isEmpty()) throw new IllegalArgumentException("Positive-count potion ingredient has an empty declaration");
            return copy;
        });
    }

    public static class Builder {
        private static final Supplier<Ingredient> EMPTY_SUPPLIER = () -> Ingredient.EMPTY;
        private static final Supplier<Ingredient> VAMPIRE_BLOOD = () -> Ingredient.of(
                BuiltInRegistries.ITEM.getOptional(new ResourceLocation("vampirism", "vampire_blood_bottle"))
                        .orElseThrow(() -> new IllegalStateException("Vampirism blood item is not registered; build potion mixes during potion registration")));

        private final Supplier<? extends Potion> input;
        private final Supplier<? extends Potion> output;
        private @NotNull Supplier<Ingredient> reagent1 = EMPTY_SUPPLIER;
        private int reagent1Count = 0;
        private int reagent1CountReduced = -1;
        private @NotNull Supplier<Ingredient> reagent2 = EMPTY_SUPPLIER;
        private int reagent2Count = 0;
        private int reagent2CountReduced = -1;
        private boolean durable = false;
        private boolean concentrated = false;
        private boolean master = false;

        public Builder(Supplier<? extends Potion> input, Supplier<? extends Potion> output) {
            this.input = Objects.requireNonNull(input);
            this.output = Objects.requireNonNull(output);
        }

        public Builder blood() {
            return this.extraIngredient(VAMPIRE_BLOOD);
        }

        public ExtendedPotionMix @NotNull [] build() {
            validateCount(reagent1Count, reagent1CountReduced, false);
            validateCount(reagent2Count, reagent2CountReduced, true);
            boolean efficient = reagent1CountReduced != -1 || reagent2CountReduced != -1;
            ExtendedPotionMix[] result = new ExtendedPotionMix[efficient ? 2 : 1];
            result[0] = new ExtendedPotionMix(input,
                    reagent1Count == 0 ? Optional.empty() : Optional.of(reagent1.get()), reagent1Count,
                    reagent2Count == 0 ? Optional.empty() : Optional.of(reagent2.get()), reagent2Count,
                    output, durable, concentrated, master, false, Optional.empty());
            if (efficient) {
                result[1] = new ExtendedPotionMix(input,
                        reagent1Count == 0 || reagent1CountReduced == 0 ? Optional.empty() : Optional.of(reagent1.get()),
                        reagent1CountReduced != -1 ? reagent1CountReduced : reagent1Count,
                        reagent2Count == 0 || reagent2CountReduced == 0 ? Optional.empty() : Optional.of(reagent2.get()),
                        reagent2CountReduced != -1 ? reagent2CountReduced : reagent2Count,
                        output, durable, concentrated, master, true, Optional.empty());
            }
            return result;
        }

        private static void validateCount(int count, int reduced, boolean optional) {
            int minimum = optional ? 0 : 1;
            if (count < minimum || count > 64 || (reduced != -1 && (reduced < minimum || reduced > count))) {
                throw new IllegalArgumentException("Invalid potion mix count or efficient count: " + count + "/" + reduced);
            }
        }

        public @NotNull Builder concentrated() { this.concentrated = true; return this; }
        public @NotNull Builder durable() { this.durable = true; return this; }
        public @NotNull Builder master() { this.master = true; return this; }

        public @NotNull Builder extraIngredient(Supplier<Ingredient> i) {
            this.reagent2 = i; this.reagent2Count = 1; this.reagent2CountReduced = -1; return this;
        }
        public @NotNull Builder extraIngredient(Supplier<Ingredient> i, int count) {
            this.reagent2 = i; this.reagent2Count = count; this.reagent2CountReduced = -1; return this;
        }
        public @NotNull Builder extraIngredient(Supplier<Ingredient> i, int count, int countReduced) {
            this.reagent2 = i; this.reagent2Count = count; this.reagent2CountReduced = countReduced; return this;
        }
        public @NotNull Builder ingredient(Supplier<Ingredient> i) {
            this.reagent1 = i; this.reagent1Count = 1; this.reagent1CountReduced = -1; return this;
        }
        public @NotNull Builder ingredient(Supplier<Ingredient> i, int count) {
            this.reagent1 = i; this.reagent1Count = count; this.reagent1CountReduced = -1; return this;
        }
        public @NotNull Builder ingredient(Supplier<Ingredient> i, int count, int reducedCount) {
            this.reagent1 = i; this.reagent1Count = count; this.reagent1CountReduced = reducedCount; return this;
        }
    }
}
