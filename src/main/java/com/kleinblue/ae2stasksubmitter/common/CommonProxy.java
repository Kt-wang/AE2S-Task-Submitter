/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.common;

import com.kleinblue.ae2stasksubmitter.AE2STaskSubmitter;

import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;

public class CommonProxy {

    public void preInit(FMLPreInitializationEvent event) { }

    public void init(FMLInitializationEvent event) {
        this.registerGuiHandler();
    }

    public void postInit(FMLPostInitializationEvent event) { }

    protected void registerGuiHandler() {
        NetworkRegistry.INSTANCE.registerGuiHandler(AE2STaskSubmitter.instance, new GuiHandler());
    }

}
