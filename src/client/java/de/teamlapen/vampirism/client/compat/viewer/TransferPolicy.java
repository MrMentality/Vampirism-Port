package de.teamlapen.vampirism.client.compat.viewer;

import de.teamlapen.vampirism.api.items.IWeaponTableRecipe;
import de.teamlapen.vampirism.core.VampirismComponentKeys;
import de.teamlapen.vampirism.entity.player.hunter.skills.HunterSkills;
import de.teamlapen.vampirism.inventory.*;
import de.teamlapen.vampirism.recipes.AlchemicalCauldronRecipe;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import java.util.List;
import java.util.stream.IntStream;

/** Shared, fail-closed eligibility and slot mapping. Viewer transfer fills inputs only. */
public final class TransferPolicy {
    private TransferPolicy() {}
    public static List<Integer> inputIndices(RecipeView.Kind kind) {
        return switch(kind) {
            case WEAPON -> IntStream.rangeClosed(1,16).boxed().toList();
            case CAULDRON -> List.of(0,1);
            case FUEL -> List.of(3);
            default -> List.of();
        };
    }
    public static List<Integer> inventoryIndices(RecipeView.Kind kind) {
        int start=kind==RecipeView.Kind.WEAPON?17:4;
        return inputIndices(kind).isEmpty()?List.of():IntStream.range(start,start+36).boxed().toList();
    }
    public static boolean mayFill(RecipeView view,AbstractContainerMenu menu,LocalPlayer player) {
        if(player==null||player.containerMenu!=menu||!menu.stillValid(player)||!view.transfer()
                ||!WeaponTableRecipeBookPolicy.isHunterFactionPlayer(player))return false;
        if(view.inputs().size()!=inputIndices(view.kind()).size() || !menu.getCarried().isEmpty())return false;
        // The viewers' transfer helpers may clear target slots. Start only from empty targets
        // so neither existing machine ingredients nor the cursor can be displaced.
        for(int i:inputIndices(view.kind()))if(i>=menu.slots.size()||menu.getSlot(i).hasItem())return false;
        if(view.kind()==RecipeView.Kind.WEAPON && menu.getSlot(0).hasItem())return false;
        if(view.kind()==RecipeView.Kind.CAULDRON && menu.getSlot(2).hasItem()){
            var existing=menu.getSlot(2).getItem();
            var results=view.outputs().get(0).alternatives();
            if(results.size()!=1||!net.minecraft.world.item.ItemStack.isSameItemSameTags(existing,results.get(0))
                    || (long)existing.getCount()+results.get(0).getCount()>existing.getMaxStackSize())return false;
        }
        if(view.backing()!=null && player.level().getRecipeManager().byKey(view.backing().getId()).orElse(null)!=view.backing())return false;
        return VampirismComponentKeys.HUNTER_PLAYER.maybeGet(player).map(hunter->{
            if(view.kind()==RecipeView.Kind.WEAPON && menu instanceof WeaponTableMenu wt && view.backing() instanceof IWeaponTableRecipe recipe){
                if(hunter.getLevel()<recipe.getRequiredLevel()||wt.getAvailableLavaUnits()<recipe.getRequiredLavaUnits()
                        ||!player.getRecipeBook().contains(recipe))return false;
                for(var skill:recipe.getRequiredSkills())if(!hunter.getSkillHandler().isSkillEnabled(skill))return false;
                return true;
            }
            if(menu instanceof AlchemicalCauldronMenu cauldron&&hunter.getSkillHandler().isSkillEnabled(HunterSkills.BASIC_ALCHEMY)){
                if(view.kind()==RecipeView.Kind.FUEL)return view.inputs().get(0).alternatives().stream().allMatch(cauldron::isFuel);
                if(view.backing() instanceof AlchemicalCauldronRecipe recipe)return recipe.canBeCooked(hunter.getLevel(),hunter.getSkillHandler());
            }
            return false;
        }).orElse(false);
    }
}
