/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.network;

import com.kleinblue.ae2stasksubmitter.Tags;

import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

public final class PacketHandler {

    public static final SimpleNetworkWrapper INSTANCE = NetworkRegistry.INSTANCE.newSimpleChannel(Tags.MOD_ID);

    private PacketHandler() { }

    public static void init() {
        INSTANCE.registerMessage(MessageAutoConsume.Handler.class, MessageAutoConsume.class, 0, Side.SERVER);
        INSTANCE.registerMessage(MessageOrbitTheme.Handler.class, MessageOrbitTheme.class, 1, Side.SERVER);
    }

}
