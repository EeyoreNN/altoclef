package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.container.LootContainerTask;
import adris.altoclef.tasks.misc.EquipArmorTask;
import adris.altoclef.tasks.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Optional;

/**
 * Raids a bastion remnant for gold and ender pearls via piglin bartering.
 *
 * Strategy:
 * 1. Equip golden helmet to prevent piglin aggro
 * 2. Mine gold blocks (9 ingots each) for trading material
 * 3. Loot bastion chests for pearls, gold, and other valuables
 * 4. Trade gold ingots with piglins for ender pearls
 *
 * All steps are logged with [Bastion] prefix and elapsed times for profiling.
 */
public class RaidBastionTask extends ResourceTask {

    // Blocks that indicate a bastion remnant
    public static final Block[] BASTION_INDICATOR_BLOCKS = new Block[]{
            Blocks.GILDED_BLACKSTONE,
            Blocks.POLISHED_BLACKSTONE_BRICKS,
            Blocks.GOLD_BLOCK
    };

    // Blocks to search for when looking for bastions (broader net)
    public static final Block[] BASTION_SEARCH_BLOCKS = new Block[]{
            Blocks.GILDED_BLACKSTONE,
            Blocks.POLISHED_BLACKSTONE_BRICKS,
            Blocks.GOLD_BLOCK,
            Blocks.POLISHED_BLACKSTONE,
            Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS
    };

    private static final int GOLD_INGOT_BUFFER = 32;

    // Items worth looting from bastion chests
    private static final List<Item> BASTION_LOOT_TARGETS = List.of(
            Items.ENDER_PEARL, Items.GOLD_INGOT, Items.GOLD_BLOCK,
            Items.IRON_INGOT, Items.DIAMOND, Items.OBSIDIAN,
            Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE,
            Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS,
            Items.SPECTRAL_ARROW, Items.ARROW, Items.STRING,
            Items.IRON_NUGGET, Items.GOLD_NUGGET, Items.CRYING_OBSIDIAN
    );

    private final int pearlTarget;
    private final TradeWithPiglinsTask tradeTask;
    private boolean minedEnoughGold = false;
    private long startTimeMs;
    private long lastPhaseTimeMs;
    private String lastPhase = "";
    private int goldBlocksMined = 0;
    private int pearlsObtained = 0;
    private int chestsLooted = 0;
    private int tradesCompleted = 0;

    public RaidBastionTask(int pearlTarget) {
        super(Items.ENDER_PEARL, pearlTarget);
        this.pearlTarget = pearlTarget;
        this.tradeTask = new TradeWithPiglinsTask(GOLD_INGOT_BUFFER, Items.ENDER_PEARL, pearlTarget);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        startTimeMs = System.currentTimeMillis();
        lastPhaseTimeMs = startTimeMs;
        mod.log("[Bastion] === BASTION RAID STARTED === Target: " + pearlTarget + " ender pearls");
        mod.log("[Bastion] Strategy: Mine gold blocks -> Trade with piglins -> Loot chests");
    }

    private void logPhaseChange(AltoClef mod, String newPhase) {
        long now = System.currentTimeMillis();
        long elapsed = now - startTimeMs;
        long phaseTime = now - lastPhaseTimeMs;
        if (!newPhase.equals(lastPhase)) {
            if (!lastPhase.isEmpty()) {
                mod.log(String.format("[Bastion] [%ds] Phase '%s' took %.1fs",
                        elapsed / 1000, lastPhase, phaseTime / 1000.0));
            }
            mod.log(String.format("[Bastion] [%ds] -> %s", elapsed / 1000, newPhase));
            lastPhase = newPhase;
            lastPhaseTimeMs = now;
        }
    }

