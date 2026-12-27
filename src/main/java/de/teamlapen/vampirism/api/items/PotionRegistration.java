package de.teamlapen.vampirism.api.items;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;
import org.jetbrains.annotations.Nullable;

/**
 * A scoped initialization handle for an addon. Register only its own namespace.
 * The handle expires when the entrypoint returns; do not retain it or use another thread.
 * Both sides must have the same addon content, as with ordinary Minecraft registries.
 */
public interface PotionRegistration {
    String modId();

    <T extends MobEffect> T registerEffect(ResourceLocation id, T effect);

    <T extends Potion> T registerPotion(ResourceLocation id, T potion);

    /** Register an ordinary, non-faction-specific potion. */
    Potion registerPotion(ResourceLocation id, @Nullable String baseName, MobEffectInstance... effects);

    /** Register a potion with the existing hunter-potion consumption/brewing rules. */
    Potion registerHunterPotion(ResourceLocation id, @Nullable String baseName, MobEffectInstance... effects);

    /**
     * Register one normal recipe, optionally with its efficient reduction, in the Vampirism Potion Table.
     * The logical ID is unique; each variant has an ID ending in /normal or /efficient.
     */
    void addMix(ResourceLocation id, ExtendedPotionMix... mixes);
}
