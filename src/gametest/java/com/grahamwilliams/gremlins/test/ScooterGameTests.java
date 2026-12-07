package com.grahamwilliams.gremlins.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.grahamwilliams.gremlins.Gremlins;
import com.grahamwilliams.gremlins.client.ScooterHatSpec;
import com.grahamwilliams.gremlins.scooter.ScootersCollarItem;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import com.grahamwilliams.gremlins.mixin.AgeableMobAccessor;
import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterChaseGoal;
import com.grahamwilliams.gremlins.scooter.ScooterCommand;
import com.grahamwilliams.gremlins.scooter.ScooterPoseSpec;
import com.grahamwilliams.gremlins.scooter.ScooterRecord;
import com.grahamwilliams.gremlins.scooter.ScooterState;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import com.grahamwilliams.gremlins.scooter.ScooterTricks;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.animal.wolf.WolfVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the Scooter module.
 *
 * <p>Tests run in parallel in one world, so two rules keep them apart: only
 * {@link #collarSummonsOnceAndCommandsRespectTheRecord} touches the world-level
 * {@link ScooterRecord} (every other test makes its Scooter directly with
 * {@link Scooter#makeScooter}); and every test that creates a Scooter uses
 * {@link #PADDING}, so test areas sit more than {@link ScooterTricks#RANGE} blocks apart
 * and one test's chat or quarry never reaches another test's dog.
 *
 * <p>He only listens to his owner and his friends. The trick tests here are about the
 * tricks, not about who may ask, so their speakers are friends in {@link #FRIENDS}, a
 * record of the tests' own that every chat message here is heard against (it only ever
 * gains friends, so sharing it is safe). Who he listens to is tested in
 * {@link ScooterCallGameTests}.
 */
public class ScooterGameTests {
    static final int PADDING = 10;
    /** The record the trick tests' chat is heard against: it holds their speakers as friends, and no dog. */
    static final ScooterRecord FRIENDS = ScooterRecord.TYPE.constructor().get();

    // ---------------------------------------------------------- collar + record

    @GameTest(padding = PADDING, maxTicks = 40)
    public void collarSummonsOnceAndCommandsRespectTheRecord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ScooterRecord record = ScooterCallGameTests.worldRecord(level.getServer());
        // In the player list (with a connection), since a refused collar sends an action-bar message.
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
        owner.snapTo(at.x, at.y, at.z, 90.0F, 0.0F);
        floor(helper);

        // A wolf the level refuses (its UUID clashes with an existing entity): nothing is
        // recorded and the collar is kept.
        ItemStack refused = new ItemStack(Scooter.COLLAR);
        Wolf clash = helper.spawn(EntityTypes.WOLF, new Vec3(6.5, 1.0, 6.5));
        Wolf duplicate = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        duplicate.setUUID(clash.getUUID());
        helper.assertValueEqual(ScootersCollarItem.summon(owner, refused, duplicate), InteractionResult.FAIL,
                "collar use when the level refuses the wolf");
        helper.assertValueEqual(refused.getCount(), 1, "collar count after a refused summon");
        helper.assertFalse(record.exists(), "a refused summon was recorded");
        clash.discard();

        // First use: summons him and is consumed.
        ItemStack collar = new ItemStack(Scooter.COLLAR);
        owner.setItemInHand(InteractionHand.MAIN_HAND, collar);
        InteractionResult result = Scooter.COLLAR.use(level, owner, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(result, InteractionResult.SUCCESS_SERVER, "first collar use result");
        helper.assertTrue(collar.isEmpty(), "the collar was not consumed");
        helper.assertTrue(record.scooter().isPresent(), "the world record holds no Scooter after summoning");
        Entity summoned = level.getEntity(record.scooter().get());
        helper.assertTrue(summoned instanceof Wolf, "the recorded UUID is not a wolf in the level: " + summoned);
        Wolf scooter = (Wolf) summoned;
        assertIsScooter(helper, scooter, owner);
        helper.assertTrue(scooter.position().distanceTo(at) < 0.01, "Scooter did not appear at the user");
        helper.assertValueEqual(scootersNear(helper, at), 1, "Scooters after the first collar");

        // Second collar: does nothing and is kept.
        ItemStack second = new ItemStack(Scooter.COLLAR);
        owner.setItemInHand(InteractionHand.MAIN_HAND, second);
        helper.assertValueEqual(
                Scooter.COLLAR.use(level, owner, InteractionHand.MAIN_HAND), InteractionResult.FAIL,
                "second collar use result");
        helper.assertValueEqual(second.getCount(), 1, "second collar count after use");
        helper.assertValueEqual(scootersNear(helper, at), 1, "Scooters after the second collar");
        helper.assertValueEqual(record.scooter().get(), scooter.getUUID(), "recorded Scooter after the second collar");

        // Commands: give hands out Dog Treats (never the collar, never refused, never
        // naming him); friend, unfriend and hat change him and the record; reset starts
        // over. All are op-only and none is broadcast to other operators.
        ServerPlayer recipient = owner;
        try {
            List<String> output = new ArrayList<>();
            // Run as the recipient (no player argument): every in-level mock player is
            // named "test-mock-player", so a name could pick another test's player.
            CommandSourceStack op = capture(level, output)
                    .withEntity(recipient).withPermission(PermissionSet.ALL_PERMISSIONS);
            recipient.getInventory().clearContent();
            String give = "gremlins gift";

            level.getServer().getCommands().performPrefixedCommand(op, give);
            helper.assertValueEqual(output, List.of(ScooterCommand.GAVE + recipient.getName().getString()),
                    "give output while Scooter exists");
            helper.assertFalse(output.get(0).toLowerCase(java.util.Locale.ROOT).contains("scooter"),
                    "give feedback names him: " + output);
            helper.assertValueEqual(treatsHeld(recipient), 1, "bags of treats given while Scooter exists");
            helper.assertValueEqual(collarsHeld(recipient), 0, "collars given by the gift command");

            level.getServer().getCommands().performPrefixedCommand(
                    capture(level, new ArrayList<>()).withPermission(PermissionSet.NO_PERMISSIONS), give);
            helper.assertValueEqual(treatsHeld(recipient), 1, "bags of treats given to a source with no permissions");
            level.getServer().getCommands().performPrefixedCommand(
                    capture(level, new ArrayList<>()).withPermission(PermissionSet.NO_PERMISSIONS),
                    "gremlins gift reset");
            helper.assertTrue(record.exists(), "a source with no permissions reset the record");

            output.clear();
            // Other operators must not see any of the feedback: make the recipient an
            // operator and watch its packets (the command's own source is the capture).
            level.getServer().getPlayerList().op(recipient.nameAndId());
            systemMessagesReceived(recipient); // drain
            // Friends are named: a player the server knows who is not online can be one.
            // (A name, too, so the checks without permissions test the command, not a selector.)
            NameAndId known = new NameAndId(UUID.randomUUID(), "Biscuit");
            level.getServer().services().nameToIdCache().add(known);
            String name = known.name();
            String friend = "gremlins gift friend " + name;
            String unfriend = "gremlins gift unfriend " + name;
            CommandSourceStack nobody = capture(level, new ArrayList<>())
                    .withEntity(recipient).withPermission(PermissionSet.NO_PERMISSIONS);
            level.getServer().getCommands().performPrefixedCommand(nobody, friend);
            helper.assertValueEqual(record.friends(), Set.of(), "friends added by a source with no permissions");
            level.getServer().getCommands().performPrefixedCommand(op, friend);
            helper.assertValueEqual(record.friends(), Set.of(known.id()), "friends after the friend command");
            level.getServer().getCommands().performPrefixedCommand(op, friend);
            level.getServer().getCommands().performPrefixedCommand(nobody, unfriend);
            helper.assertValueEqual(record.friends(), Set.of(known.id()),
                    "friends after an unfriend by a source with no permissions");
            level.getServer().getCommands().performPrefixedCommand(op, unfriend);
            helper.assertValueEqual(record.friends(), Set.of(), "friends after the unfriend command");
            level.getServer().getCommands().performPrefixedCommand(op, unfriend);
            helper.assertValueEqual(output, List.of(ScooterCommand.FRIEND_ADDED + name, ScooterCommand.FRIEND_ALREADY + name,
                    ScooterCommand.FRIEND_REMOVED + name, ScooterCommand.FRIEND_NOT + name), "friend and unfriend output");
            output.clear();

            // A selector that finds one player names that player; one that finds several is
            // refused, and changes nothing.
            CommandSourceStack beside = op.withPosition(recipient.position());
            level.getServer().getCommands().performPrefixedCommand(beside, "gremlins gift friend @p");
            helper.assertValueEqual(record.friends(), Set.of(recipient.getUUID()), "friends after 'friend @p'");
            helper.assertValueEqual(systemMessagesReceived(recipient), 0, "admin broadcasts another operator saw so far");
            ServerPlayer another = helper.makeMockServerPlayerInLevel();
            helper.assertValueEqual(systemMessagesReceived(recipient), 1, "control: the message that a player joined");
            try {
                level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift friend @a");
                level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift unfriend @a");
            } finally {
                level.getServer().getPlayerList().remove(another);
            }
            helper.assertValueEqual(record.friends(), Set.of(recipient.getUUID()), "friends after naming several players");
            level.getServer().getCommands().performPrefixedCommand(beside, "gremlins gift unfriend @p");
            helper.assertValueEqual(record.friends(), Set.of(), "friends after 'unfriend @p'");
            String online = recipient.getName().getString();
            helper.assertValueEqual(output, List.of(ScooterCommand.FRIEND_ADDED + online, ScooterCommand.ONE_PLAYER,
                    ScooterCommand.ONE_PLAYER, ScooterCommand.FRIEND_REMOVED + online), "output for selectors");
            output.clear();

            helper.assertTrue(Scooter.state(scooter).hat(), "control: a summoned Scooter has no hat");
            level.getServer().getCommands().performPrefixedCommand(nobody, "gremlins gift hat off");
            helper.assertTrue(Scooter.state(scooter).hat(), "a source with no permissions took his hat off");
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift hat off");
            helper.assertFalse(Scooter.state(scooter).hat(), "the hat is still on after 'hat off'");
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift hat on");
            helper.assertTrue(Scooter.state(scooter).hat(), "the hat is still off after 'hat on'");
            helper.assertValueEqual(output, List.of(ScooterCommand.HAT_OFF, ScooterCommand.HAT_ON), "hat output");
            output.clear();

            // Reset starts over: the record, his friends, and the dog himself.
            level.getServer().getCommands().performPrefixedCommand(op, friend);
            output.clear();
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift reset");
            helper.assertValueEqual(output, List.of(ScooterCommand.RESET_DONE), "reset output");
            helper.assertFalse(record.exists(), "reset did not clear the record");
            helper.assertValueEqual(record.friends(), Set.of(), "friends after reset");
            helper.assertTrue(scooter.isRemoved(), "reset left the dog in the world");
            helper.assertValueEqual(record.retired(), Set.of(), "retired UUIDs after resetting a loaded dog");
            output.clear();

            // With nothing recorded, friend and hat fail cleanly.
            level.getServer().getCommands().performPrefixedCommand(op, friend);
            level.getServer().getCommands().performPrefixedCommand(op, unfriend);
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift hat on");
            helper.assertValueEqual(output, List.of(ScooterCommand.NO_RECORD, ScooterCommand.NO_RECORD,
                    ScooterCommand.NO_RECORD), "friend, unfriend and hat output with nothing recorded");
            helper.assertValueEqual(record.friends(), Set.of(), "friends added with nothing recorded");
            output.clear();

            // Recorded but not loaded: the hat cannot change, friends can, and reset
            // retires his UUID so he is removed when he loads.
            Wolf away = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
            Scooter.makeScooter(away, owner);
            record.set(away);
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift hat off");
            helper.assertTrue(Scooter.state(away).hat(), "the hat of a dog that is not loaded changed");
            level.getServer().getCommands().performPrefixedCommand(op, friend);
            level.getServer().getCommands().performPrefixedCommand(op, "gremlins gift reset");
            helper.assertValueEqual(output, List.of(ScooterCommand.NOT_LOADED, ScooterCommand.FRIEND_ADDED + name,
                    ScooterCommand.RESET_DONE), "hat, friend and reset output while he is not loaded");
            helper.assertFalse(record.exists(), "reset did not clear the record of a dog that is not loaded");
            helper.assertValueEqual(record.friends(), Set.of(), "friends after resetting a dog that is not loaded");
            helper.assertValueEqual(record.retired(), Set.of(away.getUUID()), "retired UUIDs after resetting him unloaded");
            record.loaded(away);
            helper.assertValueEqual(record.removeLeaving(), 1, "retired dogs removed as he loaded");
            helper.assertTrue(away.isRemoved(), "the retired dog was not removed");
            helper.assertValueEqual(record.retired(), Set.of(), "retired UUIDs once he was removed");
            for (String feedback : List.of(ScooterCommand.FRIEND_ADDED, ScooterCommand.FRIEND_ALREADY,
                    ScooterCommand.FRIEND_REMOVED, ScooterCommand.FRIEND_NOT, ScooterCommand.ONE_PLAYER,
                    ScooterCommand.HAT_ON, ScooterCommand.HAT_OFF, ScooterCommand.NO_RECORD, ScooterCommand.NOT_LOADED)) {
                helper.assertFalse(feedback.toLowerCase(java.util.Locale.ROOT).contains("scooter"),
                        "command feedback names him: " + feedback);
            }

            level.getServer().getCommands().performPrefixedCommand(op, give);
            helper.assertValueEqual(treatsHeld(recipient), 2, "bags of treats after a second give");
            helper.assertValueEqual(systemMessagesReceived(recipient), 0,
                    "admin broadcasts another operator saw from friend, unfriend, hat, reset and give");
            output.clear();
            level.getServer().getCommands().performPrefixedCommand(op, "weather clear");
            helper.assertValueEqual(systemMessagesReceived(recipient), 1,
                    "control: admin broadcasts another operator saw from /weather");
            level.getServer().getPlayerList().deop(recipient.nameAndId());

            // His death clears the record; another Scooter's death does not.
            ItemStack again = new ItemStack(Scooter.COLLAR);
            helper.assertValueEqual(ScootersCollarItem.summon(owner, again, EntityTypes.WOLF.create(
                    level, EntitySpawnReason.MOB_SUMMONED)), InteractionResult.SUCCESS_SERVER, "summon after reset");
            Wolf resummoned = (Wolf) level.getEntity(record.scooter().orElseThrow());
            Wolf stray = makeScooter(helper, owner, new Vec3(5.5, 1.0, 5.5));
            stray.kill(level);
            helper.assertTrue(record.exists(), "an unrecorded Scooter's death cleared the record");
            resummoned.kill(level);
            helper.assertTrue(resummoned.isDeadOrDying(), "/kill did not kill him");
            helper.assertFalse(record.exists(), "his death did not clear the record");
        } finally {
            level.getServer().getPlayerList().remove(recipient);
            record.clear();
            scooter.discard();
        }
        helper.succeed();
    }

    /** Nothing an operator browses before the handover names him. */
    @GameTest
    public void collarIsHiddenAndCommandsDoNotNameHim(GameTestHelper helper) {
        TagKey<Item> hidden = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "hidden_from_recipe_viewers"));
        helper.assertTrue(new ItemStack(Scooter.COLLAR).is(hidden), "the collar is not hidden from recipe viewers");
        helper.assertTrue(new ItemStack(Scooter.TREATS).is(hidden), "the treats are not hidden from recipe viewers");
        var root = helper.getLevel().getServer().getCommands().getDispatcher().getRoot().getChild(Gremlins.MOD_ID);
        helper.assertTrue(root != null, "/gremlins is not registered");
        List<String> literals = new ArrayList<>();
        collectNames(root, literals);
        helper.assertTrue(literals.contains("gift"), "control: /gremlins gift is missing from " + literals);
        helper.assertTrue(literals.stream().noneMatch(name -> name.toLowerCase(java.util.Locale.ROOT).contains("scooter")),
                "a /gremlins subcommand names him: " + literals);
        helper.succeed();
    }

    private static void collectNames(com.mojang.brigadier.tree.CommandNode<?> node, List<String> names) {
        for (var child : node.getChildren()) {
            names.add(child.getName());
            collectNames(child, names);
        }
    }

    @GameTest
    public void scooterVariantNeverSpawnsNaturally(GameTestHelper helper) {
        WolfVariant variant = helper.getLevel().registryAccess()
                .lookupOrThrow(Registries.WOLF_VARIANT).getValueOrThrow(Scooter.VARIANT);
        helper.assertTrue(variant.spawnConditions().selectors().isEmpty(),
                "gremlins:wheaten has spawn conditions: " + variant.spawnConditions().selectors());
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void scooterSurvivesSaveAndLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Scooter.setState(scooter, new ScooterState(Trick.LIE_DOWN, 1234L, true));

        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        scooter.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        scooter.discard();
        Entity loaded = EntityType.create(EntityTypes.WOLF,
                TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag),
                level, EntitySpawnReason.LOAD).orElse(null);
        helper.assertTrue(loaded instanceof Wolf, "reloaded entity is not a wolf: " + loaded);
        Wolf copy = (Wolf) loaded;
        assertIsScooter(helper, copy, owner);
        helper.assertValueEqual(Scooter.state(copy), new ScooterState(Trick.LIE_DOWN, 1234L, true), "reloaded trick state");
        helper.succeed();
    }

    // ------------------------------------------------------------- body rules

    @GameTest(padding = PADDING)
    public void scooterCannotFallInLoveOrMate(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf mate = tameWolf(helper, owner, new Vec3(4.5, 1.0, 2.5));
        Wolf control = tameWolf(helper, owner, new Vec3(6.5, 1.0, 2.5));
        for (Wolf wolf : List.of(scooter, mate, control)) {
            wolf.setOrderedToSit(false);
            wolf.setInSittingPose(false);
        }

        helper.assertFalse(scooter.canFallInLove(), "Scooter can fall in love");
        scooter.setInLove(owner);
        helper.assertFalse(scooter.isInLove(), "setInLove put Scooter in love mode");

        // Even when forced in love (bypassing setInLove), neither wolf will mate with him.
        scooter.setInLoveTime(600);
        mate.setInLove(owner);
        control.setInLove(owner);
        helper.assertTrue(mate.canMate(control), "control: two plain tame wolves in love cannot mate");
        helper.assertFalse(mate.canMate(scooter), "a wolf can mate with Scooter");
        helper.assertFalse(scooter.canMate(mate), "Scooter can mate with a wolf");
        helper.succeed();
    }

    /** Growth ticks, feeding-style age-ups and direct age changes all leave him a puppy. */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void scooterStaysAPuppy(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf pup = helper.spawn(EntityTypes.WOLF, new Vec3(5.5, 1.0, 2.5));
        pup.tame(owner);
        // Both one second from growing up; only the control may.
        pup.setAge(-10);
        scooter.setAge(-10);
        helper.runAfterDelay(25, () -> {
            helper.assertFalse(pup.isBaby(), "control: an unlocked puppy did not grow up in 25 ticks");
            helper.assertTrue(scooter.isBaby(), "Scooter grew up with ticks");
            scooter.ageUp(24000 / 20 * 2, true); // well past vanilla's whole growth time
            helper.assertTrue(scooter.isBaby(), "Scooter grew up when aged up");
            scooter.setBaby(false);
            helper.assertTrue(scooter.isBaby(), "setBaby(false) made Scooter an adult");
            ((AgeableMobAccessor) scooter).gremlins$setAgeLocked(false);
            helper.assertTrue(scooter.isAgeLocked(), "Scooter's age lock could be removed");
            helper.succeed();
        });
    }

    /** The golden dandelion toggles a puppy's age lock; on Scooter it does nothing. */
    @GameTest(padding = PADDING)
    public void goldenDandelionCannotUnlockHim(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf pup = helper.spawn(EntityTypes.WOLF, new Vec3(5.5, 1.0, 2.5));
        pup.tame(owner);
        pup.setBaby(true);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_DANDELION, 4));
        pup.interact(owner, InteractionHand.MAIN_HAND, pup.position());
        helper.assertTrue(pup.isAgeLocked(), "control: a golden dandelion did not lock a puppy");
        int before = owner.getMainHandItem().getCount();
        scooter.interact(owner, InteractionHand.MAIN_HAND, scooter.position());
        helper.assertTrue(scooter.isAgeLocked(), "a golden dandelion unlocked Scooter");
        helper.assertValueEqual(owner.getMainHandItem().getCount(), before, "dandelions after using one on Scooter");
        helper.assertTrue(scooter.isBaby(), "a golden dandelion grew Scooter up");
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void wolfSpawnEggOnScooterMakesNoPuppy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf plain = tameWolf(helper, owner, new Vec3(5.5, 1.0, 2.5));
        Vec3 at = scooter.position();
        helper.assertTrue(SpawnEggItem.spawnOffspringFromSpawnEgg(owner, plain, EntityTypes.WOLF, level,
                plain.position(), new ItemStack(Items.WOLF_SPAWN_EGG)).isPresent(),
                "control: a wolf spawn egg on a plain wolf made no puppy");
        helper.assertTrue(SpawnEggItem.spawnOffspringFromSpawnEgg(owner, scooter, EntityTypes.WOLF, level,
                at, new ItemStack(Items.WOLF_SPAWN_EGG)).isEmpty(), "a wolf spawn egg on Scooter made a puppy");
        helper.succeed();
    }

    @GameTest
    public void recordRoundTripsAndMarksItselfDirty(GameTestHelper helper) {
        ScooterRecord record = ScooterRecord.TYPE.constructor().get();
        helper.assertFalse(record.isDirty(), "a new record is dirty");
        Wolf wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(2.5, 1.0, 2.5));
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), wolf.blockPosition());
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        wolf.tame(owner);
        UUID friend = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        record.set(wolf);
        helper.assertTrue(record.isDirty(), "set did not mark the record dirty");
        helper.assertValueEqual(record.lastSeen(), Optional.of(at), "where a newly recorded dog was last seen");
        helper.assertValueEqual(record.owner(), Optional.of(owner.getUUID()), "a newly recorded dog's owner");
        record.setDirty(false);
        helper.assertTrue(record.addFriend(friend) && record.isDirty(), "a new friend did not mark the record dirty");
        helper.assertTrue(record.addFriend(gone) && record.removeFriend(gone), "control: a friend added and removed");
        record.setDirty(false);
        helper.assertFalse(record.addFriend(friend) || record.removeFriend(gone) || record.isDirty(),
                "a friend change that changed nothing was reported or marked the record dirty");
        Tag saved = ScooterRecord.TYPE.codec().encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        ScooterRecord loaded = ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, saved).getOrThrow();
        helper.assertValueEqual(loaded.scooter(), Optional.of(wolf.getUUID()), "reloaded record");
        helper.assertValueEqual(loaded.lastSeen(), Optional.of(at), "reloaded last-seen position");
        helper.assertValueEqual(loaded.owner(), Optional.of(owner.getUUID()), "reloaded owner");
        helper.assertValueEqual(loaded.friends(), Set.of(friend), "reloaded friends");
        helper.assertTrue(loaded.listensTo(owner.getUUID()) && loaded.listensTo(friend) && !loaded.listensTo(gone),
                "the reloaded record listens to the wrong players");

        // Retiring forgets him like clear, and keeps his UUID to remove him by; both survive a reload.
        record.setDirty(false);
        record.retire();
        helper.assertTrue(record.isDirty(), "retire did not mark the record dirty");
        helper.assertFalse(record.exists(), "the record still holds him after retire");
        helper.assertValueEqual(record.retired(), Set.of(wolf.getUUID()), "retired UUIDs");
        Tag retired = ScooterRecord.TYPE.codec().encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        helper.assertValueEqual(ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, retired).getOrThrow().retired(),
                Set.of(wolf.getUUID()), "reloaded retired UUIDs");

        record.set(wolf);
        record.addFriend(friend);
        record.setDirty(false);
        record.clear();
        helper.assertTrue(record.isDirty(), "clear did not mark the record dirty");
        helper.assertValueEqual(record.lastSeen(), Optional.empty(), "last-seen position after clear");
        helper.assertValueEqual(record.owner(), Optional.empty(), "owner after clear");
        helper.assertValueEqual(record.friends(), Set.of(), "friends after clear");
        helper.assertValueEqual(record.retired(), Set.of(wolf.getUUID()), "retired UUIDs after clear");
        Tag empty = ScooterRecord.TYPE.codec().encodeStart(NbtOps.INSTANCE, record).getOrThrow();
        ScooterRecord reloaded = ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, empty).getOrThrow();
        helper.assertValueEqual(reloaded.scooter(), Optional.empty(), "reloaded empty record");
        helper.assertValueEqual(reloaded.lastSeen(), Optional.empty(), "reloaded empty record's position");
        helper.succeed();
    }

    /**
     * A record written before positions, owners, friends and retired UUIDs were kept (a
     * UUID only) still loads, and so does one in which any of them is unreadable: the
     * UUID survives and the rest read as unknown or empty.
     */
    @GameTest
    public void recordLoadsWithoutOrWithABadPosition(GameTestHelper helper) {
        UUID id = UUID.randomUUID();
        CompoundTag old = new CompoundTag();
        old.store("pet", UUIDUtil.CODEC, id);
        ScooterRecord loaded = ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, old).getOrThrow();
        helper.assertValueEqual(loaded.scooter(), Optional.of(id), "UUID of a record saved without a position");
        helper.assertValueEqual(loaded.lastSeen(), Optional.empty(), "position of a record saved without one");
        helper.assertValueEqual(loaded.owner(), Optional.empty(), "owner of a record saved without one");
        helper.assertTrue(loaded.friends().isEmpty() && loaded.retired().isEmpty(),
                "a record saved without friends or retired UUIDs has some");
        helper.assertFalse(loaded.listensTo(UUID.randomUUID()), "a record with no owner or friends listens to someone");

        CompoundTag bad = old.copy();
        bad.putString("last_seen", "somewhere");
        bad.putString("owner", "someone");
        bad.putString("friends", "everyone");
        bad.putString("retired", "no one");
        ScooterRecord lenient = ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, bad).getOrThrow();
        helper.assertValueEqual(lenient.scooter(), Optional.of(id), "UUID of a record with an unreadable position");
        helper.assertValueEqual(lenient.lastSeen(), Optional.empty(), "an unreadable position");
        helper.assertValueEqual(lenient.owner(), Optional.empty(), "an unreadable owner");
        helper.assertTrue(lenient.friends().isEmpty() && lenient.retired().isEmpty(), "unreadable friends or retired UUIDs");
        // A record read from disk can still be changed.
        helper.assertTrue(lenient.addFriend(id), "a loaded record refused a friend");
        helper.succeed();
    }

    /** The record follows the recorded dog (and only him) as he moves, marking itself dirty only on a change. */
    @GameTest
    public void recordFollowsOnlyTheRecordedDog(GameTestHelper helper) {
        ScooterRecord record = ScooterRecord.TYPE.constructor().get();
        Wolf wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(2.5, 1.0, 2.5));
        Wolf other = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(6.5, 1.0, 6.5));
        record.set(wolf);
        record.setDirty(false);
        record.seen(wolf);
        helper.assertFalse(record.isDirty(), "seeing him where he already was marked the record dirty");
        record.seen(other);
        helper.assertValueEqual(record.lastSeen().orElseThrow().pos(), wolf.blockPosition(),
                "last-seen position after another wolf was seen");
        wolf.snapTo(wolf.getX() + 3.0, wolf.getY(), wolf.getZ(), 0.0F, 0.0F);
        record.seen(wolf);
        helper.assertValueEqual(record.lastSeen().orElseThrow().pos(), wolf.blockPosition(),
                "last-seen position after he moved");
        helper.assertTrue(record.isDirty(), "his move did not mark the record dirty");
        // A record from before owners were kept learns his owner the next time he is seen.
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        helper.assertValueEqual(record.owner(), Optional.empty(), "control: the owner of an untamed wolf");
        wolf.tame(owner);
        record.setDirty(false);
        record.seen(wolf);
        helper.assertValueEqual(record.owner(), Optional.of(owner.getUUID()), "owner after he was seen tamed");
        helper.assertTrue(record.isDirty(), "learning his owner did not mark the record dirty");
        helper.succeed();
    }

    @GameTest
    public void stateCodecsTolerateBadData(GameTestHelper helper) {
        CompoundTag bad = new CompoundTag();
        bad.putString("trick", "juggle");
        helper.assertValueEqual(ScooterState.CODEC.parse(NbtOps.INSTANCE, bad).getOrThrow(), ScooterState.IDLE,
                "state with an unknown trick and no start tick");
        CompoundTag good = new CompoundTag();
        good.putString("trick", "roll_over");
        good.putLong("start_tick", 7L);
        // A state saved before the hat existed has no hat field: it reads as no hat.
        helper.assertValueEqual(ScooterState.CODEC.parse(NbtOps.INSTANCE, good).getOrThrow(),
                new ScooterState(Trick.ROLL_OVER, 7L, false), "a good state saved before the hat existed");
        good.putBoolean("hat", true);
        helper.assertValueEqual(ScooterState.CODEC.parse(NbtOps.INSTANCE, good).getOrThrow(),
                new ScooterState(Trick.ROLL_OVER, 7L, true), "control: a good state with the hat");
        good.putString("hat", "santa");
        helper.assertValueEqual(ScooterState.CODEC.parse(NbtOps.INSTANCE, good).getOrThrow(),
                new ScooterState(Trick.ROLL_OVER, 7L, false), "a state with an unreadable hat");

        ByteBuf buf = Unpooled.buffer();
        ByteBufCodecs.VAR_INT.encode(buf, 99);
        helper.assertValueEqual(Trick.STREAM_CODEC.decode(buf), Trick.NONE, "trick id 99 from the network");
        ByteBuf ok = Unpooled.buffer();
        Trick.STREAM_CODEC.encode(ok, Trick.LIE_DOWN);
        helper.assertValueEqual(Trick.STREAM_CODEC.decode(ok), Trick.LIE_DOWN, "control: a good trick id");
        for (boolean hat : List.of(true, false)) {
            ByteBuf wire = Unpooled.buffer();
            ScooterState sent = new ScooterState(Trick.BANG_BANG, 123456789L, hat);
            ScooterState.STREAM_CODEC.encode(wire, sent);
            helper.assertValueEqual(ScooterState.STREAM_CODEC.decode(wire), sent, "state over the network");
            helper.assertValueEqual(wire.readableBytes(), 0, "bytes left after decoding a state");
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void scooterIgnoresPlayerCreativeLavaAndFallDamage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player attacker = helper.makeMockServerPlayer(GameType.SURVIVAL);
        Player creative = helper.makeMockServerPlayer(GameType.CREATIVE);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf control = tameWolf(helper, owner, new Vec3(5.5, 1.0, 2.5));
        control.setPermanentlyInvulnerable(true);
        helper.assertTrue(level.damageSources().playerAttack(creative).isCreativePlayer(),
                "control: the creative attacker's damage is not marked creative");
        float full = scooter.getHealth();
        for (var source : List.of(
                level.damageSources().playerAttack(attacker),
                level.damageSources().playerAttack(creative),
                level.damageSources().lava(),
                level.damageSources().fall())) {
            helper.hurt(scooter, source, 5.0F);
            helper.assertValueEqual(scooter.getHealth(), full, "Scooter's health after " + source.getMsgId());
        }
        // Control: vanilla lets a creative player hurt an invulnerable wolf.
        helper.hurt(control, level.damageSources().playerAttack(creative), 5.0F);
        helper.assertTrue(control.getHealth() < control.getMaxHealth(),
                "control: a creative player could not hurt an invulnerable plain wolf");
        helper.succeed();
    }

    // ------------------------------------------------------------------ chat

    @GameTest(padding = PADDING)
    public void eachChatPhraseSetsItsTrick(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 2.5));

        say(scooter, speaker, "Scooter, BANG BANG!");
        assertTrick(helper, scooter, Trick.BANG_BANG, "bang bang");

        reset(scooter, false);
        say(scooter, speaker, "Scooter, roll over!");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over");

        reset(scooter, false);
        say(scooter, speaker, "Lie down, Scooter");
        assertTrick(helper, scooter, Trick.LIE_DOWN, "lie down");
        helper.assertTrue(scooter.isOrderedToSit(), "lie down did not keep him put");

        reset(scooter, false);
        say(scooter, speaker, "Speak!");
        assertTrick(helper, scooter, Trick.SPEAK, "speak");

        // Word boundaries: "unspeakable" is not "speak".
        reset(scooter, false);
        say(scooter, speaker, "that was unspeakable");
        assertTrick(helper, scooter, Trick.NONE, "unspeakable");
        helper.succeed();
    }

    /**
     * Sitting and standing are the owner's right-click only: "sit", "stay", "up" and
     * "come" in chat change nothing, whether he is sitting or standing.
     */
    @GameTest(padding = PADDING)
    public void sitStayUpAndComeAreNotChatCommands(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 2.5));
        for (boolean sitting : List.of(true, false)) {
            for (String phrase : List.of("sit!", "Stay there", "Up!", "come here")) {
                reset(scooter, sitting);
                say(scooter, speaker, phrase);
                assertTrick(helper, scooter, Trick.NONE, phrase);
                helper.assertValueEqual(scooter.isOrderedToSit(), sitting,
                        "sitting after '" + phrase + "' (was " + sitting + ")");
            }
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void firstMatchingPhraseWinsAndTricksBlockOrReplace(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 2.5));

        // Roll over is listed before lie down. (From sitting he stays ordered to sit.)
        reset(scooter, false);
        say(scooter, speaker, "lie down, then roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over listed before lie down");
        helper.assertFalse(scooter.isOrderedToSit(), "roll over sat him down");

        // Mid-roll: other commands are ignored...
        for (String ignored : List.of("lie down", "speak")) {
            say(scooter, speaker, ignored);
            assertTrick(helper, scooter, Trick.ROLL_OVER, ignored + " during a roll");
        }
        helper.assertFalse(scooter.isOrderedToSit(), "a command during a roll was obeyed");
        // ...but a flop gets through.
        say(scooter, speaker, "bang bang");
        assertTrick(helper, scooter, Trick.BANG_BANG, "bang bang during a roll");

        // Lying down is replaced by a flop or roll, which also clear the sit that kept him put.
        reset(scooter, false);
        say(scooter, speaker, "lie down");
        helper.assertTrue(scooter.isOrderedToSit(), "lie down did not keep him put");
        say(scooter, speaker, "roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over while lying");
        helper.assertFalse(scooter.isOrderedToSit(), "roll over left him held in place");
        helper.succeed();
    }

    /**
     * Lying down holds through "speak" and chat that is not a trick; the owner's
     * right-click gets him up (the get-up animation, then standing), and a right-click on
     * a sitting Scooter stands him, as vanilla does.
     */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void ownersRightClickGetsHimUp(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        helper.runBeforeTestEnd(() -> helper.getLevel().getServer().getPlayerList().remove(owner));
        placeOwner(helper, owner, new Vec3(5.5, 1.0, 2.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 4.5));

        reset(scooter, false);
        say(scooter, speaker, "lie down");
        for (String phrase : List.of("speak", "up", "come", "sit")) {
            say(scooter, speaker, phrase);
            assertTrick(helper, scooter, Trick.LIE_DOWN, "'" + phrase + "' while lying");
        }
        rightClick(scooter, owner);
        helper.assertFalse(scooter.isOrderedToSit(), "the right-click left him held in place");
        helper.runAfterDelay(2, () -> assertTrick(helper, scooter, Trick.GET_UP, "lying, just after the right-click"));
        helper.runAfterDelay(2 + Trick.GET_UP.durationTicks + 2, () -> {
            assertTrick(helper, scooter, Trick.NONE, "lying, after getting up");
            helper.assertFalse(scooter.isInSittingPose(), "he is still down after getting up");
            // Sitting: one right-click stands him.
            reset(scooter, true);
            rightClick(scooter, owner);
            helper.assertFalse(scooter.isOrderedToSit(), "a right-click did not stand him from sitting");
            rightClick(scooter, owner);
            helper.assertTrue(scooter.isOrderedToSit(), "control: a second right-click did not sit him");
            helper.succeed();
        });
    }

    /** The owner's empty-hand right-click, as the game does it. */
    private static void rightClick(Wolf scooter, ServerPlayer owner) {
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        scooter.interact(owner, InteractionHand.MAIN_HAND, scooter.position());
    }

    /** The pose curves hit the spec's key frames (the renderer draws exactly these). */
    @GameTest
    public void poseCurvesHitTheirKeyFrames(GameTestHelper helper) {
        assertNear(helper, ScooterPoseSpec.bangTheta(0.0F), 0.0F, "bang at 0 s");
        assertNear(helper, ScooterPoseSpec.bangTheta(0.125F), 27.5F, "bang at 0.125 s (ease-in)");
        assertNear(helper, ScooterPoseSpec.bangTheta(0.25F), 110.0F, "bang at 0.25 s");
        assertNear(helper, ScooterPoseSpec.bangTheta(0.35F), 162.5F, "bang at 0.35 s (ease-out)");
        assertNear(helper, ScooterPoseSpec.bangTheta(0.45F), 180.0F, "bang at 0.45 s");
        assertNear(helper, ScooterPoseSpec.bangTheta(2.0F), 180.0F, "bang held");
        assertNear(helper, ScooterPoseSpec.bangTheta(3.3F), 270.0F, "bang halfway up");
        assertNear(helper, ScooterPoseSpec.bangTheta(3.6F), 360.0F, "bang at the end");
        assertNear(helper, ScooterPoseSpec.rollTheta(0.3F), 22.5F, "roll at a quarter (ease-in-out)");
        assertNear(helper, ScooterPoseSpec.rollTheta(0.6F), 180.0F, "roll halfway");
        assertNear(helper, ScooterPoseSpec.rollTheta(1.2F), 360.0F, "roll at the end");
        assertNear(helper, ScooterPoseSpec.rollDy(0.0F), 0.0F, "drop upright");
        assertNear(helper, ScooterPoseSpec.rollDy(45.0F), -1.5F, "drop at 45");
        assertNear(helper, ScooterPoseSpec.rollDy(90.0F), -3.0F, "drop on his side");
        assertNear(helper, ScooterPoseSpec.rollDy(180.0F), -3.0F, "drop on his back");
        assertNear(helper, ScooterPoseSpec.rollDy(315.0F), -1.5F, "drop at 315");
        assertNear(helper, ScooterPoseSpec.rollDy(360.0F), 0.0F, "drop back upright");
        assertNear(helper, ScooterPoseSpec.lieDy(0.2F), -2.25F, "lie halfway (ease-out)");
        assertNear(helper, ScooterPoseSpec.lieDy(1.0F), -3.0F, "lying");
        assertNear(helper, ScooterPoseSpec.riseDy(0.0F), -3.0F, "rise start");
        assertNear(helper, ScooterPoseSpec.riseDy(0.15F), -2.25F, "rise halfway (ease-in)");
        assertNear(helper, ScooterPoseSpec.riseDy(0.3F), 0.0F, "risen");
        helper.assertValueEqual(Trick.BANG_BANG.durationTicks, 72, "bang bang ticks");
        helper.assertValueEqual(Trick.ROLL_OVER.durationTicks, 24, "roll over ticks");
        helper.assertValueEqual(Trick.GET_UP.durationTicks, 6, "get up ticks");
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void bangBangNeedsTheSpeakerLookingAtHim(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 2.5));
        helper.assertTrue(ScooterTricks.isLookingAt(speaker, scooter), "control: speaker aimed at him is not looking");

        // Turn 90 degrees away.
        speaker.setYRot(speaker.getYRot() + 90.0F);
        speaker.setYHeadRot(speaker.getYRot());
        reset(scooter, false);
        say(scooter, speaker, "bang bang");
        assertTrick(helper, scooter, Trick.NONE, "bang bang while looking away");
        // Other phrases do not need the look.
        say(scooter, speaker, "roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over while looking away");
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void speakersOutOfRangeAreIgnored(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        // 17 blocks away, on the same line, looking straight at him.
        ServerPlayer far = speakerLookingAt(helper, scooter, new Vec3(2.5 + ScooterTricks.RANGE + 1.0, 1.0, 2.5));
        reset(scooter, false);
        say(scooter, far, "bang bang");
        say(scooter, far, "roll over");
        assertTrick(helper, scooter, Trick.NONE, "phrases from 17 blocks");
        // 12 blocks out on both axes: inside a 16-block box, but 17 blocks away.
        ServerPlayer diagonal = speakerLookingAt(helper, scooter, new Vec3(2.5 + 12.0, 1.0, 2.5 + 12.0));
        say(scooter, diagonal, "roll over");
        assertTrick(helper, scooter, Trick.NONE, "roll over from 17 blocks diagonally");
        // Control: the same speaker within range is obeyed.
        ServerPlayer near = speakerLookingAt(helper, scooter, new Vec3(2.5 + ScooterTricks.RANGE - 1.0, 1.0, 2.5));
        say(scooter, near, "roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over from 15 blocks");
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void spectatorsAreIgnored(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer spectator = (ServerPlayer) helper.makeMockServerPlayer(GameType.SPECTATOR);
        FRIENDS.addFriend(spectator.getUUID()); // a friend, so only being a spectator is in the way
        Vec3 at = helper.absoluteVec(new Vec3(5.5, 1.0, 2.5));
        spectator.snapTo(at.x, at.y, at.z, 90.0F, 0.0F);
        reset(scooter, false);
        ScooterTricks.onChat(spectator, "roll over", FRIENDS);
        assertTrick(helper, scooter, Trick.NONE, "roll over from a spectator");
        ServerPlayer player = speakerLookingAt(helper, scooter, new Vec3(5.5, 1.0, 2.5));
        say(scooter, player, "roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "control: roll over from a player");
        helper.succeed();
    }

    @GameTest(padding = PADDING, maxTicks = 60)
    public void eachSpeakerHasACooldown(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer first = speakerLookingAt(helper, scooter, new Vec3(5.5, 1.0, 2.5));
        ServerPlayer second = speakerLookingAt(helper, scooter, new Vec3(5.5, 1.0, 4.5));
        reset(scooter, false);
        say(scooter, first, "speak");
        ScooterTricks.onChat(first, "lie down", FRIENDS); // straight after: ignored
        assertTrick(helper, scooter, Trick.SPEAK, "a second command inside the cooldown");
        ScooterTricks.onChat(second, "lie down", FRIENDS); // someone else: obeyed
        assertTrick(helper, scooter, Trick.LIE_DOWN, "another speaker's command during the first one's cooldown");
        helper.runAfterDelay(ScooterTricks.SPEAKER_COOLDOWN_TICKS + 1, () -> {
            ScooterTricks.onChat(first, "roll over", FRIENDS);
            assertTrick(helper, scooter, Trick.ROLL_OVER, "the first speaker's command after the cooldown");
            helper.succeed();
        });
    }

    /**
     * A cooldown stamp from a later tick than now (another, longer-running server in the
     * same game session) must not block him. Regression for commands being ignored after
     * opening a second singleplayer world.
     */
    @GameTest(padding = PADDING)
    public void staleCooldownFromAnotherServerDoesNotBlock(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer speaker = speakerLookingAt(helper, scooter, new Vec3(5.5, 1.0, 2.5));
        int now = helper.getLevel().getServer().getTickCount();
        speaker.setAttached(Scooter.LAST_COMMAND_TICK, now + 5000);
        ScooterTricks.onChat(speaker, "roll over", FRIENDS);
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over with a stamp from a later tick");
        helper.assertValueEqual(speaker.getAttached(Scooter.LAST_COMMAND_TICK), now, "cooldown stamp after the command");
        helper.succeed();
    }

    /** Every trick works mid-chase: lie down and a right-click sit end it, flop and roll play at once. */
    @GameTest(padding = PADDING)
    public void everyTrickWorksMidChase(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            floor(helper);
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
            helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(6.5, 1.0, 4.5));
            for (var command : List.of(ScooterTricks.Command.LIE_DOWN,
                    ScooterTricks.Command.ROLL_OVER, ScooterTricks.Command.BANG_BANG)) {
                reset(scooter, false);
                ScooterChaseGoal chase = new ScooterChaseGoal(scooter);
                helper.assertTrue(chase.canStart(), "control: no chase before " + command);
                chase.start();
                ScooterTricks.perform(scooter, command);
                helper.assertFalse(chase.canContinueToUse(), "the chase went on after " + command);
                chase.stop();
            }
            // The owner's right-click sits him mid-chase too.
            reset(scooter, false);
            ScooterChaseGoal chase = new ScooterChaseGoal(scooter);
            helper.assertTrue(chase.canStart(), "control: no chase before the right-click");
            chase.start();
            rightClick(scooter, owner);
            helper.assertFalse(chase.canContinueToUse(), "the chase went on after the owner's right-click");
            chase.stop();
            reset(scooter, false);
            ScooterTricks.perform(scooter, ScooterTricks.Command.BANG_BANG);
            assertTrick(helper, scooter, Trick.BANG_BANG, "bang bang mid-chase");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void plainWolfIgnoresChat(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf wolf = tameWolf(helper, owner, new Vec3(2.5, 1.0, 2.5));
        wolf.setOrderedToSit(false);
        ServerPlayer speaker = speakerLookingAt(helper, wolf, new Vec3(5.5, 1.0, 2.5));
        for (String phrase : List.of("bang bang", "roll over", "lie down", "sit", "speak")) {
            ScooterTricks.clearCooldown(speaker);
            ScooterTricks.onChat(speaker, phrase, FRIENDS);
        }
        helper.assertFalse(wolf.isOrderedToSit(), "a plain wolf obeyed 'sit' or 'lie down'");
        helper.assertFalse(wolf.hasAttached(Scooter.STATE), "a plain wolf gained Scooter state");
        helper.succeed();
    }

    @GameTest(padding = PADDING, maxTicks = 60)
    public void timedTricksEndAndLyingEndsWhenUnsat(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        floor(helper);
        Wolf rolling = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        Wolf lying = makeScooter(helper, owner, new Vec3(5.5, 1.0, 5.5));
        ScooterTricks.perform(rolling, ScooterTricks.Command.ROLL_OVER);
        ScooterTricks.perform(lying, ScooterTricks.Command.LIE_DOWN);
        helper.runAfterDelay(5, () -> lying.setOrderedToSit(false)); // like an owner's right-click
        helper.runAfterDelay(6, () -> assertTrick(helper, lying, Trick.GET_UP, "lie down just after he was unsat"));
        helper.succeedWhen(() -> {
            assertTrick(helper, rolling, Trick.NONE, "roll over after it ends");
            assertTrick(helper, lying, Trick.NONE, "lie down after he was unsat and got up");
        });
    }

    // ----------------------------------------------------------------- chase

    @GameTest
    public void chaseTagAndPetRule(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(1.5, 1.0, 1.5));
        Cat stray = helper.spawnWithNoFreeWill(EntityTypes.CAT, new Vec3(2.5, 1.0, 1.5));
        Cat pet = helper.spawnWithNoFreeWill(EntityTypes.CAT, new Vec3(3.5, 1.0, 1.5));
        pet.tame(owner);
        LivingEntity sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new Vec3(4.5, 1.0, 1.5));
        Wolf wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(5.5, 1.0, 1.5));
        LivingEntity fox = helper.spawnWithNoFreeWill(EntityTypes.FOX, new Vec3(6.5, 1.0, 1.5));
        LivingEntity chicken = helper.spawnWithNoFreeWill(EntityTypes.CHICKEN, new Vec3(1.5, 1.0, 3.5));
        helper.assertTrue(ScooterChaseGoal.isQuarry(rabbit), "a rabbit is not quarry");
        for (LivingEntity other : List.of(stray, pet, sheep, wolf, fox, chicken)) {
            helper.assertFalse(ScooterChaseGoal.isQuarry(other), "a " + other.getType() + " is quarry");
        }
        // Only rabbits: 26.3 has no squirrel.
        List<EntityType<?>> tagged = new ArrayList<>();
        BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(Scooter.CHASES).forEach(holder -> tagged.add(holder.value()));
        helper.assertValueEqual(tagged, List.of(EntityTypes.RABBIT), "#gremlins:chased_by_pet");
        helper.succeed();
    }

    /**
     * He chases a rabbit like he can't stop: catches up fast, is still at it (and still
     * moving, not parked) well past 8 s, barks and growls throughout, and never hurts it.
     */
    @GameTest(padding = PADDING, maxTicks = 240)
    public void chasesARabbitObsessivelyWithoutHurtingIt(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        floor(helper);
        placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
        reset(scooter, false); // standing
        Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(6.5, 1.0, 6.5));
        float health = rabbit.getHealth();
        drainPackets(owner);
        helper.runBeforeTestEnd(() -> helper.getLevel().getServer().getPlayerList().remove(owner));
        long[] lockedOnAt = {-1};
        long[] caughtAt = {-1};
        double[] travelled = {0.0};
        Vec3[] last = {scooter.position()};
        List<Identifier> heard = new ArrayList<>();
        int[] lateNoises = {0};
        helper.onEachTick(() -> {
            if (helper.getTick() >= 220) {
                return; // judged below; entities may be cleared once the test ends
            }
            if (caughtAt[0] < 0 && scooter.distanceTo(rabbit) < ScooterChaseGoal.CAUGHT_UP) {
                caughtAt[0] = helper.getTick();
            }
            if (helper.getTick() >= 170) {
                helper.assertTrue(scooter.distanceTo(rabbit) < ScooterChaseGoal.CAUGHT_UP + 2.5,
                        "Scooter left the rabbit after " + helper.getTick() + " ticks ("
                                + scooter.distanceTo(rabbit) + " blocks)");
                travelled[0] += scooter.position().distanceTo(last[0]);
            }
            last[0] = scooter.position();
            List<Identifier> now = soundsHeard(owner);
            heard.addAll(now);
            if (lockedOnAt[0] < 0 && now.contains(Scooter.GROWL.location())) {
                lockedOnAt[0] = helper.getTick(); // the growl he gives as the chase starts
            }
            if (helper.getTick() >= 170) {
                lateNoises[0] += (int) now.stream()
                        .filter(id -> id.equals(Scooter.BARK.location()) || id.equals(Scooter.GROWL.location())).count();
            }
            helper.assertFalse(rabbit.isDeadOrDying(), "the rabbit died");
            helper.assertValueEqual(rabbit.getHealth(), health, "the rabbit's health");
        });
        helper.runAtTickTime(220, () -> {
            // The chase starts on a throttled 1-in-5 roll, so when it starts is left to
            // chance (in time for the checks from 8.5 s on, bar a one-in-a-million run of
            // bad rolls); once he has locked on he must be at the rabbit within 2.5 s.
            helper.assertTrue(lockedOnAt[0] >= 0 && lockedOnAt[0] <= 120,
                    "Scooter did not go for the rabbit within 120 ticks (locked on at " + lockedOnAt[0] + ")");
            helper.assertTrue(caughtAt[0] >= 0 && caughtAt[0] <= lockedOnAt[0] + 50,
                    "Scooter did not catch up with the rabbit within 50 ticks of locking on at "
                            + lockedOnAt[0] + " (caught at " + caughtAt[0] + ")");
            helper.assertTrue(travelled[0] > 1.5,
                    "Scooter stood still by the rabbit (moved " + travelled[0] + " blocks in the last 2.5 s)");
            long barks = heard.stream().filter(Scooter.BARK.location()::equals).count();
            long growls = heard.stream().filter(Scooter.GROWL.location()::equals).count();
            helper.assertTrue(barks >= 6, "only " + barks + " barks in 11 s of chasing");
            helper.assertTrue(growls >= 2, "only " + growls + " growls in 11 s of chasing");
            // Still in full cry after 8.5 s: the chase has no time limit.
            helper.assertTrue(lateNoises[0] >= 2, "only " + lateNoises[0] + " barks or growls after 8.5 s");
            helper.succeed();
        });
    }

    /** He lets go when his owner is far away, then rests a few seconds before the next chase. */
    @GameTest(padding = PADDING, maxTicks = 100)
    public void chaseLetsGoWhenOwnerIsFarThenRests(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        floor(helper);
        placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
        scooter.setNoAi(true); // only the goal under test acts
        reset(scooter, false); // standing
        helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(6.5, 1.0, 4.5));
        helper.runBeforeTestEnd(() -> helper.getLevel().getServer().getPlayerList().remove(owner));
        ScooterChaseGoal chase = new ScooterChaseGoal(scooter);
        helper.assertTrue(chase.canStart(), "control: the chase did not start");
        chase.start();
        placeOwner(helper, owner, new Vec3(1.5, 1.0, 4.5 + ScooterChaseGoal.OWNER_RANGE + 2.0));
        helper.assertFalse(chase.canContinueToUse(), "the chase went on with his owner far away");
        chase.stop();
        placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
        helper.assertFalse(chase.canStart(), "a new chase started without the rest");
        helper.runAfterDelay(ScooterChaseGoal.COOLDOWN_TICKS + 1, () -> {
            helper.assertTrue(chase.canStart(), "no new chase after the rest");
            helper.succeed();
        });
    }

    /**
     * When the chase starts, checked on the goal itself so wandering cannot blur it: what
     * he will chase, and that sitting, a distant owner or not being Scooter stop it.
     */
    @GameTest(padding = PADDING)
    public void chaseStartsOnlyForQuarryNearAFreeScooter(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            floor(helper);
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
            reset(scooter, false); // standing
            Vec3 quarryAt = new Vec3(6.5, 1.0, 4.5);

            Cat pet = helper.spawnWithNoFreeWill(EntityTypes.CAT, quarryAt);
            pet.tame(owner);
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started for a tamed cat");
            pet.discard();

            for (EntityType<? extends Mob> type : List.of(EntityTypes.CAT, EntityTypes.FOX, EntityTypes.CHICKEN)) {
                Mob other = helper.spawnWithNoFreeWill(type, quarryAt);
                helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started for a " + type);
                other.discard();
            }

            LivingEntity sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, quarryAt);
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started for a sheep");
            sheep.discard();

            Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, quarryAt);
            helper.assertTrue(new ScooterChaseGoal(scooter).canStart(), "control: no chase for a rabbit");

            scooter.setLeashedTo(owner, false);
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started while leashed");
            scooter.removeLeash();

            reset(scooter, true);
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started while sitting");
            reset(scooter, false);

            Scooter.setState(scooter, Scooter.state(scooter).withTrick(Trick.LIE_DOWN, helper.getLevel().getGameTime()));
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started while lying down");
            reset(scooter, false);

            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5 + ScooterChaseGoal.OWNER_RANGE + 5.0));
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started with the owner far away");
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));

            Wolf plain = tameWolf(helper, owner, new Vec3(1.5, 1.0, 6.5));
            plain.setOrderedToSit(false);
            helper.assertFalse(new ScooterChaseGoal(plain).canStart(), "a plain wolf started a chase");
            rabbit.discard();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void chaseNeedsLineOfSight(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            floor(helper);
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
            reset(scooter, false); // standing
            // A rabbit walled in with stone on every side.
            for (int x = 5; x <= 7; x++) {
                for (int y = 1; y <= 3; y++) {
                    for (int z = 3; z <= 5; z++) {
                        if (x != 6 || y != 2 || z != 4) {
                            helper.setBlock(x, y, z, Blocks.STONE);
                        }
                    }
                }
            }
            Rabbit hidden = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(6.5, 2.0, 4.5));
            helper.assertFalse(new ScooterChaseGoal(scooter).canStart(), "chase started for a rabbit he cannot see");
            Rabbit visible = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(1.5, 1.0, 7.5));
            helper.assertTrue(new ScooterChaseGoal(scooter).canStart(), "control: no chase for a rabbit in view");
            hidden.discard();
            visible.discard();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void chaseGrowlsOnceAndStopsWhenToldToSit(GameTestHelper helper) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            floor(helper);
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 4.5));
            reset(scooter, false); // standing
            Rabbit rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, new Vec3(6.5, 1.0, 4.5));
            soundsHeard(owner); // drain

            ScooterChaseGoal chase = new ScooterChaseGoal(scooter);
            helper.assertTrue(chase.canStart(), "control: the chase did not start");
            chase.start();
            List<Identifier> heard = soundsHeard(owner);
            helper.assertValueEqual(heard.stream().filter(Scooter.GROWL.location()::equals).count(), 1L,
                    "growls heard as the chase started (heard " + heard + ")");
            helper.assertTrue(chase.canContinueToUse(), "control: the chase stopped on its own");

            rightClick(scooter, owner);
            helper.assertFalse(chase.canContinueToUse(), "the chase went on after his owner sat him");
            chase.stop();
            rabbit.discard();
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    @GameTest(padding = PADDING)
    public void speakPlaysHisBark(GameTestHelper helper) {
        ServerPlayer listener = helper.makeMockServerPlayerInLevel();
        try {
            placeOwner(helper, listener, new Vec3(5.5, 1.0, 2.5));
            Wolf scooter = makeScooter(helper, listener, new Vec3(2.5, 1.0, 2.5));
            soundsHeard(listener); // drain
            ScooterTricks.perform(scooter, ScooterTricks.Command.SPEAK);
            List<Identifier> heard = soundsHeard(listener);
            helper.assertValueEqual(heard, List.of(Scooter.BARK.location()), "sounds heard after speak");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(listener);
        }
        helper.succeed();
    }

    /** sounds.json lists his own OGGs (all present) under vanilla subtitles, so no subtitle names him. */
    @GameTest
    public void soundsUseHisRecordingsAndVanillaSubtitles(GameTestHelper helper) {
        JsonObject sounds = JsonParser.parseString(new String(readResource(helper, "assets/gremlins/sounds.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        Map<String, List<String>> expected = Map.of(
                "entity.wolf.yap", List.of("gremlins:entity/wolf_extra/yap1", "gremlins:entity/wolf_extra/yap2",
                        "gremlins:entity/wolf_extra/yap3"),
                "entity.wolf.grumble", List.of("gremlins:entity/wolf_extra/grumble"));
        Map<String, String> subtitles = Map.of(
                "entity.wolf.yap", "subtitles.entity.wolf.bark",
                "entity.wolf.grumble", "subtitles.entity.wolf.growl");
        helper.assertValueEqual(sounds.keySet(), expected.keySet(), "sound events in sounds.json");
        for (var entry : expected.entrySet()) {
            JsonObject event = sounds.getAsJsonObject(entry.getKey());
            List<String> files = new ArrayList<>();
            event.getAsJsonArray("sounds").forEach(e -> files.add(e.getAsString()));
            helper.assertValueEqual(files, entry.getValue(), "sounds of " + entry.getKey());
            helper.assertValueEqual(event.get("subtitle").getAsString(), subtitles.get(entry.getKey()),
                    "subtitle of " + entry.getKey());
            for (String file : files) {
                Identifier id = Identifier.parse(file);
                byte[] ogg = readResource(helper, "assets/" + id.getNamespace() + "/sounds/" + id.getPath() + ".ogg");
                helper.assertTrue(ogg.length > 64 && new String(ogg, 0, 4, StandardCharsets.US_ASCII).equals("OggS")
                        && new String(ogg, 29, 6, StandardCharsets.US_ASCII).equals("vorbis"),
                        file + " is not an Ogg Vorbis file");
            }
            helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(Gremlins.id(entry.getKey())),
                    "gremlins:" + entry.getKey() + " is not registered");
        }
        helper.succeed();
    }

    // ------------------------------------------------------------- secrecy

    /**
     * What a mod list shows of the mod (its name, description and links) neither names
     * him nor leads anywhere that does: there are no contact links at all, since the
     * project's pages describe him.
     */
    @GameTest
    public void theModsOwnDescriptionNeverNamesHimOrLinksAnywhere(GameTestHelper helper) {
        ModMetadata metadata = FabricLoader.getInstance().getModContainer(Gremlins.MOD_ID).orElseThrow().getMetadata();
        helper.assertFalse(metadata.getDescription().isBlank(), "control: the mod has no description");
        for (String shown : List.of(metadata.getId(), metadata.getName(), metadata.getDescription())) {
            helper.assertFalse(shown.toLowerCase(java.util.Locale.ROOT).contains("scooter"), "the mod's metadata names him: " + shown);
        }
        helper.assertValueEqual(metadata.getContact().asMap(), Map.of(), "the mod's contact links");
        helper.succeed();
    }

    /**
     * No ID the module registers, syncs or saves names him: a client missing the mod
     * lists registry IDs on its disconnect screen, and command completion lists item and
     * sound IDs.
     */
    @GameTest
    public void registeredIdsNeverNameHim(GameTestHelper helper) {
        List<String> ids = new ArrayList<>();
        BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(Gremlins.MOD_ID))
                .forEach(id -> ids.add("item " + id));
        BuiltInRegistries.SOUND_EVENT.keySet().stream().filter(id -> id.getNamespace().equals(Gremlins.MOD_ID))
                .forEach(id -> ids.add("sound " + id));
        helper.getLevel().registryAccess().lookupOrThrow(Registries.WOLF_VARIANT).keySet().stream()
                .filter(id -> id.getNamespace().equals(Gremlins.MOD_ID)).forEach(id -> ids.add("wolf variant " + id));
        BuiltInRegistries.ENTITY_TYPE.getTags()
                .filter(tag -> tag.key().location().getNamespace().equals(Gremlins.MOD_ID))
                .forEach(tag -> ids.add("entity tag " + tag.key().location()));
        ids.add("attachment " + Scooter.STATE.identifier());
        ids.add("attachment " + Scooter.LAST_COMMAND_TICK.identifier());
        ids.add("attachment " + Scooter.COMING.identifier());
        ids.add("attachment " + Scooter.RATTLE_AT.identifier());
        ids.add("saved data " + ScooterRecord.TYPE.id());
        ids.add("texture " + ScooterHatSpec.TEXTURE_PATH);
        helper.assertTrue(readResource(helper, "assets/gremlins/" + ScooterHatSpec.TEXTURE_PATH).length > 0,
                "control: the hat texture is not where its path says");
        helper.assertTrue(ids.contains("item gremlins:dog_treats"), "control: the treats are not among " + ids);
        helper.assertTrue(ids.stream().anyMatch(id -> id.startsWith("wolf variant ")), "control: no gremlins wolf variant found");
        List<String> naming = ids.stream().filter(id -> id.toLowerCase(java.util.Locale.ROOT).contains("scooter")).toList();
        helper.assertTrue(naming.isEmpty(), "IDs that name him: " + naming);
        helper.succeed();
    }

    // --------------------------------------------------- leash, void, sitting

    /** Only his owner can leash him; a stranger's lead does nothing and is kept. */
    @GameTest(padding = PADDING)
    public void onlyHisOwnerCanLeashHim(GameTestHelper helper) {
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        ServerPlayer stranger = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        for (ServerPlayer player : List.of(owner, stranger)) {
            Vec3 at = helper.absoluteVec(new Vec3(4.0, 1.0, 2.5));
            player.snapTo(at.x, at.y, at.z, 90.0F, 0.0F);
        }
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        scooter.interact(stranger, InteractionHand.MAIN_HAND, scooter.position());
        helper.assertFalse(scooter.isLeashed(), "a stranger leashed him");
        helper.assertValueEqual(stranger.getMainHandItem().getCount(), 1, "the stranger's leads after trying");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        scooter.interact(owner, InteractionHand.MAIN_HAND, scooter.position());
        helper.assertTrue(scooter.isLeashed() && scooter.getLeashHolder() == owner, "his owner could not leash him");
        helper.succeed();
    }

    /** Below the world he is moved to his owner, or to the spawn point if his owner is away, unhurt. */
    @GameTest(padding = PADDING)
    public void belowTheWorldHeIsRescued(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        BlockPos spawn = groundAtSpawn(level);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(4.5, 1.0, 4.5));
            float full = scooter.getHealth();
            scooter.teleportTo(scooter.getX(), level.getMinY() - 70.0, scooter.getZ());
            scooter.checkBelowWorld();
            helper.assertTrue(scooter.isAlive(), "he died below the world");
            helper.assertValueEqual(scooter.getHealth(), full, "his health after falling out of the world");
            helper.assertTrue(scooter.position().distanceTo(owner.position()) < 2.0,
                    "he was not brought to his owner (" + scooter.position() + " vs " + owner.position() + ")");

            ServerPlayer away = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // not in the player list: offline
            Wolf stray = makeScooter(helper, away, new Vec3(6.5, 1.0, 6.5));
            stray.teleportTo(stray.getX(), level.getMinY() - 70.0, stray.getZ());
            stray.checkBelowWorld();
            helper.assertTrue(stray.isAlive() && stray.getHealth() == full, "with his owner away he was hurt below the world");
            assertNearSpawnOnGround(helper, stray, spawn, "with his owner away");
            stray.discard();
        } finally {
            level.getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    /**
     * His owner stands on a block shorter than a full block (farmland, a bottom slab):
     * he lands beside his owner at the owner's level, not down in a cave or at spawn.
     */
    @GameTest(padding = PADDING)
    public void rescuedToAnOwnerStandingOnFarmlandOrASlab(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        groundAtSpawn(level);
        // A sealed cave under the owner's spots, to catch any dive through the floor.
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(x, -1, z, Blocks.AIR);
                helper.setBlock(x, -2, z, Blocks.AIR);
                helper.setBlock(x, -3, z, Blocks.STONE);
            }
        }
        helper.setBlock(2, 1, 2, Blocks.FARMLAND);
        helper.setBlock(5, 1, 5, Blocks.SMOOTH_STONE_SLAB); // bottom half by default
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            for (var spot : List.of(new Vec3(2.5, 1.0 + 15.0 / 16.0, 2.5), new Vec3(5.5, 1.5, 5.5))) {
                Vec3 at = helper.absoluteVec(spot);
                owner.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
                Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 2.0, 6.5));
                scooter.teleportTo(scooter.getX(), level.getMinY() - 70.0, scooter.getZ());
                scooter.checkBelowWorld();
                helper.assertTrue(scooter.position().distanceTo(owner.position()) < 2.0
                                && Math.abs(scooter.getY() - owner.getY()) < 0.6,
                        "with his owner on " + level.getBlockState(BlockPos.containing(at.x, at.y - 0.1, at.z))
                                + " he landed at " + scooter.position() + ", not beside his owner at " + owner.position());
                scooter.discard();
            }
        } finally {
            level.getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    /**
     * A column whose top has no room to stand (a pillar to the build limit) with a sealed
     * cave inside: the search moves on to a neighbouring column's surface instead of
     * diving into the cave.
     */
    @GameTest(padding = PADDING)
    public void landingSearchSkipsABlockedColumnInsteadOfDivingIntoACave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        BlockPos column = helper.absolutePos(new BlockPos(3, 1, 3));
        for (int y = column.getY(); y <= level.getMaxY(); y++) {
            boolean cave = y == column.getY() + 1 || y == column.getY() + 2;
            level.setBlock(new BlockPos(column.getX(), y, column.getZ()),
                    cave ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
        }
        Vec3 landing = Scooter.safeLandingNear(level, column);
        helper.assertTrue(landing != null, "no landing found near the pillar");
        BlockPos landed = BlockPos.containing(landing);
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, landed.getX(), landed.getZ());
        // The neighbouring column's surface is the test area's barrier roof here; any
        // column top will do, as long as it is not the pillar's cave.
        helper.assertTrue(landed.getX() != column.getX() || landed.getZ() != column.getZ(),
                "landed in the pillar column at " + landing + " (cave at y " + (column.getY() + 1) + ")");
        helper.assertTrue(Math.abs(landing.y - surface) < 0.01,
                "landed at " + landing + ", not on top of its column (surface y " + surface + ")");
        // Clean up the pillar above the test area.
        for (int y = column.getY(); y <= level.getMaxY(); y++) {
            level.setBlock(new BlockPos(column.getX(), y, column.getZ()), Blocks.AIR.defaultBlockState(), 2);
        }
        helper.succeed();
    }

    /**
     * His owner is high above the ground (flying, gliding, falling): he lands on the
     * ground near the owner in the same dimension, not at the world spawn.
     */
    @GameTest(padding = PADDING)
    public void rescuedBelowAnOwnerHighAboveTheGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        clearBarrierRoof(helper);
        groundAtSpawn(level);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            Vec3 at = helper.absoluteVec(new Vec3(3.5, 11.0, 3.5)); // 10 blocks above the floor's top
            owner.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 6.5));
            scooter.teleportTo(scooter.getX(), level.getMinY() - 70.0, scooter.getZ());
            scooter.checkBelowWorld();
            double floorTop = helper.absoluteVec(new Vec3(0, 1.0, 0)).y;
            helper.assertTrue(scooter.level() == level && Math.abs(scooter.getY() - floorTop) < 0.01
                            && Math.abs(scooter.getX() - owner.getX()) < 2.0 && Math.abs(scooter.getZ() - owner.getZ()) < 2.0,
                    "with his owner 10 blocks up he landed at " + scooter.position() + ", not on the floor below "
                            + owner.position());
            scooter.discard();
        } finally {
            level.getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    /** Powder snow has no collision until something stands in it: never land inside it. */
    @GameTest(padding = PADDING)
    public void landingSkipsPowderSnow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        clearBarrierRoof(helper);
        BlockPos column = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.setBlock(3, 1, 3, Blocks.POWDER_SNOW);
        Vec3 landing = Scooter.safeLandingNear(level, column);
        helper.assertTrue(landing != null, "control: no landing near the powder snow");
        BlockPos landed = BlockPos.containing(landing.x, landing.y + 0.1, landing.z);
        helper.assertFalse(level.getBlockState(landed).is(Blocks.POWDER_SNOW),
                "he would land inside powder snow at " + landing);
        helper.succeed();
    }

    /**
     * The test area has a barrier roof 8 blocks up, which surface searches would treat
     * as the ground; remove it over the floor so the floor is the surface.
     */
    private static void clearBarrierRoof(GameTestHelper helper) {
        for (int x = -4; x < 12; x++) {
            for (int z = -4; z < 12; z++) {
                for (int y = 2; y < 16; y++) {
                    if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.BARRIER)) {
                        helper.setBlock(x, y, z, Blocks.AIR);
                    }
                }
            }
        }
    }

    /** If his owner is below the world too, he goes to the spawn point, not to his owner. */
    @GameTest(padding = PADDING)
    public void ownerBelowTheWorldIsNotADestination(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        BlockPos spawn = groundAtSpawn(level);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            Wolf scooter = makeScooter(helper, owner, new Vec3(4.5, 1.0, 4.5));
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
            owner.snapTo(at.x, level.getMinY() - 70.0, at.z, 0.0F, 0.0F);
            scooter.teleportTo(scooter.getX(), level.getMinY() - 70.0, scooter.getZ());
            scooter.checkBelowWorld();
            helper.assertTrue(scooter.isAlive(), "he died below the world");
            assertNearSpawnOnGround(helper, scooter, spawn, "with his owner below the world");
            scooter.discard();
        } finally {
            level.getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    /** A leashed Scooter rescued from the void is let off the lead, and the lead drops as an item. */
    @GameTest(padding = PADDING)
    public void voidRescueDropsTheLead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        floor(helper);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        try {
            placeOwner(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
            scooter.setLeashedTo(owner, true);
            helper.assertTrue(scooter.isLeashed(), "control: he could not be leashed");
            scooter.teleportTo(scooter.getX(), level.getMinY() - 70.0, scooter.getZ());
            scooter.checkBelowWorld();
            helper.assertFalse(scooter.isLeashed(), "he is still on the lead after the rescue");
            List<ItemEntity> leads = level.getEntitiesOfClass(ItemEntity.class, scooter.getBoundingBox().inflate(3.0),
                    item -> item.getItem().is(Items.LEAD));
            helper.assertValueEqual(leads.size(), 1, "lead items dropped where he was rescued to");
            leads.forEach(ItemEntity::discard);
        } finally {
            level.getServer().getPlayerList().remove(owner);
        }
        helper.succeed();
    }

    /**
     * Below the End with his owner offline: the End's column is void, so he must go to
     * the world spawn in its own dimension (the overworld), on solid ground, alive.
     */
    @GameTest(maxTicks = 40)
    public void rescuedFromTheEndToTheWorldSpawn(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel().getServer().overworld();
        BlockPos spawn = groundAtSpawn(overworld);
        // Keep the spawn chunk loaded, so the dog moved there can be looked up.
        overworld.setChunkForced(spawn.getX() >> 4, spawn.getZ() >> 4, true);
        helper.runAfterDelay(5, () -> {
            try {
                ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
                helper.assertTrue(end != null, "control: the test server has no End");
                ServerPlayer away = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // offline
                Wolf wolf = EntityTypes.WOLF.create(end, EntitySpawnReason.MOB_SUMMONED);
                wolf.snapTo(20000.5, end.getMinY() - 70.0, 20000.5, 0.0F, 0.0F);
                Scooter.makeScooter(wolf, away);
                helper.assertTrue(end.addFreshEntity(wolf), "control: the End refused the wolf");
                UUID id = wolf.getUUID();
                float full = wolf.getHealth();
                wolf.checkBelowWorld();
                Entity found = null;
                for (ServerLevel candidate : helper.getLevel().getServer().getAllLevels()) {
                    Entity entity = candidate.getEntity(id);
                    if (entity != null && !entity.isRemoved()) {
                        found = entity;
                    }
                }
                helper.assertTrue(found instanceof Wolf, "he is gone after the rescue: " + found);
                Wolf rescued = (Wolf) found;
                helper.assertTrue(rescued.isAlive() && rescued.getHealth() == full, "he was hurt below the End");
                helper.assertTrue(Scooter.isScooter(rescued), "the rescued wolf is not Scooter any more");
                helper.assertTrue(rescued.level() == overworld,
                        "he was not moved to the world spawn's dimension: " + rescued.level());
                assertNearSpawnOnGround(helper, rescued, spawn, "rescued from the End");
                rescued.discard();
                helper.succeed();
            } finally {
                overworld.setChunkForced(spawn.getX() >> 4, spawn.getZ() >> 4, false);
            }
        });
    }

    /**
     * The world spawn column of the test world is empty void, so put one block of ground
     * at the spawn point (idempotent, shared by tests) and return the spawn position.
     */
    private static BlockPos groundAtSpawn(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        BlockPos spawn = overworld.getRespawnData().pos();
        overworld.setBlockAndUpdate(spawn.below(), Blocks.STONE.defaultBlockState());
        return spawn;
    }

    private static void assertNearSpawnOnGround(GameTestHelper helper, Wolf wolf, BlockPos spawn, String when) {
        helper.assertTrue(Math.abs(wolf.getX() - (spawn.getX() + 0.5)) < 2.0 && Math.abs(wolf.getZ() - (spawn.getZ() + 0.5)) < 2.0,
                when + ", he was not moved to the spawn point (" + wolf.position() + " vs " + spawn + ")");
        BlockPos below = BlockPos.containing(wolf.getX(), wolf.getY() - 0.5, wolf.getZ());
        helper.assertFalse(wolf.level().getBlockState(below).getCollisionShape(wolf.level(), below).isEmpty(),
                when + ", he is not on solid ground (" + wolf.position() + ", below: " + wolf.level().getBlockState(below) + ")");
    }

    /** A flop or roll while he sits leaves him sitting afterwards. */
    @GameTest(padding = PADDING, maxTicks = 120)
    public void aTrickDoesNotUndoSitting(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer stranger = speakerLookingAt(helper, scooter, new Vec3(6.5, 1.0, 2.5));
        reset(scooter, true);
        say(scooter, stranger, "roll over");
        assertTrick(helper, scooter, Trick.ROLL_OVER, "roll over while sitting");
        helper.runAfterDelay(Trick.ROLL_OVER.durationTicks + 5, () -> {
            assertTrick(helper, scooter, Trick.NONE, "after the roll");
            helper.assertTrue(scooter.isOrderedToSit(), "the roll undid his sit order");
            helper.assertTrue(scooter.isInSittingPose(), "he is not sitting after the roll");
            helper.succeed();
        });
    }

    /** During a trick in water he still keeps himself afloat (the trick must not block swimming). */
    @GameTest(padding = PADDING, maxTicks = 80)
    public void staysAfloatDuringATrickInWater(GameTestHelper helper) {
        floor(helper);
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                for (int y = 1; y <= 4; y++) {
                    boolean wall = x == 0 || x == 5 || z == 0 || z == 5;
                    helper.setBlock(x, y, z, wall ? Blocks.GLASS : Blocks.WATER);
                }
            }
        }
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(2.5, 4.6, 2.5));
        reset(scooter, false);
        ScooterTricks.perform(scooter, ScooterTricks.Command.BANG_BANG);
        double surface = helper.absoluteVec(new Vec3(0, 5.0, 0)).y;
        helper.runAtTickTime(60, () -> {
            assertTrick(helper, scooter, Trick.BANG_BANG, "control: the flop is still playing");
            // Afloat he bobs between the surface and a block under it; sinking he is 1.8 blocks
            // down by now. (A limit of one block failed whenever a bob happened to be at its lowest.)
            helper.assertTrue(scooter.getY() > surface - 1.4,
                    "he sank during the flop (" + (surface - scooter.getY()) + " blocks below the surface)");
            helper.succeed();
        });
    }

    // -------------------------------------------------------------- no harm

    /**
     * When a mob hurts his owner, a plain wolf goes for it; Scooter does not. Husks, not
     * zombies, because zombies burn in daylight and that would blur the health check.
     */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void neverDefendsHisOwnerByAttacking(GameTestHelper helper) {
        floor(helper);
        ServerPlayer scootersOwner = vulnerableOwner(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer wolfsOwner = vulnerableOwner(helper, new Vec3(6.5, 1.0, 6.5));
        helper.runBeforeTestEnd(() -> {
            helper.getLevel().getServer().getPlayerList().remove(scootersOwner);
            helper.getLevel().getServer().getPlayerList().remove(wolfsOwner);
        });
        Wolf scooter = makeScooter(helper, scootersOwner, new Vec3(1.5, 1.0, 3.5));
        reset(scooter, false); // standing
        Wolf control = tameWolf(helper, wolfsOwner, new Vec3(6.5, 1.0, 4.5));
        Mob zombieA = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 1.0, 1.5));
        Mob zombieB = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(4.5, 1.0, 6.5));
        float health = zombieA.getHealth();
        ServerLevel level = helper.getLevel();
        scootersOwner.hurtServer(level, level.damageSources().mobAttack(zombieA), 1.0F);
        wolfsOwner.hurtServer(level, level.damageSources().mobAttack(zombieB), 1.0F);
        helper.assertTrue(scootersOwner.getLastHurtByMob() == zombieA, "control: the owner was not hurt by the zombie");
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(wentFor(control, zombieB), "control: the plain wolf did not go for the husk");
            helper.assertTrue(scooter.getTarget() == null, "Scooter has a target: " + scooter.getTarget());
            helper.assertValueEqual(zombieA.getHealth(), health, "the health of the zombie that hurt his owner");
            helper.succeed();
        });
    }

    /** When his owner hits a mob, a plain wolf joins in; Scooter does not. */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void neverJoinsHisOwnersFight(GameTestHelper helper) {
        floor(helper);
        ServerPlayer scootersOwner = vulnerableOwner(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer wolfsOwner = vulnerableOwner(helper, new Vec3(6.5, 1.0, 6.5));
        helper.runBeforeTestEnd(() -> {
            helper.getLevel().getServer().getPlayerList().remove(scootersOwner);
            helper.getLevel().getServer().getPlayerList().remove(wolfsOwner);
        });
        Wolf scooter = makeScooter(helper, scootersOwner, new Vec3(1.5, 1.0, 3.5));
        reset(scooter, false); // standing
        Wolf control = tameWolf(helper, wolfsOwner, new Vec3(6.5, 1.0, 4.5));
        Mob sheepA = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new Vec3(3.5, 1.0, 1.5));
        Mob sheepB = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new Vec3(4.5, 1.0, 6.5));
        float health = sheepA.getHealth();
        scootersOwner.setLastHurtMob(sheepA);
        wolfsOwner.setLastHurtMob(sheepB);
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(wentFor(control, sheepB), "control: the plain wolf did not join in");
            helper.assertTrue(scooter.getTarget() == null, "Scooter has a target: " + scooter.getTarget());
            helper.assertValueEqual(sheepA.getHealth(), health, "the health of the sheep his owner hit");
            helper.succeed();
        });
    }

    /** A mob that hits him (he takes no damage) or is recorded as his attacker gets no reply. */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void neverRetaliates(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        reset(scooter, false); // standing
        Wolf control = helper.spawn(EntityTypes.WOLF, new Vec3(6.5, 1.0, 6.5));
        Mob zombieA = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(3.5, 1.0, 1.5));
        Mob zombieB = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new Vec3(4.5, 1.0, 6.5));
        float health = zombieA.getHealth();
        // A few ticks in, so the hurt timestamps are not 0 (which the goal reads as "nothing new").
        helper.runAtTickTime(5, () -> {
            helper.hurt(scooter, level.damageSources().mobAttack(zombieA), 4.0F);
            scooter.setLastHurtByMob(zombieA); // as if the hit had landed
            helper.hurt(control, level.damageSources().mobAttack(zombieB), 4.0F);
        });
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(wentFor(control, zombieB), "control: the plain wolf did not retaliate");
            helper.assertTrue(scooter.getTarget() == null, "Scooter has a target: " + scooter.getTarget());
            helper.assertFalse(scooter.isAngry(), "Scooter is angry");
            helper.assertValueEqual(zombieA.getHealth(), health, "the health of the zombie that hit him");
            helper.succeed();
        });
    }

    /** The backstops: no target, no anger and no bite damage, even when asked directly. */
    @GameTest(padding = PADDING)
    public void cannotBeMadeToTargetAngerOrBite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        Wolf control = tameWolf(helper, owner, new Vec3(5.5, 1.0, 1.5));
        Mob sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new Vec3(3.5, 1.0, 1.5));
        float health = sheep.getHealth();

        control.setTarget(sheep);
        helper.assertValueEqual(control.getTarget(), sheep, "control: a plain wolf's target");
        scooter.setTarget(sheep);
        helper.assertTrue(scooter.getTarget() == null, "setTarget gave Scooter a target");

        control.setPersistentAngerEndTime(level.getGameTime() + 600);
        helper.assertTrue(control.isAngry(), "control: a plain wolf did not get angry");
        scooter.setPersistentAngerEndTime(level.getGameTime() + 600);
        scooter.startPersistentAngerTimer();
        helper.assertFalse(scooter.isAngry(), "Scooter got angry");
        scooter.setPersistentAngerTarget(EntityReference.of(sheep));
        helper.assertTrue(scooter.getPersistentAngerTarget() == null, "Scooter got an anger target");

        helper.assertFalse(scooter.doHurtTarget(level, sheep), "Scooter's bite landed");
        helper.assertValueEqual(sheep.getHealth(), health, "the sheep's health after Scooter's bite");
        helper.assertTrue(control.doHurtTarget(level, sheep), "control: a plain wolf's bite missed");
        helper.succeed();
    }

    /** True if the wolf is targeting the mob or has already bitten (or killed) it. */
    private static boolean wentFor(Wolf wolf, Mob mob) {
        return wolf.getTarget() == mob || mob.getHealth() < mob.getMaxHealth() || !mob.isAlive();
    }

    /**
     * An in-level mock player that mobs can actually hurt and whose hurt/hit timestamps
     * the wolf target goals notice: in-level mocks are creative, count as "client not
     * loaded yet" (which makes a ServerPlayer invulnerable), and never tick, so their
     * timestamps would stay 0, which the goals treat as "nothing new".
     */
    private static ServerPlayer vulnerableOwner(GameTestHelper helper, Vec3 relative) {
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        owner.getAbilities().invulnerable = false;
        owner.tickCount = 100;
        try {
            Method markLoaded = ServerGamePacketListenerImpl.class.getDeclaredMethod("markClientLoaded");
            markLoaded.setAccessible(true);
            markLoaded.invoke(owner.connection);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot mark the mock player's client as loaded", e);
        }
        placeOwner(helper, owner, relative);
        return owner;
    }

    // ---------------------------------------------------------------- helpers

    /** Sound events sent to an in-level mock player since the last drain. */
    static List<Identifier> soundsHeard(ServerPlayer player) {
        List<Identifier> heard = new ArrayList<>();
        drainPackets(player).forEach(packet -> collectSounds(packet, heard));
        return heard;
    }

    /** System chat messages sent to an in-level mock player since the last drain. */
    static int systemMessagesReceived(ServerPlayer player) {
        return (int) drainPackets(player).stream().filter(ClientboundSystemChatPacket.class::isInstance).count();
    }

    /**
     * Packets sent to an in-level mock player since the last call. Its connection sits on
     * an EmbeddedChannel with no encoder, so outbound packets queue up as objects. The
     * server holds back flushing for the players it knew at the start of a tick, so the
     * channel is flushed first: without that a packet sent this tick is not seen yet.
     */
    static List<Object> drainPackets(ServerPlayer player) {
        List<Object> packets = new ArrayList<>();
        try {
            Field connectionField = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
            connectionField.setAccessible(true);
            Connection connection = (Connection) connectionField.get(player.connection);
            Field channelField = Connection.class.getDeclaredField("channel");
            channelField.setAccessible(true);
            EmbeddedChannel channel = (EmbeddedChannel) channelField.get(connection);
            channel.flush();
            Object message;
            while ((message = channel.readOutbound()) != null) {
                packets.add(message);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot read the mock player's packets", e);
        }
        return packets;
    }

    static void collectSounds(Object packet, List<Identifier> heard) {
        if (packet instanceof ClientboundSoundPacket sound) {
            sound.getSound().unwrapKey().ifPresentOrElse(
                    key -> heard.add(key.identifier()), () -> heard.add(sound.getSound().value().location()));
        } else if (packet instanceof ClientboundBundlePacket bundle) {
            bundle.subPackets().forEach(sub -> collectSounds(sub, heard));
        }
    }

    static byte[] readResource(GameTestHelper helper, String path) {
        try (InputStream in = ScooterGameTests.class.getClassLoader().getResourceAsStream(path)) {
            helper.assertTrue(in != null, path + " is not on the classpath");
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void assertIsScooter(GameTestHelper helper, Wolf wolf, ServerPlayer owner) {
        helper.assertTrue(Scooter.isScooter(wolf), "not marked as Scooter");
        helper.assertTrue(wolf.isTame(), "not tame");
        helper.assertValueEqual(wolf.getOwnerReference().getUUID(), owner.getUUID(), "owner");
        helper.assertTrue(wolf.isOrderedToSit(), "not sitting");
        helper.assertValueEqual(wolf.getCustomName(), Component.literal(Scooter.NAME), "custom name");
        helper.assertTrue(wolf.isPermanentlyInvulnerable(), "not invulnerable");
        helper.assertValueEqual(wolf.getAttribute(Attributes.SCALE).getBaseValue(), 1.1, "scale");
        helper.assertTrue(wolf.isBaby(), "not a puppy");
        helper.assertTrue(wolf.isAgeLocked(), "not age-locked");
        helper.assertValueEqual(wolf.get(DataComponents.WOLF_VARIANT).unwrapKey().orElseThrow(), Scooter.VARIANT,
                "wolf variant");
        helper.assertValueEqual(wolf.get(DataComponents.WOLF_SOUND_VARIANT).unwrapKey().orElseThrow(),
                WolfSoundVariants.CUTE, "wolf sound variant");
        helper.assertValueEqual(wolf.getCollarColor(), DyeColor.RED, "collar colour");
    }

    /** Makes a Scooter directly (no world record), sitting, at a relative position. */
    static Wolf makeScooter(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        Wolf wolf = helper.spawn(EntityTypes.WOLF, relative);
        Scooter.makeScooter(wolf, owner);
        return wolf;
    }

    static Wolf tameWolf(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        Wolf wolf = helper.spawn(EntityTypes.WOLF, relative);
        wolf.tame(owner);
        return wolf;
    }

    static ServerPlayer speakerLookingAt(GameTestHelper helper, Wolf wolf, Vec3 relative) {
        ServerPlayer speaker = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        FRIENDS.addFriend(speaker.getUUID());
        Vec3 at = helper.absoluteVec(relative);
        // Aim by hand: ServerPlayer.lookAt sends a packet, and a mock player has no connection.
        Vec3 d = wolf.getBoundingBox().getCenter().subtract(at.x, at.y + speaker.getEyeHeight(), at.z);
        float yRot = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
        float xRot = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        speaker.snapTo(at.x, at.y, at.z, yRot, xRot);
        speaker.setYHeadRot(yRot);
        return speaker;
    }

    static void placeOwner(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        Vec3 at = helper.absoluteVec(relative);
        owner.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
    }

    /** Says a message with the speaker's cooldown cleared first, so a test can issue several. */
    private static void say(Wolf scooter, ServerPlayer speaker, String message) {
        ScooterTricks.clearCooldown(speaker);
        ScooterTricks.onChat(speaker, message, FRIENDS);
    }

    static void reset(Wolf scooter, boolean sitting) {
        Scooter.setState(scooter, Scooter.state(scooter).idle());
        scooter.setOrderedToSit(sitting);
        scooter.setInSittingPose(sitting);
    }

    private static void assertNear(GameTestHelper helper, float actual, float expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < 1.0e-3F, what + ": expected " + expected + ", got " + actual);
    }

    static void assertTrick(GameTestHelper helper, Wolf scooter, Trick expected, String what) {
        helper.assertValueEqual(Scooter.state(scooter).trick(), expected, "trick after '" + what + "'");
    }

    /**
     * A stone floor under the structure's 8x8 area and 4 blocks beyond it (into the
     * padding), so mobs can walk and nothing pushed past the edge falls.
     */
    static void floor(GameTestHelper helper) {
        for (int x = -4; x < 12; x++) {
            for (int z = -4; z < 12; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
            }
        }
    }

    private static int scootersNear(GameTestHelper helper, Vec3 at) {
        return helper.getLevel().getEntitiesOfClass(
                Wolf.class, new AABB(at, at).inflate(8), Scooter::isScooter).size();
    }

    private static int collarsHeld(ServerPlayer player) {
        return player.getInventory().countItem(Scooter.COLLAR);
    }

    private static int treatsHeld(ServerPlayer player) {
        return player.getInventory().countItem(Scooter.TREATS);
    }

    static CommandSourceStack capture(ServerLevel level, List<String> output) {
        CommandSource source = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            // True, like a real player or the console, so broadcasting feedback would reach other operators.
            @Override
            public boolean shouldInformAdmins() {
                return true;
            }
        };
        return level.getServer().createCommandSourceStack().withSource(source);
    }
}
