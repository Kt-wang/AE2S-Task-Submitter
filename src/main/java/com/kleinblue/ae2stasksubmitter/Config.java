/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

public final class Config {

    private static final String CATEGORY = "general";

    public static int scanIntervalTicks = 20;
    public static boolean defaultAutoConsume = true;
    public static int repeatCooldownTicks = 600;

    private Config() { }

    public static void load(File file) {
        Configuration config = new Configuration(file);
        config.load();
        scanIntervalTicks = config.getInt("scanIntervalTicks", CATEGORY, 20, 5, 1200,
            "Ticks between two ME network scans of a placed task submitter."
        );
        defaultAutoConsume = config.getBoolean("defaultAutoConsume", CATEGORY, true,
            "Default state of the auto consume switch for newly placed task submitters."
        );
        repeatCooldownTicks = config.getInt("repeatCooldownTicks", CATEGORY, 600, 20, 72000,
            "Cooldown before a repeatable task may be completed again while auto consume is disabled."
        );
        if (config.hasChanged()) {
            config.save();
        }
    }

}
