/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InventorySearchTest {

    private final InventorySearch search = new InventorySearch();
    private final KeyCounter inventory = KeyCounter.saturating();

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    static AEItemKey variant(int id) {
        ItemStack stack = new ItemStack(Items.BOOK);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("variant", id);
        stack.setTagCompound(tag);
        return AEItemKey.of(stack);
    }

    @Test
    void exactHitSkipsAllOtherVariants() {
        AEItemKey exact = variant(0);
        for (int i = 0; i < 1000; i++) {
            this.inventory.add(variant(i), 64);
        }
        this.search.start(this.inventory, InventorySearch.Targets.of(List.of(exact), false), key -> true, 64, 8,
            Long.MAX_VALUE
        );
        assertThat(this.search.matched()).containsExactly(exact);
        assertThat(this.search.checked()).isOne();
        assertThat(this.search.pending()).isFalse();
    }

    @Test
    void overlappingTargetsDoNotMultiplyStockAndNewVariantsAreVisibleImmediately() {
        AEItemKey first = variant(0);
        AEItemKey second = variant(1);
        var targets = InventorySearch.Targets.of(List.of(first, second, first), false);
        this.inventory.add(first, 32);
        this.inventory.add(second, 31);
        this.inventory.add(AEItemKey.of(Items.APPLE), 500);
        this.search.start(this.inventory, targets, key -> true, 64, 16, Long.MAX_VALUE);
        assertThat(this.search.ready()).isFalse();
        assertThat(this.search.checked()).isEqualTo(2);

        this.inventory.remove(second);
        this.inventory.add(variant(2), Long.MAX_VALUE);
        this.search.start(this.inventory, targets, key -> true, Long.MAX_VALUE, 16, Long.MAX_VALUE);
        assertThat(this.search.ready()).isTrue();
        assertThat(this.search.matched()).containsExactly(first, variant(2));
    }

    @Test
    void filterResumesWithoutBorrowingALiveIterator() {
        for (int i = 0; i < 100; i++) {
            this.inventory.add(variant(i), 1);
        }
        var targets = InventorySearch.Targets.of(List.of(variant(1)), true);
        this.search.start(this.inventory, targets, key -> true, 101, 8, Long.MAX_VALUE);
        assertThat(this.search.pending()).isTrue();
        assertThat(this.search.checked()).isEqualTo(8);
        this.inventory.add(variant(100), 1);
        while (this.search.pending()) {
            this.search.resume(this.inventory, 8, Long.MAX_VALUE);
            assertThat(this.search.checked()).isBetween(1, 8);
        }
        assertThat(this.search.matched()).hasSize(100).doesNotHaveDuplicates();
        assertThat(this.search.ready()).isFalse();
        this.search.start(this.inventory, targets, key -> true, 101, 256, Long.MAX_VALUE);
        assertThat(this.search.ready()).isTrue();
    }

    @Test
    void fastPathYieldsWithoutKeepingASecondInventory() {
        for (int i = 0; i < 1000; i++) {
            this.inventory.add(variant(i), 1);
        }
        var targets = InventorySearch.Targets.of(List.of(variant(0)), false);
        this.search.start(this.inventory, targets, key -> false, 1L, 32, Long.MAX_VALUE, InventorySearch.Mode.FAST);
        assertThat(this.search.checked()).isEqualTo(32);
        assertThat(this.search.overflow()).isTrue();
        assertThat(this.search.pending()).isFalse();
        this.search.start(this.inventory, targets, key -> true, 1L, 32, Long.MAX_VALUE, InventorySearch.Mode.FAST);
        assertThat(this.search.overflow()).isFalse();
        assertThat(this.search.ready()).isTrue();
    }

    @Test
    void alternateMatchesAreRetainedWhenThePreferredKeyCannotBeExtracted() {
        this.inventory.add(variant(0), 128L);
        this.inventory.add(variant(1), 64L);
        var targets = InventorySearch.Targets.of(List.of(variant(0)), false);
        this.search.start(this.inventory, targets, key -> true, 64L, 1, Long.MAX_VALUE, InventorySearch.Mode.ALL_MATCHES
        );
        assertThat(this.search.pending()).isTrue();
        this.search.resume(this.inventory, 1, Long.MAX_VALUE);
        assertThat(this.search.pending()).isFalse();
        assertThat(this.search.matched()).containsExactly(variant(0), variant(1));
    }

}
