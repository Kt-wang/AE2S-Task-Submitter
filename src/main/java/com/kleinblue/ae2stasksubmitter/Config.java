/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

public final class Config {

    private static final String CATEGORY = "general";

    public static int scanIntervalTicks = 20;
    public static boolean defaultAutoConsume = false;
    public static int repeatCooldownTicks = 600;
    public static int scanBudgetMicros = 1000;
    public static int serverBudgetMicros = 3000;
    public static int candidatesPerSlice = 512;
    public static int tasksPerScan = 256;

    private Config() { }

    public static void load(File file) {
        Configuration config = new Configuration(file);
        config.load();
        scanIntervalTicks = config.getInt("scanIntervalTicks", CATEGORY, 20, 5, 1200,
            "Ticks between two ME network scans of a placed task submitter."
        );
        defaultAutoConsume = config.getBoolean("defaultAutoConsume", CATEGORY, false,
            "Default state of the auto consume switch for newly placed task submitters. Off means a freshly placed " +
                "submitter only detects items until the switch is turned on, so nothing leaves the network by accident."
        );
        repeatCooldownTicks = config.getInt("repeatCooldownTicks", CATEGORY, 600, 20, 72000,
            "Shortest time between two completions of the same task. Repeatable quests would otherwise be finished " +
                "again on the next scan, which turns a stocked network into a quest reward dispenser."
        );
        scanBudgetMicros = config.getInt("scanBudgetMicros", CATEGORY, 1000, 100, 50000,
            "Soft time budget in microseconds per submitter slice. A storage operation cannot be interrupted."
        );
        serverBudgetMicros = config.getInt("serverBudgetMicros", CATEGORY, 3000, 100, 50000,
            "Shared soft budget per server tick in microseconds. Remaining machines wait in FIFO order."
        );
        candidatesPerSlice = config.getInt("candidatesPerSlice", CATEGORY, 512, 16, 100000,
            "Maximum candidate checks before a large lookup yields to the next server tick."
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
