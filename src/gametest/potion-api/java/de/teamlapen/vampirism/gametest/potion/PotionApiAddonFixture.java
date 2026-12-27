package de.teamlapen.vampirism.gametest.potion;

import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import de.teamlapen.vampirism.api.items.PotionAddon;
import de.teamlapen.vampirism.api.items.PotionRegistration;
import net.fabricmc.fabric.api.recipe.v1.ingredient.DefaultCustomIngredients;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;

/** A separately loaded Fabric addon; uses only the public managed potion registration API. */
public final class PotionApiAddonFixture implements PotionAddon {
    public static final String MOD_ID = "vampirism_port_potion_api_test";
    public static MobEffect EFFECT;
    public static Potion NORMAL;
    public static Potion HUNTER;
    public static PotionRegistration closedHandle;
    public static Ingredient customIngredient;
    public static int rejected;
    public static int invocations;

    public static ResourceLocation id(String path) { return new ResourceLocation(MOD_ID, path); }

    @Override public void registerPotions(PotionRegistration registration) {
        invocations++;
        closedHandle = registration;
        if (!MOD_ID.equals(registration.modId())) throw new AssertionError("Wrong addon provider scope");
        EFFECT = registration.registerEffect(id("probe_effect"), new ProbeEffect());
        NORMAL = registration.registerPotion(id("normal_potion"), null, new MobEffectInstance(EFFECT, 600));
        HUNTER = registration.registerHunterPotion(id("hunter_potion"), null, new MobEffectInstance(EFFECT, 800, 1));

        // The supplier can be resolved before item tags load; the managed declaration
        // must remain a tag, not freeze the pre-tag matching-stack cache.
        Ingredient tagged = Ingredient.of(TagKey.create(Registries.ITEM, id("brew_reagents")));
        tagged.getItems();
        ExtendedPotionMix[] pair = new ExtendedPotionMix.Builder(() -> Potions.AWKWARD, () -> HUNTER)
                .ingredient(() -> tagged, 4, 2).blood().durable().build();
        registration.addMix(id("hunter_mix"), pair);
        registration.addMix(id("normal_mix"), new ExtendedPotionMix.Builder(() -> Potions.WATER, () -> NORMAL)
                .ingredient(() -> Ingredient.of(Items.DRAGON_BREATH), 2).build());

        CompoundTag tag = new CompoundTag();
        tag.putString("potion_api_probe", "required");
        Ingredient nestedTag = Ingredient.of(TagKey.create(Registries.ITEM, id("custom_reagents")));
        nestedTag.getItems();
        customIngredient = DefaultCustomIngredients.nbt(nestedTag, tag, false);
        customIngredient.getItems();
        registration.addMix(id("custom_mix"), new ExtendedPotionMix.Builder(() -> Potions.THICK, () -> NORMAL)
                .ingredient(() -> customIngredient).extraIngredient(() -> Ingredient.of(Items.DRAGON_BREATH)).build());

        rejected += rejects(() -> registration.addMix(id("hunter_mix"), pair));
        rejected += rejects(() -> registration.addMix(new ResourceLocation("vampirism", "foreign_mix"), pair));
        rejected += rejects(() -> registration.registerEffect(id("probe_effect"), EFFECT));
        rejected += rejects(() -> registration.registerPotion(id("normal_potion"), NORMAL));
        rejected += rejects(() -> registration.addMix(id("empty"), new ExtendedPotionMix[0]));
        rejected += rejects(() -> registration.addMix(id("wrong_count"), new ExtendedPotionMix.Builder(() -> Potions.AWKWARD, () -> HUNTER)
                .ingredient(() -> Ingredient.of(Items.LAPIS_LAZULI), 1, 2).build()));
        rejected += rejects(() -> registration.addMix(id("empty_ingredient"), new ExtendedPotionMix.Builder(() -> Potions.AWKWARD, () -> HUNTER)
                .ingredient(() -> Ingredient.EMPTY).build()));
        rejected += rejects(() -> registration.addMix(id("unregistered_potion"), new ExtendedPotionMix.Builder(() -> Potions.AWKWARD, () -> new Potion())
                .ingredient(() -> Ingredient.of(Items.PAPER)).build()));
    }

    public static int rejects(Runnable attempt) {
        try { attempt.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) { return 1; }
        throw new AssertionError("Invalid addon declaration unexpectedly accepted");
    }

    public static ItemStack markedPaper() {
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.getOrCreateTag().putString("potion_api_probe", "required");
        return stack;
    }

    private static final class ProbeEffect extends MobEffect {
        ProbeEffect() { super(MobEffectCategory.BENEFICIAL, 0x1166CC); }
    }
}
