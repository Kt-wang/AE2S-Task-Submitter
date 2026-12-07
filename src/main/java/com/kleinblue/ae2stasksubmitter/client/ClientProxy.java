/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.AE2STaskSubmitter;
import com.kleinblue.ae2stasksubmitter.ModBlocks;
import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.common.CommonProxy;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        ModelLoader.setCustomModelResourceLocation(Item.getItemFromBlock(ModBlocks.TASK_SUBMITTER), 0,
            new ModelResourceLocation(new ResourceLocation(Tags.MOD_ID, "task_submitter"), "inventory")
        );
    }

    @Override
    protected void registerGuiHandler() {
        NetworkRegistry.INSTANCE.registerGuiHandler(AE2STaskSubmitter.instance, new ClientGuiHandler());
    }

}
