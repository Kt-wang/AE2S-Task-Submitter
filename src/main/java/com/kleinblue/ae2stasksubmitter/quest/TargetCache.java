/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter.quest;

import ae2.api.stacks.AEItemKey;
import com.feed_the_beast.ftbquests.quest.task.ItemTask;
import com.kleinblue.ae2stasksubmitter.Tags;
import com.kleinblue.ae2stasksubmitter.storage.InventorySearch;
import com.latmod.mods.itemfilters.api.ItemFiltersAPI;
import com.latmod.mods.itemfilters.filters.OreDictionaryFilter;
import com.latmod.mods.itemfilters.item.ItemFilter;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.oredict.OreDictionary;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Server-thread cache of candidate keys, rebuilt with the quest list. ItemTask.test decides actual matches. */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class TargetCache {

    private static final Map<ItemTask, InventorySearch.Targets> CACHE = new IdentityHashMap<>();

    private static volatile boolean oresChanged;

    private TargetCache() { }

    @SubscribeEvent
    public static void onOreRegistered(OreDictionary.OreRegisterEvent event) {
        // Registration can happen off the server thread. Only the next server lookup touches our maps.
        oresChanged = true;
    }

    static void clear() {
        oresChanged = false;
        CACHE.clear();
    }

    public static InventorySearch.Targets get(ItemTask task) {
        if (oresChanged) {
            clear();
        }
        return CACHE.computeIfAbsent(task, TargetCache::build);
    }

    private static InventorySearch.Targets build(ItemTask task) {
        List<AEItemKey> keys = new ArrayList<>();
        Map<Item, ItemStack> ores = null;
        boolean filtered = false;
        for (ItemStack stack : task.items) {
            if (stack.isEmpty()) {
                continue;
            }
            if (ItemFiltersAPI.isFilter(stack)) {
                // Task entries are alternatives. A single unknown predicate requires the full search.
                if (!filtered) {
                    if (ores == null) {
                        ores = new LinkedHashMap<>();
                    }
                    filtered = !collectOreGroups(stack, ores);
                }
            } else {
                AEItemKey key = AEItemKey.of(stack);
                if (key != null) {
                    keys.add(key);
                }
            }
        }
        if (filtered || ores == null) {
            return InventorySearch.Targets.of(keys, filtered);
        }

        // Keep only explicit task items in the exact pass. Ore entries (including wildcards) identify
        // primary groups, so all damage and NBT variants reach the task predicate exactly once.
        var exact = new LinkedHashSet<>(keys);
        for (ItemStack representative : ores.values()) {
            keys.add(AEItemKey.of(representative));
        }
        return new InventorySearch.Targets(exact, InventorySearch.Targets.of(keys, false).groups(), false);
    }

    private static boolean collectOreGroups(ItemStack stack, Map<Item, ItemStack> ores) {
        if (!(ItemFiltersAPI.getFilter(stack) instanceof ItemFilter.ItemFilterData data) ||
            data.getClass() != ItemFilter.ItemFilterData.class ||
            !(data.filter instanceof OreDictionaryFilter ore) ||
            ore.getClass() != OreDictionaryFilter.class) {
            return false;
        }
        String name = ore.getValue();
        if (name == null || name.isEmpty()) {
            return false;
        }
        List<ItemStack> members = OreDictionary.getOres(name, false);
        for (ItemStack member : members) {
            if (member.isEmpty()) {
                return false;
            }
            ores.putIfAbsent(member.getItem(), member);
        }
        return !members.isEmpty();
    }

}
