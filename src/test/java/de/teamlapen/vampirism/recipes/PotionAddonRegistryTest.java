package de.teamlapen.vampirism.recipes;

import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.IExtendedBrewingRecipeRegistry;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PotionAddonRegistryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void managedVariantIdsAndAtomicRejection() {
        var registry = new ExtendedBrewingRecipeRegistry();
        var id = new ResourceLocation("testaddon", "mix");
        var pair = new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD)
                .ingredient(() -> Ingredient.of(Items.PAPER), 4, 2).build();
        registry.addAddonMix(id, pair);
        assertEquals(2, registry.getPotionMixes().size());
        assertEquals(new ResourceLocation("testaddon", "mix/normal"), registry.getMixId(registry.getPotionMixes().get(0)).orElseThrow());
        assertEquals(new ResourceLocation("testaddon", "mix/efficient"), registry.getMixId(registry.getPotionMixes().get(1)).orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> registry.addAddonMix(id, pair));
        assertThrows(IllegalArgumentException.class, () -> registry.addAddonMix(new ResourceLocation("testaddon", "invalid"), new ExtendedPotionMix[]{pair[0],pair[0]}));
        assertThrows(IllegalArgumentException.class, () -> registry.addAddonMix(new ResourceLocation("testaddon", "empty"), new ExtendedPotionMix[0]));
        assertEquals(2, registry.getPotionMixes().size());
        registry.closeManagedRegistration();
        assertThrows(IllegalStateException.class, () -> registry.addAddonMix(new ResourceLocation("testaddon", "late"), pair));
        registry.addMix(pair[0]); // old public API after managed callback must still accept legacy declarations
        assertEquals(3, registry.getPotionMixes().size());
        assertTrue(registry.getMixId(registry.getPotionMixes().get(2)).isEmpty());
    }

    @Test void tagRefreshReplacesImmutableSnapshotsButRetainsLegacySupplierAndManagedIds() {
        var registry = new ExtendedBrewingRecipeRegistry();
        AtomicReference<Potion> input = new AtomicReference<>(), output = new AtomicReference<>();
        var tag = Ingredient.of(TagKey.create(Registries.ITEM, new ResourceLocation("testaddon", "tagged")));
        registry.addMix(new ExtendedPotionMix.Builder(input::get, output::get).ingredient(() -> tag).build());
        var pair = new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD)
                .ingredient(() -> tag, 2, 1).build();
        registry.addAddonMix(new ResourceLocation("testaddon", "stable"), pair);
        var before = registry.getPotionMixes();
        assertThrows(UnsupportedOperationException.class, before::clear);
        assertSame(tag,before.get(0).reagent1.orElseThrow());
        registry.refreshIngredients(); // should NOT invoke unresolved legacy potion suppliers
        var after = registry.getPotionMixes();
        assertNotSame(before,after);
        assertNotSame(before.get(0).reagent1.orElseThrow(),after.get(0).reagent1.orElseThrow());
        assertEquals(before.get(0).reagent1.orElseThrow().toJson(), after.get(0).reagent1.orElseThrow().toJson());
        assertEquals(before.get(1).getRegistrationId(), after.get(1).getRegistrationId());
        input.set(Potions.WATER); output.set(Potions.AWKWARD);
        assertSame(Potions.WATER,after.get(0).input.get());
        assertSame(Potions.AWKWARD,after.get(0).output.get());
    }

    @Test void malformedManagedIngredientsFailBeforePublication() {
        var registry = new ExtendedBrewingRecipeRegistry();
        var id = new ResourceLocation("testaddon", "invalid");
        assertThrows(IllegalArgumentException.class, () -> new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD).ingredient(() -> Ingredient.of(Items.PAPER), 0).build());
        assertThrows(IllegalArgumentException.class, () -> new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD).ingredient(() -> Ingredient.of(Items.PAPER), 2, 3).build());
        assertThrows(IllegalArgumentException.class, () -> registry.addAddonMix(id,new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD).ingredient(() -> Ingredient.EMPTY).build()));
        assertThrows(IllegalArgumentException.class, () -> registry.addAddonMix(id,new ExtendedPotionMix.Builder(() -> Potions.EMPTY, () -> Potions.AWKWARD).ingredient(() -> Ingredient.of(Items.PAPER)).build()));
        assertEquals(0, registry.getPotionMixes().size());
        var zeroExtra = new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD)
                .ingredient(() -> Ingredient.of(Items.PAPER), 2, 1).extraIngredient(() -> Ingredient.of(Items.DIAMOND), 1, 0).build();
        registry.addAddonMix(id, zeroExtra);
        assertTrue(registry.getPotionMixes().get(1).reagent2.isEmpty());
        assertEquals(0,registry.getPotionMixes().get(1).reagent2Count);
    }

    @Test void missingBloodItemNeverSilentlyBecomesAir() {
        // Plain Minecraft bootstrap deliberately does not install mod content.
        assertThrows(IllegalStateException.class, () -> new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> Potions.AWKWARD)
                .ingredient(() -> Ingredient.of(Items.PAPER)).blood().build());
    }
}
