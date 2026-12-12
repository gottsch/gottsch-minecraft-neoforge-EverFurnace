/*
 * This file is part of EverFurnace.
 * Copyright (c) 2026 Mark Gottschling (gottsch)
 *
 * Licensed under the MIT License. See LICENSE.txt in the project root
 * for the full license text.
 *
 * SPDX-License-Identifier: MIT
 */
package mod.gottsch.neoforge.everfurnace.core.mixin;

import mod.gottsch.neoforge.everfurnace.core.furnace.IEverFurnaceBlockEntity;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.FuelValues;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Created by Mark Gottschling on 12/13/2024
 */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface IEverFurnaceBlockEntityMixin extends IEverFurnaceBlockEntity {

    @Accessor("litTimeRemaining")
    int getLitTime();

    @Accessor("litTimeRemaining")
    public void setLitTime(int litTime);

    @Accessor("litTotalTime")
    int getLitDuration();

    @Accessor("litTotalTime")
    public void setLitDuration(int litDuration);

    @Accessor("cookingTimer")
    int getCookingProgress();
    @Accessor("cookingTimer")
    public void setCookingProgress(int cookingProgress);

    @Accessor
    int getCookingTotalTime();
    @Accessor
    public void setCookingTotalTime(int cookingTotalTime);

    @Accessor
    NonNullList<ItemStack> getItems();

    @Accessor
    RecipeManager.CachedCheck<SingleRecipeInput, ? extends AbstractCookingRecipe> getQuickCheck();

    /** how long one {@code fuel} burns in this furnace */
    @Invoker
    int callGetBurnDuration(FuelValues fuelValues, ItemStack fuel);

    /** whether {@code burnResult} fits in the output slot. Doesn't look at the input slot, which may be empty. */
    @Invoker
    public static boolean callCanBurn(NonNullList<ItemStack> items, int maxStackSize, ItemStack burnResult) {
        throw new AssertionError();
    }

    /** moves one item of {@code input} to the output slot as {@code result}, with no checks of its own */
    @Invoker
    public static void callBurn(NonNullList<ItemStack> items, ItemStack input, ItemStack result) {
        throw new AssertionError();
    }
}
