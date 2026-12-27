package de.teamlapen.vampirism.api.items;

/**
 * Common-side Fabric addon entrypoint. Called once after Vampirism's own potion,
 * effect and item registration, before vanilla registries freeze.
 */
@FunctionalInterface
public interface PotionAddon {
    String ENTRYPOINT = "vampirism_port:potion_api";

    /** Register addon content here, not in an arbitrarily ordered main entrypoint. */
    void registerPotions(PotionRegistration registration);
}
