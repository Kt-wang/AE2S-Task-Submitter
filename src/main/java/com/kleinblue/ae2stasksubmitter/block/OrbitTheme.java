/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.block;

/** The numeric IDs are part of the save format and the network protocol. */
public enum OrbitTheme {

    GILDED(0, "gui.ae2s_task_submitter.theme.gilded", 0xFFC253, 0x5EACFF),
    NEBULA(1, "gui.ae2s_task_submitter.theme.nebula", 0xCA8AFF, 0x60E9FF),
    JADE(2, "gui.ae2s_task_submitter.theme.jade", 0x26DEAB, 0xEBFFA0),
    CORONA(3, "gui.ae2s_task_submitter.theme.corona", 0xFC3556, 0xFFAF52),
    FROST(4, "gui.ae2s_task_submitter.theme.frost", 0xF4FBFF, 0x81E5FF),
    AMBER(5, "gui.ae2s_task_submitter.theme.amber", 0xFF9329, 0xFFDB5A),
    SAKURA(6, "gui.ae2s_task_submitter.theme.sakura", 0xFF86AE, 0xFFDFB7),
    AUTO(7, "gui.ae2s_task_submitter.theme.auto", 0x453D6B, 0x254E75);

    private static final OrbitTheme[] BY_ID = new OrbitTheme[values().length];

    static {
        for (OrbitTheme theme : values()) {
            BY_ID[theme.id] = theme;
        }
    }

    private final int id;
    private final String translationKey;
    private final int swatchTop;
    private final int swatchBottom;

    OrbitTheme(int id, String translationKey, int swatchTop, int swatchBottom) {
        this.id = id;
        this.translationKey = translationKey;
        this.swatchTop = swatchTop;
        this.swatchBottom = swatchBottom;
    }

    /**
     * Looks up a saved or transmitted selection.
     *
     * @param id stable theme ID
     * @return the matching selection or {@code null} for invalid IDs
     */
    public static OrbitTheme fromId(int id) {
        return id >= 0 && id < BY_ID.length ? BY_ID[id] : null;
    }

    public int id() {
        return this.id;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public int swatchTop() {
        return this.swatchTop;
    }

    public int swatchBottom() {
        return this.swatchBottom;
    }

    /**
     * World time keeps all clients on the same palette without periodic server packets.
     *
     * @param totalWorldTime total elapsed world ticks
     * @return the fixed palette to display
     */
    public OrbitTheme displayed(long totalWorldTime) {
        return this == AUTO ? fromId((int) Math.floorMod(totalWorldTime / 240L, 7L)) : this;
    }

}
