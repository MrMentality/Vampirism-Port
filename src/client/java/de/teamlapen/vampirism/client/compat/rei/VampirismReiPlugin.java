package de.teamlapen.vampirism.client.compat.rei;

import de.teamlapen.vampirism.client.compat.viewer.*;
import de.teamlapen.vampirism.client.gui.screens.*;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.inventory.*;
import dev.architectury.fluid.FluidStack;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.ClientHelper;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.*;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.*;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import me.shedaniel.rei.api.client.registry.transfer.*;
import me.shedaniel.rei.api.client.registry.transfer.simple.SimpleTransferHandler;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.common.transfer.info.stack.SlotAccessor;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.*;

import static de.teamlapen.vampirism.client.compat.viewer.RecipeView.Kind;

/** Native optional REI client entrypoint; no server or common dependency on REI. */
public final class VampirismReiPlugin implements REIClientPlugin {
    private static CategoryIdentifier<ViewDisplay> id(Kind kind){return CategoryIdentifier.of(kind.id());}
    @Override public void registerCategories(CategoryRegistry registry){
        for(Kind kind:Kind.values()){
            registry.add(new ViewCategory(kind));
            if(kind.hasWorkstation())registry.addWorkstations(id(kind),EntryStacks.of(kind.workstation()));
        }
    }
    @Override public void registerDisplays(DisplayRegistry registry){
        for(RecipeView view:RecipeCatalog.collect(Minecraft.getInstance().level)) {
            if(RecipeCatalog.needsNativeRepairExample(view))registry.add(new ViewDisplay(view));
        }
    }
    @Override public void registerEntries(EntryRegistry registry){
        for(ItemStack item:RecipeCatalog.oilVariants())registry.addEntry(EntryStacks.of(item));
    }
    @Override public void registerItemComparators(ItemComparatorRegistry registry){
        registry.register((context,stack)->RecipeCatalog.oilId(stack).hashCode(),ModItems.OIL_BOTTLE);
    }
    @Override public void registerScreens(ScreenRegistry registry){
        if(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jei"))return;
        registry.registerContainerClickArea(new Rectangle(80,34,20,15),AlchemicalCauldronScreen.class,id(Kind.CAULDRON));
        registry.registerContainerClickArea(screen -> screen.viewerAreaVisible() ? new Rectangle(114,46,20,15) : new Rectangle(0,0,0,0),WeaponTableScreen.class,id(Kind.WEAPON));
        registry.registerContainerClickArea(new Rectangle(145,17,9,28),PotionTableScreen.class,id(Kind.POTION));
        registry.registerContainerClickArea(new Rectangle(73,57,28,8),AlchemyTableScreen.class,id(Kind.ALCHEMY));
        registry.registerContainerClickArea(new Rectangle(104,36,32,32),AlchemyTableScreen.class,id(Kind.ALCHEMY));
    }
    @Override public void registerTransferHandlers(TransferHandlerRegistry registry){
        registry.register(new SafeHandler());
    }
    private static EntryIngredient entry(RecipeView.Operand operand){
        if(operand.fluid()!=null)return EntryIngredients.of(FluidStack.create(operand.fluid(),operand.droplets()));
        return EntryIngredients.ofItemStacks(operand.alternatives());
    }
    static final class ViewDisplay extends BasicDisplay{
        final RecipeView view;
        ViewDisplay(RecipeView view){
            super(view.inputs().stream().map(VampirismReiPlugin::entry).toList(),view.outputs().stream().map(VampirismReiPlugin::entry).toList(),Optional.of(view.id()));
            this.view=view;
        }
        @Override public CategoryIdentifier<?> getCategoryIdentifier(){return id(view.kind());}
    }
    private record ViewCategory(Kind kind) implements DisplayCategory<ViewDisplay>{
        @Override public CategoryIdentifier<? extends ViewDisplay> getCategoryIdentifier(){return id(kind);}
        @Override public Component getTitle(){return kind.title();}
        @Override public Renderer getIcon(){return EntryStacks.of(kind.icon());}
        @Override public int getDisplayWidth(ViewDisplay d){return d.view.width()+8;}
        @Override public int getDisplayHeight(){return kind==Kind.WEAPON?138:90;}
        @Override public List<Widget> setupDisplay(ViewDisplay display,Rectangle bounds){
            var widgets=new ArrayList<Widget>();
            widgets.add(Widgets.createRecipeBase(bounds));
            int left=bounds.x+5, top=bounds.y+4;
            RecipeView view=display.view;
            int mid=Math.max(2,view.baseHeight()/2-9),cols=view.columns();
            for(int i=0;i<display.getInputEntries().size();i++)widgets.add(Widgets.createSlot(new Point(left+2+(i%cols)*18,top+2+i/cols*18))
                    .entries(display.getInputEntries().get(i)).markInput());
            if(!display.getOutputEntries().isEmpty()){
                widgets.add(Widgets.createArrow(new Point(left+92,top+mid)));
                for(int i=0;i<display.getOutputEntries().size();i++)widgets.add(Widgets.createSlot(new Point(left+125,top+mid+i*19))
                        .entries(display.getOutputEntries().get(i)).markOutput());
            }
            int y=top+view.baseHeight()+2;
            var font=Minecraft.getInstance().font;
            for(int i=0;i<Math.min(4,view.details().size());i++){
                Component line=view.details().get(i);
                widgets.add(Widgets.createLabel(new Point(left+2,y),Component.literal(font.plainSubstrByWidth(line.getString(),view.width()-4)))
                        .leftAligned().noShadow().color(0x444444,0xdddddd).tooltip(line));
                y+=11;
            }
            if(view.details().size()>4)widgets.add(Widgets.createLabel(new Point(left+2,y),Component.translatable("viewer.vampirism.more"))
                    .leftAligned().noShadow().color(0x444444,0xdddddd).tooltip(view.details().toArray(Component[]::new)));
            return widgets;
        }
    }

    private static final class SafeHandler implements SimpleTransferHandler {
        @Override public ApplicabilityResult checkApplicable(Context context){
            if(!(context.getDisplay() instanceof ViewDisplay d))return ApplicabilityResult.createNotApplicable();
            return switch(d.view.kind()){
                case WEAPON -> context.getMenu() instanceof WeaponTableMenu?ApplicabilityResult.createApplicable():ApplicabilityResult.createNotApplicable();
                case CAULDRON,FUEL -> context.getMenu() instanceof AlchemicalCauldronMenu?ApplicabilityResult.createApplicable():ApplicabilityResult.createNotApplicable();
                default -> ApplicabilityResult.createNotApplicable();
            };
        }
        @Override public Result handle(Context context){
            if(!(context.getDisplay() instanceof ViewDisplay d))return Result.createNotApplicable();
            if(!d.view.transfer()||!TransferPolicy.mayFill(d.view,context.getMenu(),context.getMinecraft().player))
                return Result.createFailed(Component.translatable("viewer.vampirism.transfer_unavailable")).blocksFurtherHandling();
            if(!ClientHelper.getInstance().canUseMovePackets())
                return Result.createFailed(Component.translatable("viewer.vampirism.rei_server_missing")).blocksFurtherHandling();
            return SimpleTransferHandler.super.handle(context);
        }
        @Override public Iterable<SlotAccessor> getInputSlots(Context context){
            return context.getDisplay() instanceof ViewDisplay d?TransferPolicy.inputIndices(d.view.kind()).stream().map(i->SlotAccessor.fromSlot(context.getMenu().getSlot(i))).toList():List.of();
        }
        @Override public Iterable<SlotAccessor> getInventorySlots(Context context){
            return context.getDisplay() instanceof ViewDisplay d?TransferPolicy.inventoryIndices(d.view.kind()).stream().map(i->SlotAccessor.fromSlot(context.getMenu().getSlot(i))).toList():List.of();
        }
    }
}
