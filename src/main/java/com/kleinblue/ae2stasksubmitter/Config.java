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
    public static int inventoryIndexTicks = 200;
    public static int tasksPerScan = 256;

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
        inventoryIndexTicks = config.getInt("inventoryIndexTicks", CATEGORY, 200, 20, 7200,
            "How long the item index of a network may be reused before it is rebuilt. Higher values mean fewer disk " +
                "walks, but damage and NBT variants that appeared in the meantime are only noticed after this delay."
        );
        tasksPerScan = config.getInt("tasksPerScan", CATEGORY, 256, 1, 100000,
            "How many quest item tasks one scan may look at. The list is walked round robin, so a huge quest book is " +
                "spread over several scans instead of stalling a single tick."
        );
        if (config.hasChanged()) {
            config.save();
        }
    }

}
