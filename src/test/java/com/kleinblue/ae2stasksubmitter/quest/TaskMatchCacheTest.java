/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.latmod.mods.itemfilters.api.IItemFilter;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;
import com.latmod.mods.itemfilters.filters.NBTMatchingMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.oredict.OreDictionary;

import static org.assertj.core.api.Assertions.assertThat;

class TaskMatchCacheTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static ItemTask task(ItemStack target) {
        ItemTask task = new ItemTask(new Quest(null));
        task.items.add(target);
        return task;
    }

    private static ItemStack stack(Item item, int variant) {
        ItemStack stack = new ItemStack(item);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("variant", variant);
        stack.setTagCompound(tag);
        return stack;
    }

    private static AEItemKey key(int variant) {
        ItemStack stack = new ItemStack(Items.BOOK);
        CountingTag tag = new CountingTag();
        tag.setInteger("variant", variant);
        stack.setTagCompound(tag);
        return AEItemKey.of(stack);
    }

    private static int comparisons(AEItemKey key) {
        return ((CountingTag) key.getReadOnlyStack().getTagCompound()).comparisons;
    }

    @AfterEach
    void reset() {
        TaskMatchCache.clear();
    }

    @Test
    void memoizesBothDecisionsAndSeparatesTasksAndReloads() {
        ItemTask first = task(stack(Items.BOOK, 1));
        ItemTask second = task(stack(Items.BOOK, 2));
        AEItemKey candidate = key(1);
        for (int i = 0; i < 5; i++) {
            assertThat(new TaskMatchCache(first).test(candidate)).isTrue();
            assertThat(new TaskMatchCache(second).test(candidate)).isFalse();
        }
        assertThat(comparisons(candidate)).isEqualTo(2);

        TaskMatchCache.clear();
        assertThat(new TaskMatchCache(first).test(candidate)).isTrue();
        assertThat(comparisons(candidate)).isEqualTo(3);
    }

    @Test
    void handlesInPlaceEditsAndMatchingModeChanges() {
        ItemStack target = stack(Items.BOOK, 1);
        ItemTask task = task(target);
        AEItemKey candidate = key(1);
        assertThat(new TaskMatchCache(task).test(candidate)).isTrue();
        target.getTagCompound().setInteger("variant", 2);
        assertThat(new TaskMatchCache(task).test(candidate)).isFalse();
        task.nbtMode = NBTMatchingMode.IGNORE;
        assertThat(new TaskMatchCache(task).test(candidate)).isTrue();
        task.items.add(stack(Items.BOOK, 1));
        task.nbtMode = NBTMatchingMode.MATCH;
        assertThat(new TaskMatchCache(task).test(candidate)).isEqualTo(task.test(candidate.getReadOnlyStack()));
    }

    @Test
    void metadataAndWildcardsFollowFtbAcrossModes() {
        for (NBTMatchingMode mode : NBTMatchingMode.values()) {
            for (boolean ignore : new boolean[] { false, true }) {
                for (int damage : new int[] { 0, 1, OreDictionary.WILDCARD_VALUE }) {
                    ItemStack target = stack(Items.BOOK, 1);
                    target.setItemDamage(damage);
                    ItemTask task = task(target);
                    task.ignoreDamage = ignore;
                    task.nbtMode = mode;
                    for (int variant : new int[] { 1, 2 }) {
                        ItemStack stack = stack(Items.BOOK, variant);
                        stack.getTagCompound().setBoolean("extra", true);
                        AEItemKey key = AEItemKey.of(stack);
                        boolean expected = task.test(key.getReadOnlyStack());
                        assertThat(new TaskMatchCache(task).test(key)).isEqualTo(expected);
                        assertThat(new TaskMatchCache(task).test(key)).isEqualTo(expected);
                    }
                }
            }
        }
    }

    @Test
    void checksDynamicShareTagsAndFiltersEveryTime() {
        SwitchingItem item = new SwitchingItem();
        ItemTask task = task(stack(item, 1));
        AEItemKey candidate = AEItemKey.of(stack(item, 2));
        assertThat(new TaskMatchCache(task).test(candidate)).isFalse();
        item.hideTag = true;
        assertThat(new TaskMatchCache(task).test(candidate)).isTrue();

        SwitchingFilter filter = new SwitchingFilter();
        ItemTask filtered = task(new ItemStack(filter));
        assertThat(new TaskMatchCache(filtered).test(candidate)).isFalse();
        filter.accepted = true;
        assertThat(new TaskMatchCache(filtered).test(candidate)).isTrue();
    }

    @Test
    void overflowBoundsRetainedDecisionsWithoutChangingResults() {
        ItemTask task = task(stack(Items.BOOK, 0));
        AEItemKey[] keys = new AEItemKey[TaskMatchCache.CAPACITY * 2];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = key(i);
            assertThat(new TaskMatchCache(task).test(keys[i])).isEqualTo(i == 0);
        }
        int reused = 0;
        for (int i = 0; i < keys.length; i++) {
            assertThat(new TaskMatchCache(task).test(keys[i])).isEqualTo(i == 0);
            if (comparisons(keys[i]) == 1) {
                reused++;
            }
        }
        assertThat(reused).isBetween(1, TaskMatchCache.CAPACITY);
    }

    /** Count FTB's candidate comparisons without adding a counter to the production hot path. */
    private static final class CountingTag extends NBTTagCompound {

        private int comparisons;

        @Override
        public CountingTag copy() {
            CountingTag result = new CountingTag();
            result.merge(this);
            return result;
        }

        @Override
        public boolean equals(Object other) {
            this.comparisons++;
            return super.equals(other);
        }

        @Override
        public int hashCode() {
            return super.hashCode();
        }

    }

    private static final class SwitchingItem extends Item {

        private boolean hideTag;

        @Override
        public NBTTagCompound getNBTShareTag(ItemStack stack) {
            return this.hideTag ? null : stack.getTagCompound();
        }

    }

    private static final class SwitchingFilter extends Item implements ICapabilityProvider {

        private boolean accepted;

        @Override
        public ICapabilityProvider initCapabilities(ItemStack stack, NBTTagCompound nbt) {
            return this;
        }

        @Override
        public boolean hasCapability(Capability<?> capability, EnumFacing facing) {
            return capability == ItemFiltersAPI.CAPABILITY;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> capability, EnumFacing facing) {
            IItemFilter filter = candidate -> this.accepted;
            return this.hasCapability(capability, facing) ? (T) filter : null;
        }

    }

}