    private void logStatus(AltoClef mod) {
        int pearls = mod.getItemStorage().getItemCount(Items.ENDER_PEARL);
        int gold = mod.getItemStorage().getItemCount(Items.GOLD_INGOT);
        int goldBlocks = mod.getItemStorage().getItemCount(Items.GOLD_BLOCK);
        long elapsed = (System.currentTimeMillis() - startTimeMs) / 1000;
        mod.log(String.format("[Bastion] [%ds] Status: %d/%d pearls | %d gold ingots | %d gold blocks | %d blocks mined | %d chests looted",
                elapsed, pearls, pearlTarget, gold, goldBlocks, goldBlocksMined, chestsLooted));
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        int currentPearls = mod.getItemStorage().getItemCount(Items.ENDER_PEARL);

        // Track pearl gains
        if (currentPearls > pearlsObtained) {
            int gained = currentPearls - pearlsObtained;
            pearlsObtained = currentPearls;
            long elapsed = (System.currentTimeMillis() - startTimeMs) / 1000;
            mod.log(String.format("[Bastion] [%ds] +%d ender pearl(s)! Total: %d/%d",
                    elapsed, gained, currentPearls, pearlTarget));
        }

        // Priority 0: Pick up dropped ender pearls
        if (mod.getEntityTracker().itemDropped(Items.ENDER_PEARL)) {
            logPhaseChange(mod, "Picking up dropped ender pearls");
            return new PickupDroppedItemTask(Items.ENDER_PEARL, 1);
        }

        // Priority 1: Equip golden helmet (prevents piglin aggro)
        if (!StorageHelper.isArmorEquipped(Items.GOLDEN_HELMET)) {
            if (mod.getItemStorage().hasItem(Items.GOLDEN_HELMET)) {
                logPhaseChange(mod, "Equipping golden helmet");
                return new EquipArmorTask(Items.GOLDEN_HELMET);
            }
        }

        // Priority 2: Pick up dropped gold
        if (mod.getEntityTracker().itemDropped(Items.GOLD_INGOT)) {
            logPhaseChange(mod, "Picking up dropped gold ingots");
            return new PickupDroppedItemTask(Items.GOLD_INGOT, 1);
        }
        if (mod.getEntityTracker().itemDropped(Items.GOLD_BLOCK)) {
            logPhaseChange(mod, "Picking up dropped gold blocks");
            return new PickupDroppedItemTask(Items.GOLD_BLOCK, 1);
        }

        // Priority 3: Mine gold blocks for trading material
        int currentGold = mod.getItemStorage().getItemCount(Items.GOLD_INGOT)
                + mod.getItemStorage().getItemCount(Items.GOLD_BLOCK) * 9;

        if (!minedEnoughGold && currentGold < GOLD_INGOT_BUFFER) {
            Optional<BlockPos> goldBlock = mod.getBlockScanner().getNearestBlock(
                    pos -> WorldHelper.canBreak(pos),
                    Blocks.GOLD_BLOCK
            );

            if (goldBlock.isPresent()) {
                logPhaseChange(mod, "Mining gold block at " + goldBlock.get());
                goldBlocksMined++;
                return new DestroyBlockTask(goldBlock.get());
            } else {
                if (currentGold > 0) {
                    minedEnoughGold = true;
                    long elapsed = (System.currentTimeMillis() - startTimeMs) / 1000;
                    mod.log(String.format("[Bastion] [%ds] Gold mining complete: %d blocks mined, %d effective ingots",
                            elapsed, goldBlocksMined, currentGold));
                }
            }
        } else if (!minedEnoughGold) {
            minedEnoughGold = true;
        }

        // Priority 4: Loot nearby chests (we're already in a bastion area)
        boolean inBastionArea = mod.getBlockScanner().anyFound(BASTION_INDICATOR_BLOCKS);
        if (inBastionArea) {
            Optional<BlockPos> chest = mod.getBlockScanner().getNearestBlock(
                    pos -> !mod.getBlockScanner().isUnreachable(pos),
                    Blocks.CHEST
            );

            if (chest.isPresent()) {
                logPhaseChange(mod, "Looting bastion chest at " + chest.get());
                chestsLooted++;
                return new LootContainerTask(chest.get(), BASTION_LOOT_TARGETS);
            }
        }

        // Priority 5: Trade with piglins for ender pearls
        if (mod.getItemStorage().hasItem(Items.GOLD_INGOT)) {
            boolean piglinsNearby = mod.getEntityTracker().entityFound(PiglinEntity.class);
            logPhaseChange(mod, "Trading with piglins" + (piglinsNearby ? "" : " (searching for piglins...)"));
            logStatus(mod);
            return tradeTask;
        }

        // Fallback: Wander to find more gold or piglins
        logPhaseChange(mod, "Wandering - searching for gold/piglins");
        logStatus(mod);
        return new TimeoutWanderTask(false);
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        long totalTime = (System.currentTimeMillis() - startTimeMs) / 1000;
        int finalPearls = mod.getItemStorage().getItemCount(Items.ENDER_PEARL);
        mod.log("[Bastion] === BASTION RAID ENDED ===");
        mod.log(String.format("[Bastion] Total time: %ds | Pearls: %d/%d | Gold blocks mined: %d | Chests looted: %d",
                totalTime, finalPearls, pearlTarget, goldBlocksMined, chestsLooted));
        if (totalTime > 0 && finalPearls > 0) {
            mod.log(String.format("[Bastion] Efficiency: %.1f seconds per pearl",
                    (double) totalTime / finalPearls));
        }
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof RaidBastionTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Raiding Bastion for Ender Pearls";
    }
}
