/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import com.feed_the_beast.ftbquests.events.ObjectCompletedEvent;
import com.feed_the_beast.ftbquests.quest.task.TaskData;
import com.kleinblue.ae2stasksubmitter.Tags;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * A repeatable quest can award its last reward and reset the task inside addProgress. FTB posts the task
 * completion before running that callback. Observe only the submitting thread, task and team while writing progress.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class SubmissionReceipt implements AutoCloseable {

    private static final ThreadLocal<SubmissionReceipt> ACTIVE = new ThreadLocal<>();

    private final TaskData<?> data;
    private final SubmissionReceipt previous;

    private boolean completed;

    public SubmissionReceipt(TaskData<?> data) {
        this.data = data;
        this.previous = ACTIVE.get();
        ACTIVE.set(this);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCompleted(ObjectCompletedEvent.TaskEvent event) {
        SubmissionReceipt receipt = ACTIVE.get();
        if (receipt != null && receipt.data.task == event.getTask() && receipt.data.data == event.getData()) {
            receipt.completed = true;
        }
    }

    public boolean confirmed(long goal) {
        return this.completed || this.data.progress >= goal;
    }

    @Override
    public void close() {
        if (this.previous == null) {
            ACTIVE.remove();
        } else {
            ACTIVE.set(this.previous);
        }
    }

}
