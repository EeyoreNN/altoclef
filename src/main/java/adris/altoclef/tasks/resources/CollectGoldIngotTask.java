package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.container.CraftInTableTask;
import adris.altoclef.tasks.container.SmeltInBlastFurnaceTask;
import adris.altoclef.tasks.container.SmeltInFurnaceTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.PickupDroppedItemTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.*;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

public class CollectGoldIngotTask extends ResourceTask {

    private final int count;

    public CollectGoldIngotTask(int count) {
        super(Items.GOLD_INGOT, count);
        this.count = count;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBehaviour().push();
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            return new SmeltInFurnaceTask(new SmeltTarget(new ItemTarget(Items.GOLD_INGOT, count), new ItemTarget(Items.RAW_GOLD, count)));
        } else if (WorldHelper.getCurrentDimension() == Dimension.NETHER) {
            int currentIngots = mod.getItemStorage().getItemCount(Items.GOLD_INGOT);

            // Priority 1: Pick up dropped gold blocks/ingots
            if (mod.getEntityTracker().itemDropped(Items.GOLD_BLOCK)) {
                mod.log("[GoldCollect] Picking up dropped gold block");
                return new PickupDroppedItemTask(Items.GOLD_BLOCK, 1);
            }
            if (mod.getEntityTracker().itemDropped(Items.GOLD_INGOT)) {
                mod.log("[GoldCollect] Picking up dropped gold ingot");
                return new PickupDroppedItemTask(Items.GOLD_INGOT, 1);
            }

            // Priority 2: Craft gold blocks into ingots (1 block → 9 ingots, 3x3 recipe)
            int goldBlocks = mod.getItemStorage().getItemCount(Items.GOLD_BLOCK);
            if (goldBlocks > 0) {
                mod.log("[GoldCollect] Crafting " + goldBlocks + " gold blocks into " + (goldBlocks * 9) + " ingots");
                ItemTarget g = new ItemTarget(Items.GOLD_INGOT);
                CraftingRecipe recipe = CraftingRecipe.newShapedRecipe("gold_block_to_ingots", new ItemTarget[]{
                        g, null, null, null, null, null, null, null, null
                }, 9);
                // Use gold_block as input, not gold_ingot
                ItemTarget gb = new ItemTarget(Items.GOLD_BLOCK);
                CraftingRecipe blockRecipe = CraftingRecipe.newShapedRecipe("gold_ingot_from_block", new ItemTarget[]{
                        gb, null, null, null, null, null, null, null, null
                }, 9);
                return new CraftInTableTask(new RecipeTarget(Items.GOLD_INGOT, count, blockRecipe));
            }

            // Priority 3: Mine gold blocks from bastions (9 ingots each - much faster than nuggets)
            Optional<BlockPos> goldBlock = mod.getBlockScanner().getNearestBlock(
                    pos -> WorldHelper.canBreak(pos),
                    Blocks.GOLD_BLOCK
            );
            if (goldBlock.isPresent()) {
                int blocksNeeded = (int) Math.ceil((double) (count - currentIngots) / 9.0);
                mod.log("[GoldCollect] Mining gold block at " + goldBlock.get() + " (need ~" + blocksNeeded + " blocks for " + count + " ingots)");
                return new MineAndCollectTask(new ItemTarget(Items.GOLD_BLOCK, blocksNeeded), new Block[]{Blocks.GOLD_BLOCK}, MiningRequirement.IRON);
            }

            // Priority 4: Mine gilded blackstone (10% chance to drop gold nuggets, but uniquely bastion)
            // Priority 5: Mine nether gold ore for nuggets (fallback)
            int nuggs = mod.getItemStorage().getItemCount(Items.GOLD_NUGGET);
            int nuggs_needed = count * 9 - currentIngots * 9;
            if (nuggs >= nuggs_needed) {
                mod.log("[GoldCollect] Crafting " + nuggs + " nuggets into ingots");
                ItemTarget n = new ItemTarget(Items.GOLD_NUGGET);
                CraftingRecipe recipe = CraftingRecipe.newShapedRecipe("gold_ingot", new ItemTarget[]{
                        n, n, n, n, n, n, n, n, n
                }, 1);
                return new CraftInTableTask(new RecipeTarget(Items.GOLD_INGOT, count, recipe));
            }
            mod.log("[GoldCollect] Mining nether gold ore for nuggets (fallback)");
            return new MineAndCollectTask(new ItemTarget(Items.GOLD_NUGGET, count * 9), new Block[]{Blocks.NETHER_GOLD_ORE}, MiningRequirement.WOOD);
        } else {
            return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
        }
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectGoldIngotTask && ((CollectGoldIngotTask) other).count == count;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + count + " gold.";
    }
}
