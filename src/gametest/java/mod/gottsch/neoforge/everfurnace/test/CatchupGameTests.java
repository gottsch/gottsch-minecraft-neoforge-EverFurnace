package mod.gottsch.neoforge.everfurnace.test;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Dynamic;
import io.netty.channel.embedded.EmbeddedChannel;
import mod.gottsch.neoforge.everfurnace.core.EverFurnace;
import mod.gottsch.neoforge.everfurnace.core.furnace.IEverFurnaceBlockEntity;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Catch-up on real blocks, through the mixins. Run with {@code ./gradlew runGameTestServer}.
 *
 * <p>Each test ticks a block once so it starts, backdates its last tick, then ticks it once more, as the first tick
 * after a chunk loads would.
 *
 * @author Mark Gottschling on 12/12/2026
 */
@EventBusSubscriber(modid = EverFurnace.MODID)
public final class CatchupGameTests {

    private static final BlockPos POS = BlockPos.ZERO;
    private static final int DATA_VERSION_1_21_1 = 3955;
    private static final String LAST_GAME_TIME = "everfurnace_lastGameTime";
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();

    static {
        TESTS.put("furnace_cooks", CatchupGameTests::furnaceCooks);
        TESTS.put("blast_furnace_cooks", CatchupGameTests::blastFurnaceCooks);
        TESTS.put("furnace_stops_without_input", CatchupGameTests::furnaceStopsWithoutInput);
        TESTS.put("furnace_stops_when_full", CatchupGameTests::furnaceStopsWhenFull);
        TESTS.put("furnace_stops_without_fuel", CatchupGameTests::furnaceStopsWithoutFuel);
        TESTS.put("furnace_state_is_saved", CatchupGameTests::furnaceStateIsSaved);
        TESTS.put("furnace_from_1_21_1_is_upgraded", CatchupGameTests::furnaceFrom1211IsUpgraded);
        TESTS.put("furnace_from_1_21_1_keeps_its_fuel", CatchupGameTests::furnaceFrom1211KeepsItsFuel);
        TESTS.put("campfire_cooks", CatchupGameTests::campfireCooks);
        TESTS.put("brewing_stand_brews", CatchupGameTests::brewingStandBrews);
        TESTS.put("catching_up_pays_the_same_xp_as_cooking", CatchupGameTests::catchingUpPaysTheSameXpAsCooking);
    }

    private CatchupGameTests() {}

