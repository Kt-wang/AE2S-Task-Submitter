/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;

/**
 * The creative tab that holds this mod's own content.
 */
public final class ModCreativeTabs {

    public static final CreativeTabs MAIN = new CreativeTabs(Tags.MOD_ID) {

        @Override
        public ItemStack createIcon() {
            return new ItemStack(ModBlocks.TASK_SUBMITTER);
        }

    };

    private ModCreativeTabs() { }

}
