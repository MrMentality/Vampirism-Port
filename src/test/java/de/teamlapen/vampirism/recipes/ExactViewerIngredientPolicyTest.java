package de.teamlapen.vampirism.recipes;

import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExactViewerIngredientPolicyTest {
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @Test void exactUntaggedStackCannotBeSubstitutedByTaggedItem(){
        var exact=WeaponTableIngredient.fromJson(JsonParser.parseString("{\"type\":\"vampirism:nbt\",\"item\":\"minecraft:stick\"}").getAsJsonObject());
        var vanilla=WeaponTableIngredient.fromJson(JsonParser.parseString("{\"item\":\"minecraft:stick\"}").getAsJsonObject());
        assertTrue(exact.requiresExactNbt());assertFalse(vanilla.requiresExactNbt());
        var plain=new ItemStack(Items.STICK);
        assertTrue(exact.test(plain));
        var tagged=plain.copy();tagged.getOrCreateTag().putString("fixture","tagged");
        assertFalse(exact.test(tagged));assertTrue(vanilla.test(tagged));
        assertFalse(exact.vanillaView().getItems()[0].hasTag(),"exactness is metadata, not merely example NBT");
    }
}
