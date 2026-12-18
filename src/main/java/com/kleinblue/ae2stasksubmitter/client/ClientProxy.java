/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.AE2STaskSubmitter;
import com.kleinblue.ae2stasksubmitter.ModBlocks;
import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.common.CommonProxy;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public class ClientProxy extends CommonProxy {

    private static final Logger LOGGER = LogManager.getLogger(Tags.MOD_ID);

    private static final ResourceLocation BLOCK_MODEL_ID = new ResourceLocation(Tags.MOD_ID, "task_submitter");

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        MinecraftForge.EVENT_BUS.register(this);
        ClientRegistry.bindTileEntitySpecialRenderer(TileTaskSubmitter.class, new OrbitRenderer());
    }

    @Override
    protected void registerGuiHandler() {
        NetworkRegistry.INSTANCE.registerGuiHandler(AE2STaskSubmitter.instance, new ClientGuiHandler());
    }

    @SubscribeEvent
    public void registerModels(ModelRegistryEvent event) {
        Item item = Item.getItemFromBlock(ModBlocks.TASK_SUBMITTER);
        if (item == null) {
            LOGGER.error("The task submitter item is missing, no model can be registered");
            return;
        }
        ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(BLOCK_MODEL_ID, "inventory"));
    }

}
