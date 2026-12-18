/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import com.kleinblue.ae2stasksubmitter.block.ScanQueue;
import com.kleinblue.ae2stasksubmitter.block.TileTaskSubmitter;
import com.kleinblue.ae2stasksubmitter.command.CommandStats;
import com.kleinblue.ae2stasksubmitter.common.CommonProxy;
import com.kleinblue.ae2stasksubmitter.network.PacketHandler;
import com.kleinblue.ae2stasksubmitter.quest.QuestTaskCache;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppedEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION,
    dependencies = "required-after:ae2;required-after:ftblib;required-after:ftbquests;required-after:itemfilters",
    acceptedMinecraftVersions = "[1.12.2]"
)
public class AE2STaskSubmitter {

    @Mod.Instance(Tags.MOD_ID) public static AE2STaskSubmitter instance;

    @SidedProxy(clientSide = "com.kleinblue.ae2stasksubmitter.client.ClientProxy",
        serverSide = "com.kleinblue.ae2stasksubmitter.common.CommonProxy"
    ) public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Config.load(event.getSuggestedConfigurationFile());
        PacketHandler.init();
        GameRegistry.registerTileEntity(TileTaskSubmitter.class, new ResourceLocation(Tags.MOD_ID, "task_submitter"));
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandStats());
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        ScanQueue.clear();
        QuestTaskCache.clear();
    }

}
