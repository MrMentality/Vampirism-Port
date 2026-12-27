package de.teamlapen.vampirism.client.compat.viewer;

import de.teamlapen.vampirism.api.VampirismAPI;
import de.teamlapen.vampirism.api.VampirismRegistries;
import de.teamlapen.vampirism.api.items.*;
import de.teamlapen.vampirism.api.items.oil.IApplicableOil;
import de.teamlapen.vampirism.api.entity.player.skills.ISkill;
import de.teamlapen.vampirism.core.ModItems;
import de.teamlapen.vampirism.core.ModRecipes;
import de.teamlapen.vampirism.entity.player.hunter.skills.HunterSkills;
import de.teamlapen.vampirism.entity.player.tasks.reward.ItemReward;
import de.teamlapen.vampirism.items.BlessableItem;
import de.teamlapen.vampirism.recipes.*;
import de.teamlapen.vampirism.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import java.util.*;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import java.nio.charset.StandardCharsets;

import static de.teamlapen.vampirism.client.compat.viewer.RecipeView.Kind.*;
import static de.teamlapen.vampirism.client.compat.viewer.RecipeView.Operand;

/** Collect on viewer reload from the current client level; no static world/recipe cache. */
public final class RecipeCatalog {
    private RecipeCatalog() {}
    public static List<RecipeView> collect(ClientLevel level) {
        if (level == null) return List.of();
        return collect(level.getRecipeManager(), level.registryAccess());
    }

