/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.integration.jei;

import com.kleinblue.ae2stasksubmitter.ModBlocks;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.JEIPlugin;
import mezz.jei.api.ingredients.VanillaTypes;

import net.minecraft.item.ItemStack;

/**
 * Adds the usage description page of the task submitter to JEI/HEI.
 */
@JEIPlugin
public class TaskSubmitterJeiPlugin implements IModPlugin {

    @Override
    public void register(IModRegistry registry) {
        registry.addIngredientInfo(new ItemStack(ModBlocks.TASK_SUBMITTER), VanillaTypes.ITEM,
            "jei.ae2s_task_submitter.desc"
        );
    }

}
