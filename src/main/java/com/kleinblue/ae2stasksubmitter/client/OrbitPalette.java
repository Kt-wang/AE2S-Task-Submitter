/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.client;

import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;

/** Each set matches the light swatches and ring UVs in the corresponding prism Blockbench project. */
final class OrbitPalette {

    private static final int[] DEFAULT_BANDS = { 2, 4, 1, 5, 4, 5 };
    private static final OrbitPalette[] PALETTES = {
        new OrbitPalette(OrbitTheme.GILDED, 0x6BAAFF, 0xFFB343, 0xFFD17A, new int[] { 3, 4, 1, 6, 5, 6 }, 0x193F9B,
            0x4789FF, 0x659DFF, 0xFFB339, 0xFFEDB3, 0xFFCA5A, 0x8DF2FF, 0xB6DCFF, 0x152545, 0xD0DEFF, 0x859ACA, 0xFFFCDD
        ),
        new OrbitPalette(OrbitTheme.NEBULA, 0xB783FF, 0xFF8EFA, 0x5AE6FF, new int[] { 1, 4, 2, 5, 3, 5 }, 0x3F1576,
            0x9053FE, 0xBB96FF, 0xEC7EFF, 0xFFD2FF, 0x61E8FF, 0x8BFFFF, 0xADC8FF, 0x201D3C, 0xDEDCFF, 0x9791BF, 0xFFF7FF
        ),
        new OrbitPalette(OrbitTheme.JADE, 0x18DCAF, 0xC6FF80, 0x3EFFDA, DEFAULT_BANDS, 0x044D65, 0x00A78C, 0x2AFBBA,
            0xD3FF80, 0xEAFFB0, 0x43FFD2, 0xB1FFF8, 0x65EAFF, 0x102D3A, 0xCBEFEE, 0x699895, 0xF5FFDE
        ),
        new OrbitPalette(OrbitTheme.CORONA, 0xFF375E, 0xFF973E, 0xFF6153, DEFAULT_BANDS, 0x6D103D, 0xF82254, 0xFF4E6D,
            0xFF9029, 0xFFDB93, 0xFF6042, 0xFFABD9, 0xFF9DAC, 0x391428, 0xFFE2DF, 0xB78295, 0xFFECD4
        ),
        new OrbitPalette(OrbitTheme.FROST, 0xBFE5FF, 0x81E5FF, 0xEFFAFF, DEFAULT_BANDS, 0x24354B, 0x7894B7, 0xBFE5FF,
            0x81E5FF, 0xE6FCFF, 0xEFFAFF, 0xA6F4FF, 0xDBE7FF, 0x182338, 0xE3F4FF, 0x909FB5, 0xFFFFFF
        ),
        new OrbitPalette(OrbitTheme.AMBER, 0xF5AB29, 0xFFC433, 0xFF9329, DEFAULT_BANDS, 0x431A07, 0xC2640D, 0xF5AB29,
            0xFFC433, 0xFFF2AE, 0xFF9329, 0xFFD371, 0xFFDB98, 0x291A16, 0xFFE7BF, 0xAD8051, 0xFFF9DC
        ),
        new OrbitPalette(OrbitTheme.SAKURA, 0xFF94BE, 0xFF86AE, 0xFFD3AA, DEFAULT_BANDS, 0x71254E, 0xDF5792, 0xFF94BE,
            0xFF86AE, 0xFFE4D2, 0xFFD3AA, 0xFFE5F2, 0xFFB3D3, 0x341D35, 0xFFE4ED, 0xBD8CA7, 0xFFF9F4
        )
    };

    private final float u;
    private final float v;
    private final int rim;
    private final int hot;
    private final int wire;
    private final int[] bands;
    private final int[] colors;

    private OrbitPalette(OrbitTheme theme, int rim, int hot, int wire, int[] bands, int... colors) {
        this.u = (theme.id() & 1) * 0.5F;
        this.v = (theme.id() >> 1) * 0.25F;
        this.rim = rim;
        this.hot = hot;
        this.wire = wire;
        this.bands = bands;
        this.colors = colors;
    }

    static OrbitPalette of(OrbitTheme theme) {
        return PALETTES[theme == OrbitTheme.AUTO ? OrbitTheme.NEBULA.id() : theme.id()];
    }

    // Only the top 512 x 256 texels of each 512-square planet sheet contain faces.
    float atlasU(float local) {
        return this.u + local * 0.5F;
    }

    float atlasV(float local) {
        return this.v + local * 0.5F;
    }

    int rim() {
        return this.rim;
    }

    int hot() {
        return this.hot;
    }

    int wire() {
        return this.wire;
    }

    int color(int index) {
        return this.colors[index];
    }

    int band(int index) {
        return this.colors[this.bands[index]];
    }

}