    public static List<RecipeView> collect(RecipeManager recipes, net.minecraft.core.RegistryAccess access) {
        var out = new ArrayList<RecipeView>();
        for (var r : recipes.getAllRecipesFor(ModRecipes.WEAPONTABLE_CRAFTING_TYPE)) {
            var slots = new ArrayList<Operand>(Collections.nCopies(16, Operand.empty()));
            int width = r instanceof ShapedWeaponTableRecipe shape ? shape.getRecipeWidth() : 4;
            int height = r instanceof ShapedWeaponTableRecipe shape ? shape.getRecipeHeight() : 4;
            boolean shaped = r instanceof ShapedWeaponTableRecipe;
            for (int i=0; i<r.getIngredients().size(); i++) {
                int slot = ViewerGrid.slot(i,width,height,shaped);
                boolean exact = r instanceof ShapedWeaponTableRecipe sh ? sh.requiresExactNbt(i)
                        : r instanceof ShapelessWeaponTableRecipe sl && sl.requiresExactNbt(i);
                if(slot >=0 && slot < 16) slots.set(slot, operand(r.getIngredients().get(i), exact));
            }
            var details = requirements(r.getRequiredLevel(), r.getRequiredSkills());
            if (r.getRequiredLavaUnits()>0) details.add(tr("jei.vampirism.lava_amount", r.getRequiredLavaUnits()*200L, r.getRequiredLavaUnits()));
            // The input grid is exact for native shaped/unshaped recipes. NBT inputs retain examples,
            // but built-in viewer autofill does not evaluate arbitrary custom matching predicates.
            boolean noNbt = slots.stream().noneMatch(Operand::exactNbt);
            out.add(new RecipeView(r.getId(), WEAPON, slots, singleton(r.getResultItem(access)), details, r, shaped,
                    noNbt && !r.isIncomplete() && (r instanceof ShapedWeaponTableRecipe || r instanceof ShapelessWeaponTableRecipe)));
        }
        for(var r : recipes.getAllRecipesFor(ModRecipes.ALCHEMICAL_CAULDRON_TYPE)) {
            var details = requirements(r.getRequiredLevel(),r.getRequiredSkills());
            details.add(tr("jei.vampirism.cook_time", r.getCookingTime()));
            details.add(tr("jei.vampirism.experience",r.getExperience()));
            var liquid = r.usesGenericFluid() ? Operand.fluid(r.getGenericFluid(),r.getGenericFluidAmountDroplets()) : operand(r.getLiquidIngredient());
            if(r.usesGenericFluid()) details.add(tr("jei.vampirism.fluid_amount",BuiltInRegistries.FLUID.getKey(r.getGenericFluid()).toString(),r.getGenericFluidAmountMillibuckets()));
            var solid=operand(r.getIngredients().get(1));
            out.add(new RecipeView(r.getId(), CAULDRON, List.of(liquid,solid),singleton(r.getResultItem(access)),details,r,false,
                    !r.usesGenericFluid() && !liquid.exactNbt() && !solid.exactNbt() && !liquid.isEmpty() && !solid.isEmpty()));
        }
        for(var r : recipes.getAllRecipesFor(ModRecipes.ALCHEMICAL_TABLE_TYPE)) {
            var details=requirements(0,r.getRequiredSkills());
            details.add(tr("viewer.vampirism.alchemy_batch"));
            details.add(tr("jei.vampirism.brew_time",600));
            details.add(tr("jei.vampirism.blaze_powder_fuel",20));
            out.add(new RecipeView(r.getId(), ALCHEMY, List.of(operand(r.getInput(),r.inputRequiresExactNbt()),operand(r.getIngredient(),r.ingredientRequiresExactNbt())),
                    singleton(r.getResultItem(access)), details,r,false,false));
        }
        access.registry(VampirismRegistries.TASK_ID).ifPresent(registry -> {
            for(var task:registry) if(task.getReward() instanceof ItemReward reward) {
                var details=new ArrayList<Component>(); details.add(task.getTitle()); task.getDescription().ifPresent(details::add);
                for(var unlocker:task.getUnlocker()) details.add(unlocker.getDescription());
                for(var req:task.getRequirement().getAll()) details.add(req.description());
                details.add(tr("viewer.vampirism.task_not_craft"));
                out.add(new RecipeView(synthetic("task",registry.getKey(task).toString()),TASK,List.of(),List.of(Operand.items(reward.getAllPossibleRewards(),true)),details,null,false,false));
            }
        });
        for(var r : BlessableItem.getBlessableRecipes()) {
            var details = new ArrayList<Component>();
            details.add(tr("viewer.vampirism.blessing_action"));
            if(r.enhanced) details.add(tr("jei.vampirism.required_skill", HunterSkills.ENHANCED_BLESSING.getName()));
            out.add(new RecipeView(synthetic("blessing",itemId(r.input)+"_"+itemId(r.output)), BLESSING, singleton(r.input.getDefaultInstance()),
                    singleton(r.output.getDefaultInstance()), details,null,false,false));
        }
        // The shared potion projection is consumed by JEI and both new viewers.
        for(var mix:VampirismAPI.extendedBrewingRecipeRegistry().getPotionMixes()) for(var variant:potionVariants(mix)) {
            var details=new ArrayList<Component>();
            if(mix.durable && mix.concentrated) details.add(HunterSkills.CONCENTRATED_DURABLE_BREWING.getName());
            else if(mix.durable) details.add(HunterSkills.DURABLE_BREWING.getName());
            else if(mix.concentrated) details.add(HunterSkills.CONCENTRATED_BREWING.getName());
            if(mix.master) details.add(HunterSkills.MASTER_BREWER.getName());
            if(mix.efficient) details.add(HunterSkills.EFFICIENT_BREWING.getName());
            details.add(tr("viewer.vampirism.potion_batch"));
            var inputs=new ArrayList<Operand>(); inputs.add(Operand.item(variant.input(),true));
            if(!variant.first().isEmpty())inputs.add(Operand.items(variant.first(),true));
            if(!variant.second().isEmpty())inputs.add(Operand.items(variant.second(),true));
            out.add(new RecipeView(variant.id(), POTION,inputs,singleton(variant.output()),details,null,false,false));
        }
        for(var recipe:holyWater()) out.add(new RecipeView(recipe.id(),HOLY,List.of(Operand.item(recipe.input(),true),Operand.item(recipe.reagent(),false)),singleton(recipe.output()),List.of(),null,false,false));
        for(var recipe:oilRecipes(access)) {
            var operands=recipe.getIngredients().stream().map(RecipeCatalog::operand).toList();
            out.add(new RecipeView(recipe.getId(),OIL,operands,singleton(recipe.getResultItem(access)),List.of(),null,false,false));
        }
        for(var example:repairs()) {
            out.add(new RecipeView(example.id(), REPAIR,List.of(Operand.item(example.left(),true),Operand.items(example.right(),true)),
                    singleton(example.output()),List.of(tr("viewer.vampirism.anvil_example")),null,false,false));
        }
        for(var entry : AbstractFurnaceBlockEntity.getFuel().entrySet()) {
            Item item=entry.getKey();
            out.add(new RecipeView(synthetic("cauldron_fuel",itemId(item)),FUEL,singleton(new ItemStack(item)),List.of(),
                    List.of(tr("viewer.vampirism.fuel_ticks",entry.getValue())),null,false,true));
        }
        // A server can override conversion rates via datapacks. Describe the actual local registry
        // value as a reference, never a fake crafting recipe or a guarantee about a remote server.
        var impure=de.teamlapen.vampirism.core.ModFluids.IMPURE_BLOOD;
        int blood=de.teamlapen.vampirism.api.general.BloodConversionRegistry.getBloodFromFluid(impure,1000);
        if(blood>0) out.add(new RecipeView(synthetic("blood_sieve","impure_blood"), RecipeView.Kind.SIEVE,
                List.of(Operand.fluid(impure,81000)),List.of(Operand.fluid(de.teamlapen.vampirism.core.ModFluids.BLOOD,blood*81L)),
                List.of(tr("viewer.vampirism.sieve_reference")),null,false,false));
        // Avoid duplicate registrations even if an addon repeats an identical projection.
        Map<ResourceLocation,RecipeView> unique=new LinkedHashMap<>();
        for(RecipeView view:out) unique.putIfAbsent(view.id(),view);
        return List.copyOf(unique.values());
    }

