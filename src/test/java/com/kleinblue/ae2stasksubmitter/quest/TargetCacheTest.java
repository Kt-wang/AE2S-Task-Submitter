/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import com.feed_the_beast.ftbquests.quest.Quest;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.kleinblue.ae2stasksubmitter.storage.InventorySearch;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;
import com.latmod.mods.itemfilters.filters.OreDictionaryFilter;
import com.latmod.mods.itemfilters.item.ItemFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.oredict.OreDictionary;

import static org.assertj.core.api.Assertions.assertThat;

class TargetCacheTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    // Use Forge's built-in ore names and local filter stacks only. No test writes to either registry.
    private static ItemStack ore(String name) {
        ItemStack stack = new ItemStack(new ItemFilter());
        OreDictionaryFilter filter = new OreDictionaryFilter();
        filter.setValue(name);
        ((ItemFilter.ItemFilterData) ItemFiltersAPI.getFilter(stack)).filter = filter;
        return stack;
    }

    @AfterEach
    void reset() {
        TargetCache.clear();
    }

    @Test
    void wildcardAndExplicitAlternativesShareOneGroupWithoutDoubleCounting() {
        ItemTask task = new ItemTask(new Quest(null));
        ItemStack lapis = new ItemStack(Items.DYE, 1, 4);
        task.items.add(ore("dye"));
        task.items.add(lapis);
        task.items.add(ore("gemLapis"));
        task.items.add(ore("ingotGold"));
        var targets = TargetCache.get(task);
        assertThat(targets.filtered()).isFalse();
        assertThat(targets.exact()).containsExactly(AEItemKey.of(lapis));
        assertThat(targets.groups()).extracting(AEItemKey::getPrimaryKey).containsExactly(Items.DYE, Items.GOLD_INGOT);

        ItemStack tagged = new ItemStack(Items.DYE, 1, 7);
        tagged.setTagCompound(new NBTTagCompound());
        tagged.getTagCompound().setInteger("variant", 42);
        KeyCounter inventory = KeyCounter.saturating();
        inventory.add(AEItemKey.of(lapis), 1);
        inventory.add(AEItemKey.of(tagged), 1);
        inventory.add(AEItemKey.of(Items.GOLD_INGOT), 1);
        inventory.add(AEItemKey.of(Items.BOOK), 64);
        var search = new InventorySearch();
        search.start(inventory, targets, key -> task.test(key.getReadOnlyStack()), 4, 16, Long.MAX_VALUE);
        assertThat(search.ready()).isFalse();
        assertThat(search.checked()).isEqualTo(3);
        assertThat(search.matched()).hasSize(3).doesNotHaveDuplicates();
    }

    @Test
    void taskPredicateStillRejectsWrongMetadataInAnOreGroup() {
        ItemTask task = new ItemTask(new Quest(null));
        task.items.add(ore("gemLapis"));
        var targets = TargetCache.get(task);
        assertThat(targets.filtered()).isFalse();
        assertThat(targets.exact()).isEmpty();
        KeyCounter inventory = KeyCounter.saturating();
        inventory.add(AEItemKey.of(new ItemStack(Items.DYE, 1, 1)), 64);
        var search = new InventorySearch();
        search.start(inventory, targets, key -> task.test(key.getReadOnlyStack()), 1, 16, Long.MAX_VALUE);
        assertThat(search.checked()).isOne();
        assertThat(search.ready()).isFalse();
    }

    @Test
    void lateOreRegistrationInvalidatesTheSameTaskOnItsNextLookup() {
        ItemTask task = new ItemTask(new Quest(null));
        task.items.add(ore("gemLapis"));
        var original = TargetCache.get(task);
        assertThat(TargetCache.get(task)).isSameAs(original);
        TargetCache.onOreRegistered(new OreDictionary.OreRegisterEvent("gemLapis", new ItemStack(Items.DYE, 1, 4)));
        var rebuilt = TargetCache.get(task);
        assertThat(rebuilt).isNotSameAs(original);
        assertThat(TargetCache.get(task)).isSameAs(rebuilt);
    }

    @Test
    void unknownOrEmptyAlternativeFallsBackAndRefreshRebuildsThePlan() {
        String missing = "ae2sTaskSubmitterUnregisteredOre";
        for (ItemStack fallback : new ItemStack[] { ore(""), ore(missing), new ItemStack(new ItemFilter()) }) {
            ItemTask task = new ItemTask(new Quest(null));
            task.items.add(ore("gemLapis"));
            task.items.add(fallback);
            task.items.add(new ItemStack(Items.APPLE));
            var targets = TargetCache.get(task);
            assertThat(targets.filtered()).isTrue();
            assertThat(targets.exact()).containsExactly(AEItemKey.of(Items.APPLE));
            assertThat(targets.groups()).isEmpty();
            task.items.remove(fallback);
            TargetCache.clear();
            assertThat(TargetCache.get(task).filtered()).isFalse();
        }
        assertThat(OreDictionary.doesOreNameExist(missing)).isFalse();
    }

}
