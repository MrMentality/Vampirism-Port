package de.teamlapen.vampirism.client.compat.emi;

import de.teamlapen.vampirism.client.compat.viewer.*;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.core.ModMenus;
import dev.emi.emi.api.*;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.recipe.handler.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.emi.emi.api.render.EmiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import java.util.*;

import static de.teamlapen.vampirism.client.compat.viewer.RecipeView.Kind;

/** Discovered only through EMI's Fabric entrypoint. No client initialization dependency on EMI. */
public final class VampirismEmiPlugin implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        Map<Kind,EmiRecipeCategory> categories=new EnumMap<>(Kind.class);
        for(Kind kind:Kind.values()){
            EmiRecipeCategory category=new EmiRecipeCategory(kind.id(),EmiStack.of(kind.icon())){
                @Override public Component getName(){return kind.title();}
            };
            categories.put(kind,category);
            registry.addCategory(category);
            if(kind.hasWorkstation())registry.addWorkstation(category,EmiStack.of(kind.workstation()));
        }
        registry.setDefaultComparison(ModItems.OIL_BOTTLE,Comparison.compareData(s->RecipeCatalog.oilId(s.getItemStack())));
        for(ItemStack item:RecipeCatalog.oilVariants())registry.addEmiStack(EmiStack.of(item));
        for(RecipeView view:RecipeCatalog.collect(Minecraft.getInstance().level)) {
            if(RecipeCatalog.needsNativeRepairExample(view))registry.addRecipe(new Display(categories.get(view.kind()),view));
        }
        registry.addRecipeHandler(ModMenus.WEAPON_TABLE,new Filler<>(Kind.WEAPON));
        registry.addRecipeHandler(ModMenus.ALCHEMICAL_CAULDRON,new Filler<>(Kind.CAULDRON));
        EmiClickAreas.install();
    }

    private static EmiIngredient ingredient(RecipeView.Operand operand,Kind kind){
        if(operand.fluid()!=null)return EmiStack.of(operand.fluid(),operand.droplets());
        if(operand.isEmpty())return EmiStack.EMPTY;
        var stacks=operand.alternatives().stream().map(s->{
            EmiStack stack=EmiStack.of(s);
            if(kind==Kind.OIL && s.is(ModItems.OIL_BOTTLE)) stack.comparison(Comparison.compareData(e->RecipeCatalog.oilId(e.getItemStack())));
            else if(kind==Kind.OIL && !RecipeCatalog.appliedOilId(s).isEmpty()) stack.comparison(Comparison.compareData(e->RecipeCatalog.appliedOilId(e.getItemStack())));
            else if(operand.exactNbt())stack.comparison(Comparison.compareNbt());
            return stack;
        }).toList();
        return EmiIngredient.of(stacks,stacks.get(0).getAmount());
    }

    static final class Display implements EmiRecipe {
        final EmiRecipeCategory category; final RecipeView view;
        final List<EmiIngredient> input,output;
        Display(EmiRecipeCategory category,RecipeView view){
            this.category=category;this.view=view;
            input=view.inputs().stream().map(o->ingredient(o,view.kind())).toList();
            output=view.outputs().stream().map(o->ingredient(o,view.kind())).toList();
        }
        @Override public EmiRecipeCategory getCategory(){return category;}
        @Override public ResourceLocation getId(){return view.id();}
        @Override public List<EmiIngredient> getInputs(){return input;}
        @Override public List<EmiStack> getOutputs(){return output.stream().flatMap(i->i.getEmiStacks().stream()).toList();}
        @Override public int getDisplayWidth(){return view.width();}
        @Override public int getDisplayHeight(){return view.height();}
        @Override public boolean supportsRecipeTree(){return view.recipeTree();}
        @Override public boolean hideCraftable(){return !view.recipeTree();}
        @Override public Recipe<?> getBackingRecipe(){return view.backing();}
        @Override public void addWidgets(WidgetHolder widgets){
            int cols=view.columns(),mid=Math.max(2,view.baseHeight()/2-9);
            for(int i=0;i<input.size();i++)widgets.addSlot(input.get(i),2+(i%cols)*18,2+i/cols*18);
            if(!output.isEmpty()) {
                widgets.addTexture(EmiTexture.EMPTY_ARROW,92,mid);
                for(int i=0;i<output.size();i++)widgets.addSlot(output.get(i),125,mid+i*19).recipeContext(this);
            }
            var font=Minecraft.getInstance().font;
            int y=view.baseHeight()+2;
            for(int i=0;i<Math.min(4,view.details().size());i++){
                Component line=view.details().get(i);
                widgets.addText(Component.literal(font.plainSubstrByWidth(line.getString(),view.width()-4)),2,y,0x444444,false);
                widgets.addTooltipText(List.of(line),2,y,view.width()-4,10);
                y+=11;
            }
            if(view.details().size()>4){
                widgets.addText(Component.translatable("viewer.vampirism.more"),2,y,0x444444,false);
                widgets.addTooltipText(view.details(),2,y,view.width()-4,10);
            }
        }
    }

    /** Native handler uses viewer/library click/packet transport, with no custom network channel. */
    private static final class Filler<T extends AbstractContainerMenu> implements StandardRecipeHandler<T>{
        final Kind primary;
        Filler(Kind primary){this.primary=primary;}
        @Override public boolean supportsRecipe(EmiRecipe recipe){
            return recipe instanceof Display d&&d.view.transfer()&&(d.view.kind()==primary||primary==Kind.CAULDRON&&d.view.kind()==Kind.FUEL);
        }
        @Override public List<Slot> getInputSources(T menu){
            // Only player inventory. Fuel transfer must never pull cauldron ingredients.
            return TransferPolicy.inventoryIndices(primary).stream().map(menu::getSlot).toList();
        }
        @Override public List<Slot> getCraftingSlots(T menu){return TransferPolicy.inputIndices(primary).stream().map(menu::getSlot).toList();}
        @Override public List<Slot> getCraftingSlots(EmiRecipe recipe,T menu){
            return recipe instanceof Display d?TransferPolicy.inputIndices(d.view.kind()).stream().map(menu::getSlot).toList():List.of();
        }
        @Override public boolean canCraft(EmiRecipe recipe,EmiCraftContext<T> context){
            return supportsRecipe(recipe)&&TransferPolicy.mayFill(((Display)recipe).view,context.getScreenHandler(),Minecraft.getInstance().player)
                    && StandardRecipeHandler.super.canCraft(recipe,context);
        }
        @Override public boolean craft(EmiRecipe recipe,EmiCraftContext<T> context){
            if(!canCraft(recipe,context))return false;
            // Do not automatically extract output or start processing. Actual crafting is server-authoritative.
            var fillOnly=new EmiCraftContext<>(context.getScreen(),context.getInventory(),context.getType(),EmiCraftContext.Destination.NONE,context.getAmount());
            // EMI's client fallback clears getCraftingSlots(menu) (without the recipe).
            // Specialize the handler per invocation: fuel only clears slot 3, not slots 0/1.
            return new Filler<T>(((Display)recipe).view.kind()).fillDirect(recipe,fillOnly);
        }
        private boolean fillDirect(EmiRecipe recipe,EmiCraftContext<T> context){
            return StandardRecipeHandler.super.craft(recipe,context);
        }
    }
}