    private static Operand operand(Ingredient ingredient) { return operand(ingredient, false); }
    private static Operand operand(Ingredient ingredient, boolean exact) {
        var stacks=Arrays.asList(ingredient.getItems());
        return Operand.items(stacks,exact||stacks.stream().anyMatch(ItemStack::hasTag));
    }
    private static List<Operand> singleton(ItemStack s) {return List.of(Operand.item(s,s.hasTag()));}
    private static ArrayList<Component> requirements(int level, ISkill<?>[] skills) {
        var result=new ArrayList<Component>();
        if(level>1)result.add(tr("jei.vampirism.required_level",level));
        for(var skill:skills)result.add(tr("jei.vampirism.required_skill",skill.getName()));
        return result;
    }
    private static Component tr(String key,Object...args){return Component.translatable(key,args);}
    private static String itemId(Item i){return BuiltInRegistries.ITEM.getKey(i).toString();}
    private static ResourceLocation synthetic(String category,String key){
        return new ResourceLocation("vampirism","viewer/"+category+"/"+UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)));
    }
    public static String oilId(ItemStack s) {
        return s.getItem() instanceof IOilItem oil ? RegUtil.id(oil.getOil(s)).toString() : "";
    }
    /** Oil type only; duration is intentionally not part of cleaning compatibility. */
    public static String appliedOilId(ItemStack s) {
        return OilUtils.getAppliedOil(s.copy()).map(RegUtil::id).map(ResourceLocation::toString).orElse("");
    }
    public static List<ItemStack> oilVariants(){
        return StreamSupport.stream(VampirismRegistries.OILS.get().spliterator(),false)
                .filter(o -> o != de.teamlapen.vampirism.core.ModOils.EMPTY.get())
                .map(o -> OilUtils.setOil(new ItemStack(ModItems.OIL_BOTTLE),o)).toList();
    }

    public record PotionVariant(ResourceLocation id, ExtendedPotionMix original, ItemStack input,List<ItemStack> first,List<ItemStack> second,ItemStack output) {
        public PotionVariant { input=input.copy(); first=copyStacks(first); second=copyStacks(second); output=output.copy(); }
        @Override public ItemStack input(){return input.copy();}
        @Override public List<ItemStack> first(){return copyStacks(first);}
        @Override public List<ItemStack> second(){return copyStacks(second);}
        @Override public ItemStack output(){return output.copy();}
    }
    private static List<ItemStack> copyStacks(List<ItemStack> items){return items.stream().map(ItemStack::copy).toList();}
    private static List<ItemStack> counted(Optional<Ingredient> ingredient,int count){
        if(count<=0)return List.of();
        return ingredient.stream().flatMap(i->Arrays.stream(i.getItems())).filter(s->!s.isEmpty()).map(s->{ItemStack c=s.copy();c.setCount(count);return c;}).toList();
    }
    public static List<PotionVariant> potionVariants(ExtendedPotionMix mix){
        var first=counted(mix.reagent1,mix.reagent1Count);var second=counted(mix.reagent2,mix.reagent2Count);
        if(first.isEmpty() || (mix.reagent2Count>0&&second.isEmpty()))return List.of();
        Potion in=mix.input.get(),out=mix.output.get();
        if(in==null||out==null)return List.of();
        var forms=new ArrayList<Item>();forms.add(Items.POTION);
        boolean prohibitedHunterOutput = out instanceof de.teamlapen.vampirism.effects.VampirismPotion.HunterPotion
                && out.getEffects().stream().anyMatch(e->e.getEffect().getCategory()==MobEffectCategory.BENEFICIAL);
        if(!prohibitedHunterOutput && in.getEffects().stream().noneMatch(e->e.getEffect().getCategory()==MobEffectCategory.BENEFICIAL)){
            forms.add(Items.SPLASH_POTION);forms.add(Items.LINGERING_POTION);
        }
        String base=mix.getRegistrationId().map(ResourceLocation::toString)
                .orElseGet(()->BuiltInRegistries.POTION.getKey(in)+"|"+BuiltInRegistries.POTION.getKey(out)+"|"+stackKey(first)+"|"+stackKey(second)+"|"+mix.master+mix.durable+mix.concentrated+mix.efficient);
        return forms.stream().map(form->new PotionVariant(synthetic("potion",base+"|"+itemId(form)),mix,
                PotionUtils.setPotion(new ItemStack(form),in),first,second,PotionUtils.setPotion(new ItemStack(form),out))).toList();
    }
    private static String stackKey(List<ItemStack> stacks){return stacks.stream().map(s->s.save(new net.minecraft.nbt.CompoundTag()).toString()).sorted().toList().toString();}
    public record HolyWater(ResourceLocation id,ItemStack input,ItemStack reagent,ItemStack output){}
    public static List<HolyWater> holyWater(){
        var recipes=new ArrayList<HolyWater>();
        recipes.add(new HolyWater(new ResourceLocation("vampirism","pure_salt_water_brewing"),PotionUtils.setPotion(new ItemStack(Items.POTION),Potions.WATER),
                new ItemStack(ModItems.PURE_SALT),new ItemStack(ModItems.PURE_SALT_WATER)));
        Item[] bases={ModItems.HOLY_WATER_BOTTLE_NORMAL,ModItems.HOLY_WATER_BOTTLE_ENHANCED,ModItems.HOLY_WATER_BOTTLE_ULTIMATE};
        Item[] results={ModItems.HOLY_WATER_SPLASH_BOTTLE_NORMAL,ModItems.HOLY_WATER_SPLASH_BOTTLE_ENHANCED,ModItems.HOLY_WATER_SPLASH_BOTTLE_ULTIMATE};
        String[] tier={"normal","enhanced","ultimate"};
        for(int i=0;i<3;i++)recipes.add(new HolyWater(new ResourceLocation("vampirism","holy_water_splash_"+tier[i]),new ItemStack(bases[i]),new ItemStack(Items.GUNPOWDER),new ItemStack(results[i])));
        return List.copyOf(recipes);
    }
    private static List<ShapelessRecipe> getApplicableOilRecipes() {
        List<ShapelessRecipe> recipes = new ArrayList<>();
        StreamSupport.stream(VampirismRegistries.OILS.get().spliterator(), false)
                .filter(IApplicableOil.class::isInstance)
                .map(IApplicableOil.class::cast)
                .forEach(oil -> StreamSupport.stream(BuiltInRegistries.ITEM.spliterator(), false)
                        .map(Item::getDefaultInstance)
                        .filter(stack -> !(stack.getItem() instanceof IFactionExclusiveItem factionItem)
                                || factionItem.getExclusiveFaction(stack) == de.teamlapen.vampirism.api.VReference.HUNTER_FACTION)
                        .filter(oil::canBeApplied)
                        .forEach(stack -> {
                            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                            ResourceLocation recipeId = synthetic("oil_apply",RegUtil.id(oil)+"|"+itemId);
                            ItemStack result = OilUtils.setAppliedOil(stack.copy(), oil);
                            ItemStack oilBottle = OilUtils.setOil(new ItemStack(ModItems.OIL_BOTTLE), oil);
                            recipes.add(new ShapelessRecipe(recipeId, "", CraftingBookCategory.EQUIPMENT, result,
                                    NonNullList.of(Ingredient.EMPTY, Ingredient.of(stack), Ingredient.of(oilBottle))));
                        }));
        return recipes;
    }

    private static List<ShapelessRecipe> getCleanOilRecipes(List<ShapelessRecipe> applicableOilRecipes, net.minecraft.core.RegistryAccess access) {
        List<ShapelessRecipe> recipes = new ArrayList<>(applicableOilRecipes.size());
        for (ShapelessRecipe applied : applicableOilRecipes) {
            ItemStack appliedItem = applied.getResultItem(access);
            Optional<de.teamlapen.vampirism.api.items.oil.IApplicableOil> oil = OilUtils.getAppliedOil(appliedItem);
            if (oil.isEmpty()) continue;
            String path = RegUtil.id(oil.get()) + "|" + BuiltInRegistries.ITEM.getKey(appliedItem.getItem());
            recipes.add(new ShapelessRecipe(synthetic("oil_clean",path), "", CraftingBookCategory.EQUIPMENT,
                    OilUtils.removeAppliedOil(appliedItem.copy()),
                    NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.PAPER), Ingredient.of(appliedItem))));
        }
        return recipes;
    }



    /** Additional repair displays missing from native generic anvil plugins (special material repair). */
    public static boolean needsNativeRepairExample(RecipeView view) {
        if(view.kind()!=REPAIR)return true;
        var left=view.inputs().get(0).alternatives().get(0).getItem();
        var right=view.inputs().get(1).alternatives();
        if(right.stream().allMatch(s->s.is(left)))return false; // generic anvil combine
        return !(left instanceof ArmorItem) && !(left instanceof TieredItem);
    }
    public static List<ShapelessRecipe> oilRecipes(net.minecraft.core.RegistryAccess access) {
        List<ShapelessRecipe> result = getApplicableOilRecipes();
        result.addAll(getCleanOilRecipes(result, access));
        return result;
    }
    public static List<RepairExample> repairs() {
        List<RepairExample> recipes = new ArrayList<>();
        addRepairItems(recipes, List.of(
                ModItems.HUNTER_AXE_NORMAL, ModItems.HUNTER_AXE_ENHANCED, ModItems.HUNTER_AXE_ULTIMATE,
                ModItems.HEART_SEEKER_NORMAL, ModItems.HEART_SEEKER_ENHANCED, ModItems.HEART_SEEKER_ULTIMATE,
                ModItems.HEART_STRIKER_NORMAL, ModItems.HEART_STRIKER_ENHANCED, ModItems.HEART_STRIKER_ULTIMATE),
                item -> item instanceof TieredItem tiered ? tiered.getTier().getRepairIngredient() : Ingredient.EMPTY);
        addRepairItems(recipes, List.of(
                ModItems.HUNTER_COAT_CHEST_NORMAL, ModItems.HUNTER_COAT_CHEST_ENHANCED, ModItems.HUNTER_COAT_CHEST_ULTIMATE,
                ModItems.HUNTER_COAT_HEAD_NORMAL, ModItems.HUNTER_COAT_HEAD_ENHANCED, ModItems.HUNTER_COAT_HEAD_ULTIMATE,
                ModItems.HUNTER_COAT_LEGS_NORMAL, ModItems.HUNTER_COAT_LEGS_ENHANCED, ModItems.HUNTER_COAT_LEGS_ULTIMATE,
                ModItems.HUNTER_COAT_FEET_NORMAL, ModItems.HUNTER_COAT_FEET_ENHANCED, ModItems.HUNTER_COAT_FEET_ULTIMATE,
                ModItems.ARMOR_OF_SWIFTNESS_CHEST_NORMAL, ModItems.ARMOR_OF_SWIFTNESS_CHEST_ENHANCED, ModItems.ARMOR_OF_SWIFTNESS_CHEST_ULTIMATE,
                ModItems.ARMOR_OF_SWIFTNESS_HEAD_NORMAL, ModItems.ARMOR_OF_SWIFTNESS_HEAD_ENHANCED, ModItems.ARMOR_OF_SWIFTNESS_HEAD_ULTIMATE,
                ModItems.ARMOR_OF_SWIFTNESS_LEGS_NORMAL, ModItems.ARMOR_OF_SWIFTNESS_LEGS_ENHANCED, ModItems.ARMOR_OF_SWIFTNESS_LEGS_ULTIMATE,
                ModItems.ARMOR_OF_SWIFTNESS_FEET_NORMAL, ModItems.ARMOR_OF_SWIFTNESS_FEET_ENHANCED, ModItems.ARMOR_OF_SWIFTNESS_FEET_ULTIMATE,
                ModItems.VAMPIRE_CLOTHING_CROWN, ModItems.VAMPIRE_CLOTHING_HAT, ModItems.VAMPIRE_CLOTHING_LEGS,
                ModItems.VAMPIRE_CLOTHING_BOOTS, ModItems.VAMPIRE_CLOAK_RED_BLACK, ModItems.VAMPIRE_CLOAK_BLACK_RED,
                ModItems.VAMPIRE_CLOAK_BLACK_WHITE, ModItems.VAMPIRE_CLOAK_WHITE_BLACK, ModItems.VAMPIRE_CLOAK_BLACK_BLUE),
                item -> item instanceof ArmorItem armor ? armor.getMaterial().getRepairIngredient() : Ingredient.EMPTY);
        addRepairItems(recipes, List.of(ModItems.BASIC_CROSSBOW, ModItems.BASIC_DOUBLE_CROSSBOW,
                ModItems.ENHANCED_CROSSBOW, ModItems.ENHANCED_DOUBLE_CROSSBOW), item -> Ingredient.of(Items.STRING));
        addRepairItems(recipes, List.of(ModItems.BASIC_TECH_CROSSBOW, ModItems.ENHANCED_TECH_CROSSBOW), item -> Ingredient.of(Items.IRON_INGOT));
        return recipes;
    }


    public record RepairExample(ResourceLocation id, ItemStack left,List<ItemStack> right,ItemStack output) {}
    private static void addRepairItems(List<RepairExample> recipes,List<Item> items,Function<Item,Ingredient> repairIngredient) {
        for(Item item:items) {
            ItemStack left=new ItemStack(item);
            int max=left.getMaxDamage();
            if(max<=0)continue;
            int damage=max*3/4;left.setDamageValue(damage);
            ItemStack result=new ItemStack(item); result.setDamageValue(Math.max(0,max-2*(max-damage)-max*12/100));
            recipes.add(new RepairExample(synthetic("anvil_combine",itemId(item)),left,List.of(left.copy()),result));
            var materials=Arrays.stream(repairIngredient.apply(item).getItems()).filter(material -> item.isValidRepairItem(left, material)).toList();
            if(!materials.isEmpty()) {
                ItemStack repaired=left.copy();repaired.setDamageValue(Math.max(0,damage-max/4));
                recipes.add(new RepairExample(synthetic("anvil_material",itemId(item)),left.copy(),materials,repaired));
            }
        }
    }
}