    @SubscribeEvent
    public static void onRegister(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> TESTS.forEach((name, test) -> registry.register(id(name), test)));
    }

    @SubscribeEvent
    public static void onRegisterTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(id("default"));
        TESTS.keySet().forEach(name -> event.registerTest(id(name), new FunctionGameTestInstance(
                ResourceKey.create(Registries.TEST_FUNCTION, id(name)),
                new TestData<>(environment, Identifier.withDefaultNamespace("empty"), 20, 0, true))));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(EverFurnace.MODID, name);
    }

    // -------------------------------------------------------------------------
    // Furnaces
    // -------------------------------------------------------------------------

    /** 1000 ticks at 200 an item is 5 items, and 1000 ticks of the burning coal's 1600 */
    private static void furnaceCooks(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 10, 3);
        catchUp(helper, furnace, 1000);
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 5);
        assertSlot(helper, furnace, 1, Items.COAL, 2);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 5);
        helper.assertValueEqual(((IEverFurnaceBlockEntity) furnace).everfurnace$getPendingNotification(), 5, "items to report");
        helper.assertTrue(lit(helper), "the furnace should still be lit");
        helper.succeed();
    }

    /** a blast furnace takes 100 ticks an item, and burns a coal in 800 */
    private static void blastFurnaceCooks(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.BLAST_FURNACE, Items.RAW_IRON, 20, 3);
        catchUp(helper, furnace, 1000);
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 10);
        assertSlot(helper, furnace, 1, Items.COAL, 1);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 10);
        helper.succeed();
    }

    private static void furnaceStopsWithoutInput(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 2, 5);
        catchUp(helper, furnace, 5000);
        helper.assertTrue(furnace.getItem(0).isEmpty(), "no input should be left");
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 2);
        helper.succeed();
    }

    private static void furnaceStopsWhenFull(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 10, 3);
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 62));
        catchUp(helper, furnace, 1500);
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 8);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 64);
        helper.succeed();
    }

    /** the burning coal and one more are 3200 ticks, 16 items; the last coal is left for the furnace to light itself */
    private static void furnaceStopsWithoutFuel(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 64, 3);
        catchUp(helper, furnace, 20000);
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 48);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 16);
        helper.succeed();
    }

    /** the tag names are those of every earlier version, so furnaces in upgraded worlds keep their state */
    private static void furnaceStateIsSaved(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 1, 1);
        IEverFurnaceBlockEntity state = (IEverFurnaceBlockEntity) furnace;
        state.everfurnace$setLastGameTime(1234L);
        state.everfurnace$setPendingNotification(7);
        state.everfurnace$setLastNotificationTime(99L);
        CompoundTag tag = furnace.saveWithFullMetadata(helper.getLevel().registryAccess());
        helper.assertValueEqual(tag.getLongOr(LAST_GAME_TIME, 0L), 1234L, "saved last tick");

        AbstractFurnaceBlockEntity loaded = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 1, 1);
        load(helper, loaded, tag);
        IEverFurnaceBlockEntity loadedState = (IEverFurnaceBlockEntity) loaded;
        helper.assertValueEqual(loadedState.everfurnace$getLastGameTime(), 1234L, "last tick");
        helper.assertValueEqual(loadedState.everfurnace$getPendingNotification(), 7, "items to report");
        helper.assertValueEqual(loadedState.everfurnace$getLastNotificationTime(), 99L, "last notification");
        helper.succeed();
    }

    /** a furnace saved by 1.21.1, put through the game's own data fixers: vanilla's tags were renamed since, ours weren't */
    private static void furnaceFrom1211IsUpgraded(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = furnaceFrom1211(helper, 1500);

        // 100 ticks finish the first item, and 800 cook 4 more
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 5);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 5);
        helper.assertValueEqual(((IEverFurnaceBlockEntity) furnace).everfurnace$getPendingNotification(), 9, "items to report");
        helper.succeed();
    }

    /**
     * 1.21.1 didn't save how long the burning fuel lasts in all, so the game sets it to what was left: 10 ticks here.
     * The coals still waiting must burn for their full 1600 all the same.
     */
    private static void furnaceFrom1211KeepsItsFuel(GameTestHelper helper) {
        AbstractFurnaceBlockEntity furnace = furnaceFrom1211(helper, 10);
        assertSlot(helper, furnace, 0, Items.RAW_IRON, 5);
        assertSlot(helper, furnace, 1, Items.COAL, 2);
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 5);
        helper.succeed();
    }

    /** upgraded with {@code burnTime} left, 10 raw iron and 3 coal, then ticked after 900 ticks away */
    private static AbstractFurnaceBlockEntity furnaceFrom1211(GameTestHelper helper, int burnTime) {
        helper.setBlock(POS, Blocks.FURNACE);
        AbstractFurnaceBlockEntity furnace = helper.getBlockEntity(POS, AbstractFurnaceBlockEntity.class);
        CompoundTag old = new CompoundTag();
        old.putString("id", "minecraft:furnace");
        old.putShort("BurnTime", (short) burnTime);
        old.putShort("CookTime", (short) 100);
        old.putShort("CookTimeTotal", (short) 200);
        ListTag items = new ListTag();
        items.add(oldItem(0, "minecraft:raw_iron", 10));
        items.add(oldItem(1, "minecraft:coal", 3));
        old.put("Items", items);
        old.putInt("everfurnace_version", 2);
        old.putLong(LAST_GAME_TIME, helper.getLevel().getGameTime() - 900);
        old.putInt("everfurnace_pendingNotification", 4);

        CompoundTag upgraded = (CompoundTag) DataFixers.getDataFixer().update(References.BLOCK_ENTITY,
                new Dynamic<>(NbtOps.INSTANCE, old), DATA_VERSION_1_21_1,
                SharedConstants.getCurrentVersion().dataVersion().version()).getValue();
        load(helper, furnace, upgraded);
        tick(helper, furnace);
        return furnace;
    }

    private static CompoundTag oldItem(int slot, String id, int count) {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) slot);
        item.putString("id", id);
        item.putInt("count", count);
        return item;
    }

    // -------------------------------------------------------------------------
    // Campfire and brewing stand
    // -------------------------------------------------------------------------

    private static void campfireCooks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(POS, Blocks.CAMPFIRE);
        CampfireBlockEntity campfire = helper.getBlockEntity(POS, CampfireBlockEntity.class);
        helper.assertTrue(campfire.placeFood(level, null, new ItemStack(Items.BEEF)), "the campfire should take beef");
        cook(helper, campfire);
        helper.assertTrue(!campfire.getItems().getFirst().isEmpty(), "one tick shouldn't cook anything");

        backdate(helper, campfire, 600);
        cook(helper, campfire);
        helper.assertTrue(campfire.getItems().getFirst().isEmpty(), "the beef should be done");
        helper.assertItemEntityPresent(Items.COOKED_BEEF, POS, 2);
        helper.succeed();
    }

    private static void cook(GameTestHelper helper, CampfireBlockEntity campfire) {
        BlockPos pos = campfire.getBlockPos();
        CampfireBlockEntity.cookTick(helper.getLevel(), pos, helper.getLevel().getBlockState(pos), campfire,
                RecipeManager.createCheck(RecipeType.CAMPFIRE_COOKING));
    }

    /** one brew started, one waiting: 900 ticks finish both, and the second costs a fuel use */
    private static void brewingStandBrews(GameTestHelper helper) {
        helper.setBlock(POS, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = helper.getBlockEntity(POS, BrewingStandBlockEntity.class);
        for (int i = 0; i < 3; i++) {
            stand.setItem(i, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        }
        stand.setItem(3, new ItemStack(Items.NETHER_WART, 2));
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER, 2));
        brew(helper, stand);

        backdate(helper, stand, 900);
        brew(helper, stand);
        for (int i = 0; i < 3; i++) {
            PotionContents contents = stand.getItem(i).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            helper.assertTrue(contents.is(Potions.AWKWARD), "bottle " + i + " should be an awkward potion");
        }
        // nothing more can be brewed from awkward potions and nether wart
        assertSlot(helper, stand, 3, Items.NETHER_WART, 1);
        assertSlot(helper, stand, 4, Items.BLAZE_POWDER, 1);
        helper.succeed();
    }

    private static void brew(GameTestHelper helper, BrewingStandBlockEntity stand) {
        BlockPos pos = stand.getBlockPos();
        BrewingStandBlockEntity.serverTick(helper.getLevel(), pos, helper.getLevel().getBlockState(pos), stand);
    }

    // -------------------------------------------------------------------------
    // XP
    // -------------------------------------------------------------------------

    /** 20 iron ingots are 14 XP, whether or not the furnace was loaded while it cooked them */
    private static void catchingUpPaysTheSameXpAsCooking(GameTestHelper helper) {
        // ticked all the way: no game time passes between these ticks, so this is the game's own cooking
        AbstractFurnaceBlockEntity furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 40, 5);
        for (int i = 1; i < 4000; i++) {
            tick(helper, furnace);
        }
        assertXpForOutput(helper, furnace, "cooked");

        furnace = litFurnace(helper, Blocks.FURNACE, Items.RAW_IRON, 40, 5);
        catchUp(helper, furnace, 4000);
        assertXpForOutput(helper, furnace, "caught up");
        helper.succeed();
    }

    /** a new player joins, opens the furnace and shift-clicks its 20 ingots. All XP must come from the orbs that drop. */
    private static void assertXpForOutput(GameTestHelper helper, AbstractFurnaceBlockEntity furnace, String how) {
        assertSlot(helper, furnace, 2, Items.IRON_INGOT, 20);
        ServerPlayer player = joinAt(helper);
        helper.assertTrue(player.openMenu(furnace).isPresent(), "the furnace should open");
        helper.assertValueEqual(0, player.totalExperience, how + ": XP for joining and opening");
        player.containerMenu.clicked(2, 0, ContainerInput.QUICK_MOVE, player);
        helper.assertTrue(furnace.getItem(2).isEmpty(), "the output should be taken");
        int xp = 0;
        for (ExperienceOrb orb : helper.getLevel().getEntitiesOfClass(ExperienceOrb.class, player.getBoundingBox().inflate(1))) {
            TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
            orb.saveWithoutId(output);
            CompoundTag tag = output.buildResult();
            xp += tag.getShortOr("Value", (short) 0) * tag.getIntOr("Count", 1);
            orb.discard();
        }
        leave(helper, player);
        helper.assertValueEqual(14, xp, how + ": XP for the output");
    }

    /** a new player at the furnace, through the same code as a real one, who is also placed before they join */
    private static ServerPlayer joinAt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-player"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        player.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(POS).above()), 0, 0);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void leave(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getServer().getPlayerList().remove(player);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** a furnace of {@code block} that has just started, with one of its {@code coal} used to light it */
    private static AbstractFurnaceBlockEntity litFurnace(GameTestHelper helper, Block block, Item input, int count, int coal) {
        helper.setBlock(POS, Blocks.AIR);
        helper.setBlock(POS, block);
        AbstractFurnaceBlockEntity furnace = helper.getBlockEntity(POS, AbstractFurnaceBlockEntity.class);
        furnace.setItem(0, new ItemStack(input, count));
        furnace.setItem(1, new ItemStack(Items.COAL, coal));
        tick(helper, furnace);
        helper.assertTrue(lit(helper), "the furnace should be lit");
        return furnace;
    }

    private static boolean lit(GameTestHelper helper) {
        return helper.getBlockState(POS).getValue(AbstractFurnaceBlock.LIT);
    }

    private static void catchUp(GameTestHelper helper, AbstractFurnaceBlockEntity furnace, long ticks) {
        ((IEverFurnaceBlockEntity) furnace).everfurnace$setLastGameTime(helper.getLevel().getGameTime() - ticks);
        tick(helper, furnace);
    }

    private static void tick(GameTestHelper helper, AbstractFurnaceBlockEntity furnace) {
        BlockPos pos = furnace.getBlockPos();
        AbstractFurnaceBlockEntity.serverTick(helper.getLevel(), pos, helper.getLevel().getBlockState(pos), furnace);
    }

    /** for blocks whose last tick has no accessor: through their saved data, as a chunk load would */
    private static void backdate(GameTestHelper helper, BlockEntity blockEntity, long ticks) {
        CompoundTag tag = blockEntity.saveWithFullMetadata(helper.getLevel().registryAccess());
        helper.assertTrue(tag.contains(LAST_GAME_TIME), "the last tick should be saved");
        tag.putLong(LAST_GAME_TIME, helper.getLevel().getGameTime() - ticks);
        load(helper, blockEntity, tag);
    }

    private static void load(GameTestHelper helper, BlockEntity blockEntity, CompoundTag tag) {
        blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
    }

    private static void assertSlot(GameTestHelper helper, Container container, int slot, Item item, int count) {
        ItemStack stack = container.getItem(slot);
        helper.assertTrue(stack.is(item) && stack.getCount() == count,
                "slot " + slot + " should hold " + count + " " + item + ", not " + stack);
    }
}
