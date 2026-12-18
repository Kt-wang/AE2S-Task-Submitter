/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.storage;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import ae2.me.service.StorageService;
import com.kleinblue.ae2stasksubmitter.quest.ConsumePolicy;
import com.kleinblue.ae2stasksubmitter.quest.SubmissionPlan;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.ITextComponent;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NetworkPaymentTest {

    private final NetworkPayment payment = new NetworkPayment();
    private final Store store = new Store();
    private final List<AEItemKey> keys = List.of(this.store.key);

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void synchronousDeltasAreCountedOnce() {
        StorageService service = new StorageService(null);
        service.addGlobalStorageProvider(mounts -> mounts.mount(this.store));
        KeyCounter cache = service.getCachedInventory();
        var network = service.getInventory();
        var search = new InventorySearch();
        var targets = InventorySearch.Targets.of(this.keys, false);
        for (long expected : new long[] { 64L, 0L }) {
            search.start(cache, targets, key -> true, 64, 32, Long.MAX_VALUE);
            assertThat(search.ready()).isTrue();
            SubmissionPlan plan = this.payment.verify(search.matched(), 64, network, null);
            assertThat(plan).isNotNull();
            assertThat(this.payment.take(this.keys, plan, network, null)).isTrue();
            this.payment.commit();
            assertThat(cache.get(this.store.key)).isEqualTo(expected);
            assertThat(this.store.quantity).isEqualTo(expected);
        }
    }

    @Test
    void sixPreviouslySeenAndThreeInStorageCannotPassANineItemDetection() {
        long before = 6;
        long goal = 9;
        var search = new InventorySearch();
        var targets = InventorySearch.Targets.of(this.keys, false);
        KeyCounter inventory = KeyCounter.saturating();
        this.store.quantity = 3;
        inventory.add(this.store.key, 3);
        long full = ConsumePolicy.requiredStock(false, goal, before);
        search.start(inventory, targets, key -> true, full, 512, Long.MAX_VALUE);
        assertThat(search.ready()).isFalse();
        long balance = ConsumePolicy.requiredStock(true, goal, before);
        assertThat(this.payment.verify(this.keys, balance, this.store, null).take(0)).isEqualTo(3);

        inventory.add(this.store.key, 6);
        search.start(inventory, targets, key -> true, full, 512, Long.MAX_VALUE);
        assertThat(search.ready()).isTrue();
        assertThat(this.payment.canExtract(search.matched(), full, this.store, null)).isFalse();
        this.store.quantity = 9;
        assertThat(this.payment.canExtract(search.matched(), full, this.store, null)).isTrue();
        assertThat(this.store.withdrawals).isZero();
    }

    @Test
    void hugeQuantitiesCostOneCallPerKeyAndRoundTripAsLongs() {
        long quantity = 5_000_000_000L;
        this.store.quantity = quantity;
        for (long requested : new long[] { 10_000_000L, 100_000_000L, quantity }) {
            int previous = this.store.simulations;
            assertThat(this.payment.canExtract(this.keys, requested, this.store, null)).isTrue();
            assertThat(this.store.simulations).isEqualTo(previous + 1);
            assertThat(this.store.quantity).isEqualTo(quantity);
            var plan = this.payment.verify(this.keys, requested, this.store, null);
            assertThat(plan.take(0)).isEqualTo(requested);
            assertThat(this.payment.take(this.keys, plan, this.store, null)).isTrue();
            assertThat(this.store.quantity).isEqualTo(quantity - requested);
            this.payment.commit();
            this.store.quantity = quantity;
        }
        assertThat(this.store.withdrawals).isEqualTo(3);
        assertThat(this.payment.canExtract(this.keys, quantity + 1, this.store, null)).isFalse();
        var plan = this.payment.verify(this.keys, quantity, this.store, null);
        this.store.maximumExtraction = quantity - 1;
        assertThat(this.payment.take(this.keys, plan, this.store, null)).isFalse();
        NBTTagCompound save = new NBTTagCompound();
        this.payment.write(save);
        NetworkPayment restored = new NetworkPayment();
        restored.read(save);
        restored.refund(this.store, null, Long.MAX_VALUE);
        assertThat(this.store.quantity).isEqualTo(quantity);
        assertThat(restored.pending()).isFalse();
    }

    @Test
    void detectionAndPaymentSeeTheSameAvailabilityForMultipleKeys() {
        var keys = List.of(AEItemKey.of(Items.BOOK), this.store.key);
        this.store.quantity = Long.MAX_VALUE;
        assertThat(this.payment.canExtract(keys, Long.MAX_VALUE, this.store, null)).isTrue();
        var plan = this.payment.verify(keys, Long.MAX_VALUE, this.store, null);
        assertThat(plan.take(0)).isZero();
        assertThat(plan.take(1)).isEqualTo(Long.MAX_VALUE);
        this.store.quantity--;
        assertThat(this.payment.canExtract(keys, Long.MAX_VALUE, this.store, null)).isFalse();
        assertThat(this.payment.verify(keys, Long.MAX_VALUE, this.store, null)).isNull();
        assertThat(this.store.withdrawals).isZero();
    }

    @Test
    void staleOrInaccessibleStockCannotPassDetection() {
        this.store.quantity = 12;
        assertThat(this.payment.verify(this.keys, 64, this.store, null)).isNull();
        assertThat(this.payment.verify(this.keys, 12, this.store, null)).isNotNull();
        assertThat(this.store.quantity).isEqualTo(12L);
        assertThat(this.store.withdrawals).isZero();
    }

    @Test
    void partialRefundSurvivesNbtAndDoesNotDuplicateItems() {
        SubmissionPlan plan = this.payment.verify(this.keys, 100, this.store, null);
        this.store.maximumExtraction = 60;
        assertThat(this.payment.take(this.keys, plan, this.store, null)).isFalse();
        this.store.maximumInsertion = 15;
        this.payment.refund(this.store, null, Long.MAX_VALUE);
        assertThat(this.payment.pending()).isTrue();
        assertThat(this.store.quantity).isEqualTo(83L);

        NBTTagCompound saved = new NBTTagCompound();
        this.payment.write(saved);
        NetworkPayment restored = new NetworkPayment();
        restored.read(saved);
        this.store.maximumInsertion = Long.MAX_VALUE;
        restored.refund(this.store, null, Long.MAX_VALUE);
        restored.refund(this.store, null, Long.MAX_VALUE);
        assertThat(restored.pending()).isFalse();
        assertThat(this.store.quantity).isEqualTo(128L);
    }

    @Test
    void throwingStoreDoesNotErasePendingReturns() {
        var plan = this.payment.verify(this.keys, 64, this.store, null);
        assertThat(this.payment.take(this.keys, plan, this.store, null)).isTrue();
        this.store.failInsert = true;
        assertThatThrownBy(() -> this.payment.refund(this.store, null, Long.MAX_VALUE
        )).isInstanceOf(IllegalStateException.class);
        assertThat(this.payment.pending()).isTrue();
        this.store.failInsert = false;
        this.payment.refund(this.store, null, Long.MAX_VALUE);
        assertThat(this.store.quantity).isEqualTo(128L);
    }

    private static final class Store implements MEStorageMonitor {

        private final AEItemKey key = AEItemKey.of(Items.APPLE);

        private long quantity = 128;
        private long maximumInsertion = Long.MAX_VALUE;
        private long maximumExtraction = Long.MAX_VALUE;
        private int withdrawals;
        private int simulations;
        private boolean failInsert;
        private MEStorageChangeListener listener;
        private Object token;

        @Override
        public void addListener(MEStorageChangeListener listener, Object token) {
            this.listener = listener;
            this.token = token;
        }

        @Override
        public void removeListener(MEStorageChangeListener listener) {
            this.listener = null;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            out.add(this.key, this.quantity);
        }

        @Override
        public ITextComponent getDescription() {
            return null;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            long found = this.key.equals(key) ? Math.min(amount, Math.min(this.maximumExtraction, this.quantity)) : 0;
            if (mode == Actionable.MODULATE) {
                this.withdrawals++;
                this.quantity -= found;
                if (this.listener != null && this.listener.isValid(this.token)) {
                    this.listener.onStackChange(key, -found);
                }
            } else {
                this.simulations++;
            }
            return found;
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (this.failInsert) {
                throw new IllegalStateException("storage offline");
            }
            long returned = this.key.equals(key) ? Math.min(this.maximumInsertion, amount) : 0;
            this.quantity += returned;
            return returned;
        }

    }

}
