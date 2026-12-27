package de.teamlapen.vampirism.modcompat.guide.pages;

import de.teamlapen.vampirism.modcompat.guide.GuideBookRenderUtil;
import de.maxanier.guideapi.api.impl.Book;
import de.maxanier.guideapi.api.impl.Page;
import de.maxanier.guideapi.api.impl.abstraction.CategoryAbstract;
import de.maxanier.guideapi.api.impl.abstraction.EntryAbstract;
import de.maxanier.guideapi.api.util.GuiHelper;
import de.maxanier.guideapi.api.util.PageHelper;
import de.maxanier.guideapi.gui.BaseScreen;
import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import net.minecraft.client.gui.Font;
import net.fabricmc.fabric.api.recipe.v1.ingredient.FabricIngredient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.crafting.Ingredient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;


public class PagePotionTableMix extends Page {
    private final static Logger LOGGER = LogManager.getLogger();
    private final Component description;
    private final ExtendedPotionMix @NotNull [] recipes;
    private long lastCycle = -1L;
    private ItemStack input = ItemStack.EMPTY;
    private ItemStack output = ItemStack.EMPTY;
    private ItemStack in1 = ItemStack.EMPTY;
    private ItemStack in2 = ItemStack.EMPTY;
    private boolean available;
    private int recipeCycle;
    private int currentIngredient1Index;
    @NotNull
    private ItemStack @NotNull [] ingredients1 = new ItemStack[0];
    private int currentIngredient2Index;
    @NotNull
    private ItemStack @NotNull [] ingredients2 = new ItemStack[0];

    public PagePotionTableMix(Component description, ExtendedPotionMix @NotNull ... recipes) {
        this.description = description;
        this.recipes = recipes.clone();
        // Do not dissolve item tags during book construction, before world/tag sync.
    }

    public PagePotionTableMix(Component description, @NotNull List<ExtendedPotionMix> recipes) {
        this(description, recipes.toArray(new ExtendedPotionMix[0]));
    }

    @Override
        public void draw(@NotNull GuiGraphics guiGraphics, RegistryAccess registryAccess, Book book, CategoryAbstract category, EntryAbstract entry, int guiLeft, int guiTop, int mouseX, int mouseY, @NotNull BaseScreen guiBase, Font font) {
        //Update cycle
        long time = guiBase.getMinecraft().level != null ? guiBase.getMinecraft().level.getGameTime() : 0L;
        if (this.lastCycle < 0L || time < this.lastCycle) {
            selectAvailable(0);
            this.lastCycle = time;
        } else if (this.lastCycle <= time - 60L) {
            this.cycle();
            this.lastCycle = time;
        }


        int xStart = guiLeft + guiBase.xSize / 2 - 44;
        int yStart = guiTop + 20;
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 7, yStart + 55);
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 28, yStart + 55);
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 49, yStart + 55);
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 29, yStart + 4);
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 4, yStart + 12);
        GuideBookRenderUtil.drawSlot(guiGraphics, xStart + 71, yStart + 29);

        List<Component> tooltip = null;
        int x = xStart + 7;
        int y = yStart + 55;
        GuiHelper.drawItemStack(guiGraphics, input, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(input);
        x += 21;
        GuiHelper.drawItemStack(guiGraphics, input, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(input);
        x += 21;
        GuiHelper.drawItemStack(guiGraphics, input, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(input);
        x = xStart + 29;
        y = yStart + 4;
        GuiHelper.drawItemStack(guiGraphics, in1, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(in1);
        x = xStart + 4;
        y = yStart + 12;
        GuiHelper.drawItemStack(guiGraphics, in2, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(in2);
        x = xStart + 71;
        y = yStart + 29;
        GuiHelper.drawItemStack(guiGraphics, output, x, y);
        if (GuiHelper.isMouseBetween(mouseX, mouseY, x, y, 15, 15)) tooltip = GuiHelper.getTooltip(output);
        PageHelper.drawFormattedText(guiGraphics, guiLeft + 43, yStart + 80, guiBase, description);

        if (tooltip != null) {
            guiGraphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }

    }

    private void cycle() {
        if (!available) {
            selectAvailable(recipeCycle);
            return;
        }
        // Re-evaluate the current declaration against current item tags; a previously
        // valid tag may have been changed by a datapack reload.
        if (!deriveItemStacks(recipes[recipeCycle])) {
            selectAvailable(recipeCycle + 1);
            return;
        }
        currentIngredient1Index = Math.min(currentIngredient1Index, ingredients1.length - 1);
        currentIngredient2Index = Math.min(currentIngredient2Index, ingredients2.length - 1);
        if (++currentIngredient2Index >= ingredients2.length) {
            currentIngredient2Index = 0;
            if (++currentIngredient1Index >= ingredients1.length) {
                selectAvailable(recipeCycle + 1);
                return;
            }
        }
        in1 = ingredients1[currentIngredient1Index];
        in2 = ingredients2[currentIngredient2Index];
    }

    private void selectAvailable(int start) {
        for (int i = 0; i < recipes.length; i++) {
            int index = Math.floorMod(start + i, recipes.length);
            if (deriveItemStacks(recipes[index])) {
                recipeCycle = index;
                currentIngredient1Index = currentIngredient2Index = 0;
                in1 = ingredients1[0];
                in2 = ingredients2[0];
                available = true;
                return;
            }
        }
        // An empty positive-count ingredient is not a free recipe. Leave the slots empty.
        available = false;
        input = output = in1 = in2 = ItemStack.EMPTY;
    }

    private boolean deriveItemStacks(@NotNull ExtendedPotionMix recipe) {
        boolean managed = recipe.getRegistrationId().isPresent();
        ItemStack[] first = displayIngredient(recipe.reagent1, recipe.reagent1Count, managed);
        ItemStack[] second = displayIngredient(recipe.reagent2, recipe.reagent2Count, managed);
        if (first.length == 0 || second.length == 0) return false;
        input = PotionUtils.setPotion(new ItemStack(Items.POTION), recipe.input.get());
        output = PotionUtils.setPotion(new ItemStack(Items.POTION), recipe.output.get());
        ingredients1 = first;
        ingredients2 = second;
        return true;
    }

    private static ItemStack[] displayIngredient(java.util.Optional<Ingredient> ingredient, int count, boolean managed) {
        if (count == 0) return new ItemStack[]{ItemStack.EMPTY};
        // Use a private declaration copy; avoid populating the server registry's cached tag expansion.
        return ingredient.map(value -> !managed && (Object) value instanceof FabricIngredient custom && custom.getCustomIngredient() != null
                ? value : Ingredient.fromJson(value.toJson())).stream()
                .flatMap(value -> Arrays.stream(value.getItems())).map(ItemStack::copy)
                .peek(stack -> stack.setCount(count)).filter(stack -> !stack.isEmpty()).toArray(ItemStack[]::new);
    }

}
