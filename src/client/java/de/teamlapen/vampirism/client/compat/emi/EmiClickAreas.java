package de.teamlapen.vampirism.client.compat.emi;

import de.teamlapen.vampirism.client.compat.viewer.RecipeAreaScreen;
import de.teamlapen.vampirism.client.compat.viewer.RecipeView.Kind;
import de.teamlapen.vampirism.client.gui.screens.*;
import dev.emi.emi.api.EmiApi;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Install once per session, on EMI discovery, and never compete with another viewer's click area. */
final class EmiClickAreas {
    private static boolean installed;
    static synchronized void install(){
        if(installed||FabricLoader.getInstance().getEnvironmentType()!=EnvType.CLIENT
                ||FabricLoader.getInstance().isModLoaded("jei")||FabricLoader.getInstance().isModLoaded("roughlyenoughitems"))return;
        installed=true;
        ScreenEvents.AFTER_INIT.register((client,screen,width,height)->{
            if(!(screen instanceof RecipeAreaScreen area))return;
            ScreenMouseEvents.allowMouseClick(screen).register((s,x,y,button)-> {
                if(button!=0||!area.viewerAreaVisible()||client.screen!=s||client.level==null)return true;
                Kind kind=find(s,x-area.viewerLeft(),y-area.viewerTop());
                if(kind==null)return true;
                for(var category:EmiApi.getRecipeManager().getCategories())if(category.getId().equals(kind.id())
                        &&!EmiApi.getRecipeManager().getRecipes(category).isEmpty()){
                    EmiApi.displayRecipeCategory(category);return false;
                }
                return true;
            });
        });
    }
    private static Kind find(Screen screen,double x,double y){
        if(screen instanceof AlchemicalCauldronScreen&&inside(x,y,80,34,20,15))return Kind.CAULDRON;
        if(screen instanceof WeaponTableScreen&&inside(x,y,114,46,20,15))return Kind.WEAPON;
        if(screen instanceof PotionTableScreen&&inside(x,y,145,17,9,28))return Kind.POTION;
        if(screen instanceof AlchemyTableScreen&&(inside(x,y,73,57,28,8)||inside(x,y,104,36,32,32)))return Kind.ALCHEMY;
        return null;
    }
    private static boolean inside(double x,double y,int left,int top,int w,int h){return x>=left&&x<left+w&&y>=top&&y<top+h;}
}
