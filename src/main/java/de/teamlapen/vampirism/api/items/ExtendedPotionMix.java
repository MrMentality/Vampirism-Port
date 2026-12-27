package de.teamlapen.vampirism.api.items;

import com.google.gson.JsonElement;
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

    /** Capture potion identities and immutable ingredient declarations, never matching stacks. */
    @ApiStatus.Internal
    public Prepared prepareRegistration(Optional<ResourceLocation> id) {
        return new Prepared(this, Objects.requireNonNull(id));
    }

    /** Eager form for callers that know all ingredient serializers have initialized. */
    @ApiStatus.Internal
    public ExtendedPotionMix registeredCopy(Optional<ResourceLocation> id) {
        return prepareRegistration(id).resolve();
    }

    private ExtendedPotionMix withIngredients(Optional<Ingredient> first, Optional<Ingredient> second) {
        return new ExtendedPotionMix(input, first, reagent1Count, second, reagent2Count, output,
                durable, concentrated, master, efficient, registrationId);
    }

    /** Legacy snapshots retain opaque addon-owned predicates and lazy potion suppliers. */
    @ApiStatus.Internal
    public ExtendedPotionMix refreshedIngredients() {
        return withIngredients(reagent1.map(this::refresh), reagent2.map(this::refresh));
    }

    private Ingredient refresh(Ingredient value) {
        boolean custom = isCustom(value);
        if (registrationId.isEmpty()) {
            return custom || value.isEmpty() ? value : Ingredient.fromJson(value.toJson());
        }
        if (!custom && value.isEmpty()) return value;
        return new Declaration(value.toJson().deepCopy(), custom).resolve();
    }

    private static boolean isCustom(Ingredient value) {
        return (Object) value instanceof FabricIngredient fabric && fabric.getCustomIngredient() != null;
    }

    private record Declaration(JsonElement json, boolean custom) {
        Ingredient resolve() {
            Ingredient copy = Ingredient.fromJson(json.deepCopy());
            if (isCustom(copy) != custom || !json.equals(copy.toJson()) || (!custom && copy.isEmpty())) {
                throw new IllegalArgumentException("Potion ingredient serializer did not preserve its declaration");
            }
            return copy;
        }

        static Optional<Declaration> capture(Optional<Ingredient> value, int count, boolean optional) {
            if (count < (optional ? 0 : 1) || count > 64 || value.isPresent() != (count > 0)) {
                throw new IllegalArgumentException("Invalid extended potion mix ingredient count: " + count);
            }
            return value.map(i -> {
                boolean custom = isCustom(i);
                if (!custom && i.isEmpty()) throw new IllegalArgumentException("Positive-count potion ingredient must not be empty");
                return new Declaration(i.toJson().deepCopy(), custom);
            });
        }
    }

    /**
     * No reference to the addon's original ingredients or mutable JSON escapes registration.
     * Fabric registers its builtin ingredient serializers in another mod's main entrypoint;
     * capturing uses the ingredient's own writer, decoding requires the corresponding serializers to be registered.
     */
    @ApiStatus.Internal
    public static final class Prepared {
        private final ExtendedPotionMix shape;
        private final Optional<Declaration> first, second;

        private Prepared(ExtendedPotionMix raw, Optional<ResourceLocation> id) {
            Potion in = requireRegisteredPotion(raw.input.get(), "input");
            Potion out = requireRegisteredPotion(raw.output.get(), "output");
            first = Declaration.capture(raw.reagent1, raw.reagent1Count, false);
            second = Declaration.capture(raw.reagent2, raw.reagent2Count, true);
            shape = new ExtendedPotionMix(() -> in, Optional.empty(), raw.reagent1Count,
                    Optional.empty(), raw.reagent2Count, () -> out, raw.durable, raw.concentrated,
                    raw.master, raw.efficient, id);
        }

        public boolean usesCustomSerializer() {
            return first.filter(Declaration::custom).isPresent() || second.filter(Declaration::custom).isPresent();
        }

        public boolean isReductionOf(Prepared normal) {
            ExtendedPotionMix a = shape, b = normal.shape;
            return a.input.get() == b.input.get() && a.output.get() == b.output.get()
                    && a.durable == b.durable && a.concentrated == b.concentrated && a.master == b.master
                    && a.reagent1Count <= b.reagent1Count && a.reagent2Count <= b.reagent2Count
                    && (a.reagent1Count < b.reagent1Count || a.reagent2Count < b.reagent2Count)
                    && first.equals(normal.first) && (a.reagent2Count == 0 || second.equals(normal.second));
        }

        public ExtendedPotionMix resolve() {
            try {
                return shape.withIngredients(first.map(Declaration::resolve), second.map(Declaration::resolve));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Cannot decode managed potion mix " + shape.registrationId +
                        "; custom ingredient serializers must be registered before reading recipes", e);
            }
        }
    }

    private static Potion requireRegisteredPotion(Potion potion, String role) {
        if (potion == null || potion == Potions.EMPTY || BuiltInRegistries.POTION.getResourceKey(potion).isEmpty()) {
            throw new IllegalArgumentException("Extended potion mix " + role + " must be a registered non-empty potion");
        }
        return potion;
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
