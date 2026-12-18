/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import com.kleinblue.ae2stasksubmitter.block.BlockAstralFrame;
import com.kleinblue.ae2stasksubmitter.block.BlockTaskSubmitter;

public final class ModBlocks {

    public static final BlockTaskSubmitter TASK_SUBMITTER = new BlockTaskSubmitter();
    public static final BlockAstralFrame ASTRAL_FRAME = new BlockAstralFrame("astral_frame", 0);
    public static final BlockAstralFrame ASTRAL_FRAME_MIDDLE = new BlockAstralFrame("astral_frame_middle", 1);
    public static final BlockAstralFrame ASTRAL_FRAME_TOP = new BlockAstralFrame("astral_frame_top", 2);

    private ModBlocks() { }

}
