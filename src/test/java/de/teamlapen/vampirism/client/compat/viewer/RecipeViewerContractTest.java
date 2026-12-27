package de.teamlapen.vampirism.client.compat.viewer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.teamlapen.vampirism.api.items.ExtendedPotionMix;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RecipeViewerContractTest {
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @Test void allThreeViewersShareAnInjectiveGrid(){
        for(int w=1;w<=4;w++)for(int h=1;h<=4;h++){
            Set<Integer> locations=new HashSet<>();
            for(int i=0;i<w*h;i++){
                int mapped=ViewerGrid.slot(i,w,h,true);
                assertTrue(mapped>=0&&mapped<16);
                assertTrue(locations.add(mapped));
                assertEquals(i,ViewerGrid.slot(i,w,h,false));
                if(i%w!=0)assertEquals(mapped-1,ViewerGrid.slot(i-1,w,h,true));
            }
        }
        assertEquals(5,ViewerGrid.slot(0,1,1,true));
        assertEquals(9,ViewerGrid.slot(2,1,3,true));
    }
    @Test void operandsKeepCopyOfCountsAndExactTag(){
        ItemStack original=new ItemStack(Items.STICK,3);
        original.getOrCreateTag().putString("fixture","yes");
        var operand=RecipeView.Operand.item(original,true);
        original.setCount(1);original.removeTagKey("fixture");
        assertEquals(3,operand.alternatives().get(0).getCount());
        assertEquals("yes",operand.alternatives().get(0).getTag().getString("fixture"));
        operand.alternatives().get(0).setCount(9);
        assertEquals(3,operand.alternatives().get(0).getCount());
        assertTrue(operand.exactNbt());
        assertTrue(RecipeView.Operand.item(new ItemStack(Items.DIAMOND_SWORD),true).exactNbt());
        assertTrue(RecipeView.Operand.empty().isEmpty());
        assertEquals(81000,RecipeView.Operand.fluid(Fluids.WATER,81000).droplets());
        assertThrows(IllegalArgumentException.class,()->RecipeView.Operand.fluid(Fluids.WATER,0));
    }
    @Test void potionProjectionPreservesQuantitiesAndOptionalReagent(){
        var mix=new ExtendedPotionMix.Builder(()->Potions.WATER,()->Potions.SWIFTNESS)
                .ingredient(()->Ingredient.of(Items.SUGAR),2,1).build();
        var normal=RecipeCatalog.potionVariants(mix[0]);
        var efficient=RecipeCatalog.potionVariants(mix[1]);
        assertEquals(3,normal.size());assertEquals(3,efficient.size());
        assertEquals(2,normal.get(0).first().get(0).getCount());
        assertTrue(normal.get(0).second().isEmpty());
        assertEquals(1,efficient.get(0).first().get(0).getCount());
        assertNotEquals(normal.get(0).id(),efficient.get(0).id());
        assertEquals(normal.get(0).id(),RecipeCatalog.potionVariants(mix[0]).get(0).id());
        normal.get(0).first().get(0).setCount(99);
        assertEquals(2,normal.get(0).first().get(0).getCount());
        var invalid=new ExtendedPotionMix.Builder(()->Potions.WATER,()->Potions.SWIFTNESS)
                .ingredient(()->Ingredient.of(Items.SUGAR)).extraIngredient(()->Ingredient.EMPTY).build()[0];
        assertTrue(RecipeCatalog.potionVariants(invalid).isEmpty());
        var beneficial=new ExtendedPotionMix.Builder(()->Potions.SWIFTNESS,()->Potions.LONG_SWIFTNESS)
                .ingredient(()->Ingredient.of(Items.REDSTONE)).build()[0];
        assertEquals(1,RecipeCatalog.potionVariants(beneficial).size(),"runtime rejects throwable beneficial input");
        var hunterPotion=new de.teamlapen.vampirism.effects.VampirismPotion.HunterPotion("fixture",new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HEALTH_BOOST,200));
        var hunterMix=new ExtendedPotionMix.Builder(()->Potions.WATER,()->hunterPotion)
                .ingredient(()->Ingredient.of(Items.SUGAR)).build()[0];
        assertEquals(1,RecipeCatalog.potionVariants(hunterMix).size(),"do not advertise beneficial HunterPotion throwable output");
    }
    @Test void menuIndicesDoNotTouchResultOrOtherMachineSlots(){
        assertEquals(List.of(0,1),TransferPolicy.inputIndices(RecipeView.Kind.CAULDRON));
        assertEquals(List.of(3),TransferPolicy.inputIndices(RecipeView.Kind.FUEL));
        for(var kind:List.of(RecipeView.Kind.CAULDRON,RecipeView.Kind.FUEL,RecipeView.Kind.WEAPON)){
            var input=TransferPolicy.inputIndices(kind);var inventory=TransferPolicy.inventoryIndices(kind);
            assertEquals(36,inventory.size()); assertTrue(Collections.disjoint(input,inventory));
            assertFalse(input.contains(kind==RecipeView.Kind.WEAPON?0:2));
        }
        assertTrue(TransferPolicy.inputIndices(RecipeView.Kind.POTION).isEmpty());
    }
    @Test void optionalMetadataAndLocalizations(){
        try{
            Path base=Path.of("src/main/resources");
            JsonObject info=JsonParser.parseString(Files.readString(base.resolve("fabric.mod.json"))).getAsJsonObject();
            for(String viewer:List.of("emi","roughlyenoughitems","jei","architectury"))assertFalse(info.getAsJsonObject("depends").has(viewer));
            assertTrue(info.getAsJsonObject("entrypoints").has("emi"));
            assertTrue(info.getAsJsonObject("entrypoints").has("rei_client"));
            assertTrue(info.getAsJsonObject("entrypoints").has("jei_mod_plugin"));
            JsonObject en=JsonParser.parseString(Files.readString(base.resolve("assets/vampirism/lang/en_us.json"))).getAsJsonObject();
            JsonObject ru=JsonParser.parseString(Files.readString(base.resolve("assets/vampirism/lang/ru_ru.json"))).getAsJsonObject();
            for(var kind:RecipeView.Kind.values()){
                assertTrue(en.has("viewer.vampirism.category."+kind.path));
                assertTrue(ru.has("viewer.vampirism.category."+kind.path));
            }
            en.keySet().stream().filter(k->k.startsWith("viewer.vampirism.")).forEach(k->assertTrue(ru.has(k)));
        }catch(java.io.IOException e){throw new AssertionError(e);}
    }
}
