package de.teamlapen.vampirism.client.compat.viewer;

import de.teamlapen.vampirism.core.ModBlocks;
import de.teamlapen.vampirism.core.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import java.util.List;

/** A client presentation of a recipe, not a recipe registered with the game. */
public record RecipeView(ResourceLocation id, Kind kind, List<Operand> inputs, List<Operand> outputs,
                         List<Component> details, Recipe<?> backing, boolean shaped, boolean transfer) {
    public RecipeView {
        inputs = List.copyOf(inputs); outputs = List.copyOf(outputs); details = List.copyOf(details);
    }
    public enum Kind {
        WEAPON("hunter_weapon"), CAULDRON("alchemical_cauldron"), TASK("task"), BLESSING("blessing"),
        POTION("potion"), ALCHEMY("alchemy_table"), OIL("oil_crafting"), HOLY("holy_water_brewing"),
        REPAIR("repair_reference"), FUEL("cauldron_fuel"), SIEVE("blood_sieve");
        public final String path;
        Kind(String path) { this.path = path; }
        public ResourceLocation id() { return new ResourceLocation("vampirism", path); }
        public Component title() { return Component.translatable("viewer.vampirism.category." + path); }
        public ItemStack icon() {
            return new ItemStack(switch (this) {
                case WEAPON -> ModBlocks.WEAPON_TABLE.asItem();
                case CAULDRON, FUEL -> ModBlocks.ALCHEMICAL_CAULDRON.asItem();
                case TASK -> ModItems.VAMPIRE_FANG;
                case BLESSING -> ModBlocks.ALTAR_CLEANSING.asItem();
                case POTION -> ModBlocks.POTION_TABLE.asItem();
                case ALCHEMY -> ModBlocks.ALCHEMY_TABLE.asItem();
                case OIL -> ModItems.OIL_BOTTLE;
                case HOLY -> Items.BREWING_STAND;
                case REPAIR -> Items.ANVIL;
                case SIEVE -> ModBlocks.BLOOD_SIEVE.asItem();
            });
        }
        public boolean hasWorkstation() { return this != TASK; }
        public ItemStack workstation(){ return this == OIL ? new ItemStack(Items.CRAFTING_TABLE) : icon(); }
    }

    /** Alternatives represent a single logical operand (never multiple simultaneous outputs). */
    public record Operand(List<ItemStack> alternatives, Fluid fluid, long droplets, boolean exactNbt) {
        public Operand {
            alternatives = alternatives.stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
            if (fluid != null && droplets <= 0) throw new IllegalArgumentException("Invalid fluid quantity");
        }
        @Override public List<ItemStack> alternatives() { return alternatives.stream().map(ItemStack::copy).toList(); }
        public static Operand items(List<ItemStack> items, boolean exact) { return new Operand(items, null, 0, exact); }
        public static Operand item(ItemStack item, boolean exact) { return items(List.of(item), exact); }
        public static Operand fluid(Fluid fluid, long droplets) { return new Operand(List.of(), fluid, droplets, false); }
        public static Operand empty() { return items(List.of(), false); }
        public boolean isEmpty() { return fluid == null && alternatives.isEmpty(); }
    }

    public int columns() { return kind == Kind.WEAPON ? 4 : Math.max(1, inputs.size()); }
    public int rows() { return Math.max(1, (inputs.size() + columns() - 1) / columns()); }
    public int baseHeight() { return Math.max(30, rows() * 18 + 4); }
    public int width() { return 158; }
    public int height() {
        // Keep summaries concise; complete translated detail text is also supplied as hover tooltip.
        return baseHeight() + Math.min(details.size(), 4) * 11 + (details.size() > 4 ? 11 : 0) + 4;
    }
    public boolean recipeTree() {
        // Conditional/parallel/illustrative operations must not turn into free craft-tree outputs.
        return kind == Kind.HOLY;
    }
}
