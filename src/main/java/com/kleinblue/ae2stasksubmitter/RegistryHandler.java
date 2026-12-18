/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import com.kleinblue.ae2stasksubmitter.block.ItemBlockTaskSubmitter;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class RegistryHandler {

    private RegistryHandler() { }

    @SubscribeEvent
    public static void registerBlocks(RegistryEvent.Register<Block> event) {
        event.getRegistry().register(ModBlocks.TASK_SUBMITTER);
        event.getRegistry().register(ModBlocks.ASTRAL_FRAME);
        event.getRegistry().register(ModBlocks.ASTRAL_FRAME_MIDDLE);
        event.getRegistry().register(ModBlocks.ASTRAL_FRAME_TOP);
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        ItemBlockTaskSubmitter item = new ItemBlockTaskSubmitter(ModBlocks.TASK_SUBMITTER);
        event.getRegistry().register(item.setRegistryName(ModBlocks.TASK_SUBMITTER.getRegistryName()));
    }

}
