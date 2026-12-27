package de.teamlapen.vampirism.recipes;

import de.teamlapen.vampirism.api.VampirismAPI;
import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.PotionAddon;
import de.teamlapen.vampirism.api.items.PotionRegistration;
import de.teamlapen.vampirism.effects.VampirismPotion;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Owns the sole common registration phase for Potion API addons. */
public final class PotionAddonRegistry {
    private static boolean initialized;

    private PotionAddonRegistry() {}

    public static void registerEntrypoints() {
        if (initialized) throw new IllegalStateException("Potion API registration already ran");
        initialized = true;
        if (!(VampirismAPI.extendedBrewingRecipeRegistry() instanceof ExtendedBrewingRecipeRegistry registry)) {
            throw new IllegalStateException("Vampirism potion recipe registry is not initialized");
        }
        List<EntrypointContainer<PotionAddon>> addons = new ArrayList<>(FabricLoader.getInstance()
                .getEntrypointContainers(PotionAddon.ENTRYPOINT, PotionAddon.class));
        // Same mod's explicitly declared entrypoint order is retained by the stable sort.
        addons.sort(Comparator.comparing(addon -> addon.getProvider().getMetadata().getId()));
        for (EntrypointContainer<PotionAddon> addon : addons) {
            String modId = addon.getProvider().getMetadata().getId();
            Registration registration = new Registration(modId, registry);
            try {
                addon.getEntrypoint().registerPotions(registration);
            } catch (RuntimeException error) {
                // Abort initialization. Vanilla registries cannot safely roll back a partially failed addon.
                throw new IllegalStateException("Potion API registration failed for addon " + modId, error);
            } finally {
                registration.close();
            }
        }
        registry.closeManagedRegistration();
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> registry.refreshIngredients());
    }

    private static final class Registration implements PotionRegistration {
        private final String owner;
        private final ExtendedBrewingRecipeRegistry recipes;
        private final Thread thread = Thread.currentThread();
        private boolean open = true;

        private Registration(String owner, ExtendedBrewingRecipeRegistry recipes) {
            this.owner = owner;
            this.recipes = recipes;
        }

        @Override public String modId() { return owner; }

        private void requireOpen(ResourceLocation id) {
            if (Thread.currentThread() != thread || !open) {
                throw new IllegalStateException("Potion registration handle is closed or used from another thread: " + owner);
            }
            Objects.requireNonNull(id);
            if (!owner.equals(id.getNamespace())) throw new IllegalArgumentException("Addon " + owner + " cannot register " + id);
        }

        private void close() { open = false; }

        @Override
        public <T extends MobEffect> T registerEffect(ResourceLocation id, T effect) {
            requireOpen(id);
            Objects.requireNonNull(effect);
            checkAvailable(BuiltInRegistries.MOB_EFFECT, id, effect);
            return Registry.register(BuiltInRegistries.MOB_EFFECT, id, effect);
        }

        @Override
        public <T extends Potion> T registerPotion(ResourceLocation id, T potion) {
            requireOpen(id);
            Objects.requireNonNull(potion);
            checkAvailable(BuiltInRegistries.POTION, id, potion);
            for (MobEffectInstance effect : potion.getEffects()) {
                if (BuiltInRegistries.MOB_EFFECT.getResourceKey(effect.getEffect()).isEmpty()) {
                    throw new IllegalArgumentException("Potion contains an unregistered effect: " + id);
                }
            }
            return Registry.register(BuiltInRegistries.POTION, id, potion);
        }

        @Override
        public Potion registerPotion(ResourceLocation id, @Nullable String baseName, MobEffectInstance... effects) {
            requireOpen(id);
            return registerPotion(id, new Potion(baseName, effects));
        }

        @Override
        public Potion registerHunterPotion(ResourceLocation id, @Nullable String baseName, MobEffectInstance... effects) {
            requireOpen(id);
            return registerPotion(id, new VampirismPotion.HunterPotion(baseName, effects));
        }

        @Override
        public void addMix(ResourceLocation id, ExtendedPotionMix... mixes) {
            requireOpen(id);
            recipes.addAddonMix(id, mixes);
        }

        private static <T> void checkAvailable(Registry<T> registry, ResourceLocation id, T value) {
            if (registry.containsKey(id) || registry.getResourceKey(value).isPresent()) {
                throw new IllegalArgumentException("Potion API ID or value already registered: " + id);
            }
        }
    }
}
