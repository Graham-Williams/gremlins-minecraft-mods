package com.grahamwilliams.gremlins.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.grahamwilliams.gremlins.Gremlins;
import com.grahamwilliams.gremlins.witherwings.WitherWings;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.item.equipment.trim.TrimPatterns;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Server game tests for the gremlins mod, run headless by {@code ./gradlew runGameTest}
 * (which {@code ./gradlew build} depends on through {@code check}).
 *
 * <p>These run against a real dedicated-server instance of the targeted Minecraft
 * version, so they exercise the real registries, the real datapack recipe loader and
 * the real command dispatcher. They are what makes a Minecraft version port
 * checkable without launching a client.
 */
public class GremlinsGameTests {
    /** Set by the Gradle run config from {@code mod_version} in gradle.properties. */
    private static final String EXPECTED_VERSION_PROPERTY = "gremlins.expectedVersion";

    // ---------------------------------------------------------------- items

    @GameTest
    public void itemsAreRegistered(GameTestHelper helper) {
        for (String path : List.of("withers_crown", "wither_wing_template")) {
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Gremlins.id(path));
            helper.assertTrue(item.isPresent(), "gremlins:" + path + " is not in the item registry");
        }
        helper.assertValueEqual(
                BuiltInRegistries.ITEM.getKey(WitherWings.WITHERS_CROWN),
                Gremlins.id("withers_crown"), "id of WITHERS_CROWN");
        helper.assertValueEqual(
                BuiltInRegistries.ITEM.getKey(WitherWings.WITHER_WING_TEMPLATE),
                Gremlins.id("wither_wing_template"), "id of WITHER_WING_TEMPLATE");
        helper.succeed();
    }

    // -------------------------------------------------------------- recipes

    @GameTest
    public void templateRecipeCraftsFromCrownAndMembrane(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RecipeManager recipes = level.getServer().getRecipeManager();
        helper.assertTrue(
                recipes.byKey(recipeKey("wither_wing_template")).isPresent(),
                "recipe gremlins:wither_wing_template was not loaded");

        CraftingInput input = CraftingInput.of(2, 1, List.of(
                new ItemStack(WitherWings.WITHERS_CROWN),
                new ItemStack(Items.PHANTOM_MEMBRANE)));
        Optional<RecipeHolder<CraftingRecipe>> match =
                recipes.getRecipeFor(RecipeType.CRAFTING, input, level);
        helper.assertTrue(match.isPresent(), "crown + phantom membrane matched no crafting recipe");
        helper.assertValueEqual(
                match.get().id(), recipeKey("wither_wing_template"), "matched crafting recipe");

        ItemStack result = match.get().value().assemble(input);
        helper.assertTrue(
                result.is(WitherWings.WITHER_WING_TEMPLATE),
                "crafting result is " + result + ", expected a Wither Wing Template");
        helper.assertValueEqual(result.getCount(), 1, "crafting result count");

        // The crown is required: a membrane alone must not make a template.
        CraftingInput membraneOnly = CraftingInput.of(1, 1, List.of(
                new ItemStack(Items.PHANTOM_MEMBRANE)));
        helper.assertFalse(
                recipes.getRecipeFor(RecipeType.CRAFTING, membraneOnly, level)
                        .filter(holder -> holder.id().equals(recipeKey("wither_wing_template")))
                        .isPresent(),
                "template recipe matched without a Wither's Crown");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipeAddsGliderAndLoreWithoutRenaming(GameTestHelper helper) {
        ItemStack result = smith(helper, new ItemStack(Items.NETHERITE_CHESTPLATE));

        helper.assertTrue(
                result.is(Items.NETHERITE_CHESTPLATE),
                "smithing result is " + result + ", expected a netherite chestplate");
        helper.assertTrue(
                result.has(DataComponents.GLIDER), "smithing result has no minecraft:glider component");

        ItemLore lore = result.get(DataComponents.LORE);
        helper.assertTrue(lore != null, "smithing result has no minecraft:lore component");
        helper.assertValueEqual(lore.lines().size(), 1, "lore line count");
        helper.assertValueEqual(lore.lines().get(0).getString(), "Wither Wings", "lore line text");
        // styledLines() is what the tooltip renders: the line's own style merged over
        // vanilla's default lore style. Gray is load-bearing: without an explicit colour
        // the default (dark purple) wins.
        Component rendered = lore.styledLines().get(0);
        helper.assertValueEqual(
                rendered.getStyle().getColor(),
                TextColor.fromLegacyFormat(ChatFormatting.GRAY), "rendered lore line colour");
        helper.assertTrue(rendered.getStyle().isItalic(), "rendered lore line is not italic");

        CustomData data = result.get(DataComponents.CUSTOM_DATA);
        helper.assertTrue(data != null, "smithing result has no minecraft:custom_data component");
        helper.assertTrue(
                data.copyTag().getBooleanOr("wither_wings", false),
                "custom_data is missing wither_wings=true");

        // Issue #5: the result must keep the chestplate's own name.
        helper.assertFalse(
                result.has(DataComponents.CUSTOM_NAME),
                "smithing result sets minecraft:custom_name; it must keep the item's own name");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipePreservesBaseNameAndDamage(GameTestHelper helper) {
        ItemStack base = new ItemStack(Items.NETHERITE_CHESTPLATE);
        base.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        base.setDamageValue(37);

        ItemStack result = smith(helper, base);

        Component name = result.get(DataComponents.CUSTOM_NAME);
        helper.assertTrue(name != null, "the base chestplate's anvil name was dropped");
        helper.assertValueEqual(name.getString(), "Old Faithful", "preserved anvil name");
        helper.assertValueEqual(result.getDamageValue(), 37, "preserved damage value");
        helper.assertTrue(result.has(DataComponents.GLIDER), "renamed base lost the glider component");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipePreservesEnchantmentsAndTrim(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        Holder<Enchantment> protection =
                registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
        ArmorTrim trim = new ArmorTrim(
                registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(TrimMaterials.QUARTZ),
                registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(TrimPatterns.SENTRY));

        ItemStack base = new ItemStack(Items.NETHERITE_CHESTPLATE);
        base.enchant(protection, 4);
        base.set(DataComponents.TRIM, trim);

        ItemStack result = smith(helper, base);

        helper.assertValueEqual(
                EnchantmentHelper.getItemEnchantmentLevel(protection, result), 4,
                "Protection level on the smithing result");
        helper.assertTrue(result.has(DataComponents.TRIM), "the base chestplate's armour trim was dropped");
        helper.assertValueEqual(result.get(DataComponents.TRIM), trim, "armour trim on the smithing result");
        helper.assertTrue(result.has(DataComponents.GLIDER), "enchanted base lost the glider component");
        // The trimmed case is the one the custom icon has to survive: the icon
        // definition selects a per-material model from this trim.
        helper.assertValueEqual(
                result.get(DataComponents.ITEM_MODEL), Gremlins.id("wither_wings"),
                "minecraft:item_model on the trimmed smithing result");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipeSetsTheWitherWingsIcon(GameTestHelper helper) {
        ItemStack result = smith(helper, new ItemStack(Items.NETHERITE_CHESTPLATE));

        // Every item carries a default item_model equal to its own ID, so has() would
        // always be true here; only the value proves the recipe set ours.
        helper.assertValueEqual(
                result.get(DataComponents.ITEM_MODEL), Gremlins.id("wither_wings"),
                "minecraft:item_model on the smithing result");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipeSetsThePlayerModel(GameTestHelper helper) {
        ItemStack result = smith(helper, new ItemStack(Items.NETHERITE_CHESTPLATE));

        // The worn look comes from the equippable component's asset_id. Everything else
        // in the component must stay exactly what a plain netherite chestplate has, so
        // the whole record is compared: a drifted equip sound or flag fails here.
        Equippable plain = Items.NETHERITE_CHESTPLATE.components().get(DataComponents.EQUIPPABLE);
        helper.assertTrue(plain != null, "a plain netherite chestplate has no minecraft:equippable component");
        Equippable expected = new Equippable(
                plain.slot(),
                plain.equipSound(),
                Optional.of(ResourceKey.create(EquipmentAssets.ROOT_ID, Gremlins.id("wither_wings"))),
                plain.cameraOverlay(),
                plain.allowedEntities(),
                plain.dispensable(),
                plain.swappable(),
                plain.damageOnHurt(),
                plain.equipOnInteract(),
                plain.canBeSheared(),
                plain.shearingSound());
        helper.assertValueEqual(
                result.get(DataComponents.EQUIPPABLE), expected, "minecraft:equippable on the smithing result");
        helper.succeed();
    }

    // ------------------------------------------------------- equipment assets

    /**
     * The worn model: the netherite chestplate body plus elytra wings, from one equipment
     * asset. The humanoid layer must be vanilla's netherite texture and the wings layer
     * vanilla's elytra texture with the player's own elytra/cape skin allowed, nothing
     * else, and netherite trim must darken exactly as it does on vanilla netherite armour
     * (the override is copied from vanilla's asset, so compare against the real thing).
     *
     * <p>Checked as JSON rather than through {@code EquipmentClientInfo.CODEC}: that class
     * is client-only and Fabric Loader refuses to load it on the dedicated test server.
     * The keys asserted here are the codec's field names.
     */
    @GameTest
    public void equipmentAssetHasChestplateAndWings(GameTestHelper helper) {
        JsonObject ours = readJson(helper, "assets/gremlins/equipment/wither_wings.json");
        JsonObject vanilla = readJson(helper, "assets/minecraft/equipment/netherite.json");

        JsonObject layers = ours.getAsJsonObject("layers");
        helper.assertTrue(layers != null, "the wither_wings equipment asset has no layers");
        helper.assertValueEqual(layers.keySet(), Set.of("humanoid", "wings"), "layer types in the wither_wings equipment asset");
        helper.assertValueEqual(
                layers.get("humanoid"),
                JsonParser.parseString("[{\"texture\": \"minecraft:netherite\"}]"),
                "humanoid layers");
        helper.assertValueEqual(
                layers.get("wings"),
                JsonParser.parseString("[{\"texture\": \"minecraft:elytra\", \"use_player_texture\": true}]"),
                "wings layers");

        JsonElement vanillaOverrides = vanilla.get("trim_overrides");
        helper.assertTrue(
                vanillaOverrides != null && !vanillaOverrides.getAsJsonArray().isEmpty(),
                "vanilla's netherite asset has no trim overrides");
        helper.assertValueEqual(ours.get("trim_overrides"), vanillaOverrides, "trim overrides (ours vs vanilla netherite)");
        boolean netheriteOverride = false;
        for (JsonElement override : ours.getAsJsonArray("trim_overrides")) {
            JsonObject when = override.getAsJsonObject().getAsJsonObject("when");
            if (when.has("material") && when.get("material").getAsString().equals("minecraft:netherite")) {
                netheriteOverride = true;
            }
        }
        helper.assertTrue(netheriteOverride, "no trim override for the netherite trim material");
        helper.succeed();
    }

    /**
     * The wings layer gets a trim pass too, and vanilla ships no wings trim textures
     * (an elytra cannot be trimmed), so a trimmed Wither Wings would draw the missing
     * texture checker over the wings. The mod fills that gap with a fully transparent
     * texture per trim pattern; this checks one exists, and is blank, for every pattern
     * the server actually loaded.
     */
    @GameTest
    public void wingsTrimTexturesCoverEveryVanillaTrimPattern(GameTestHelper helper) {
        var patterns = helper.getLevel().registryAccess().lookupOrThrow(Registries.TRIM_PATTERN);
        List<String> seen = new ArrayList<>();
        for (Holder.Reference<TrimPattern> pattern : patterns.listElements().toList()) {
            Identifier asset = pattern.value().assetId();
            String path = "assets/" + asset.getNamespace() + "/textures/trims/entity/wings/" + asset.getPath() + ".png";
            BufferedImage image;
            try {
                image = ImageIO.read(new ByteArrayInputStream(readResource(helper, path)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            helper.assertTrue(image != null, path + " is not a readable PNG");
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    helper.assertValueEqual(
                            image.getRGB(x, y) >>> 24, 0, "alpha at " + x + "," + y + " of " + path);
                }
            }
            seen.add(pattern.key().identifier().toString());
        }
        helper.assertFalse(seen.isEmpty(), "the trim pattern registry is empty, so nothing was checked");
        helper.succeed();
    }

    // ------------------------------------------------------------ icon assets

    /**
     * Sync-with-vanilla check for the Wither Wings icon. The icon definition replaces
     * vanilla's for the netherite chestplate, so to keep armour trim rendering on it the
     * definition re-declares vanilla's select on {@code minecraft:trim_material}, one
     * gremlins model per case, in vanilla's order. This test reads both definitions off
     * the classpath and fails at a version port if Mojang adds, renames, reorders or
     * re-palettes a trim material, which is the signal to add, rename or re-point the
     * matching gremlins model.
     */
    @GameTest
    public void iconDefinitionMirrorsVanillaTrimCases(GameTestHelper helper) {
        JsonObject ours = readJson(helper, "assets/gremlins/items/wither_wings.json")
                .getAsJsonObject("model");
        JsonObject vanilla = readJson(helper, "assets/minecraft/items/netherite_chestplate.json")
                .getAsJsonObject("model");
        for (JsonObject definition : List.of(ours, vanilla)) {
            helper.assertValueEqual(
                    definition.get("type").getAsString(), "minecraft:select", "icon definition type");
            helper.assertValueEqual(
                    definition.get("property").getAsString(), "minecraft:trim_material",
                    "icon definition select property");
        }

        Map<String, String> ourCases = selectCases(helper, ours, "gremlins");
        Map<String, String> vanillaCases = selectCases(helper, vanilla, "vanilla");
        // Guard the loop below: a vanilla select with no cases would pass vacuously.
        helper.assertFalse(vanillaCases.isEmpty(), "vanilla's icon definition has no trim-material cases");
        // Same cases in vanilla's order, so a diff against vanilla's file stays readable.
        helper.assertValueEqual(
                List.copyOf(ourCases.keySet()), List.copyOf(vanillaCases.keySet()),
                "trim-material cases, in order (ours vs vanilla)");

        for (Map.Entry<String, String> vanillaCase : vanillaCases.entrySet()) {
            String when = vanillaCase.getKey();
            helper.assertTrue(
                    when.startsWith("minecraft:"), "trim material " + when + " is not in the minecraft namespace");
            String ourPath = "wither_wings_" + when.substring("minecraft:".length()) + "_trim";
            helper.assertValueEqual(ourCases.get(when), "gremlins:item/" + ourPath, "model for case " + when);
            JsonObject ourTextures = modelTextures(helper, "assets/gremlins/models/item/" + ourPath + ".json");
            assertWingsBaseLayers(helper, ourTextures, ourPath, 3);

            // The trim overlay must be the very sprite vanilla uses for this material
            // (netherite, for one, uses the "_darker" palette on dark armour).
            String vanillaModel = vanillaCase.getValue();
            helper.assertTrue(
                    vanillaModel.startsWith("minecraft:item/"),
                    "vanilla case " + when + " points at " + vanillaModel + ", expected a minecraft:item/* model");
            String vanillaPath = vanillaModel.substring("minecraft:item/".length());
            JsonObject vanillaTextures =
                    modelTextures(helper, "assets/minecraft/models/item/" + vanillaPath + ".json");
            helper.assertTrue(
                    ourTextures.has("layer2"), ourPath + " has no layer2 (the trim overlay)");
            helper.assertValueEqual(
                    ourTextures.get("layer2").getAsString(),
                    vanillaTextures.get("layer1").getAsString(),
                    "trim sprite of " + ourPath + " vs vanilla " + vanillaPath);
        }

        JsonObject fallback = ours.getAsJsonObject("fallback");
        helper.assertValueEqual(fallback.get("type").getAsString(), "minecraft:model", "fallback model type");
        helper.assertValueEqual(
                fallback.get("model").getAsString(), "gremlins:item/wither_wings", "fallback (untrimmed) model");
        JsonObject fallbackTextures = modelTextures(helper, "assets/gremlins/models/item/wither_wings.json");
        assertWingsBaseLayers(helper, fallbackTextures, "wither_wings", 2);

        // The wings sprite must be a 16x16 item texture: a PNG's IHDR chunk holds the
        // width and height as big-endian ints at byte offsets 16 and 20.
        byte[] png = readResource(helper, "assets/gremlins/textures/item/wither_wings.png");
        helper.assertTrue(png.length >= 24, "the wings texture is too short to be a PNG");
        ByteBuffer header = ByteBuffer.wrap(png);
        helper.assertValueEqual(header.getInt(16), 16, "wings texture width");
        helper.assertValueEqual(header.getInt(20), 16, "wings texture height");
        helper.succeed();
    }

    @GameTest
    public void smithingRecipeRequiresTheTemplate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SmithingRecipeInput input = new SmithingRecipeInput(
                new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                new ItemStack(Items.NETHERITE_CHESTPLATE),
                new ItemStack(Items.ELYTRA));
        helper.assertFalse(
                level.getServer().getRecipeManager()
                        .getRecipeFor(RecipeType.SMITHING, input, level).isPresent(),
                "chestplate + elytra smithed without a Wither Wing Template");
        helper.succeed();
    }

    // ----------------------------------------------------------- wither drop

    @GameTest
    public void playerKilledWitherDropsOneCrown(GameTestHelper helper) {
        Player player = helper.makeMockServerPlayer(GameType.SURVIVAL);
        WitherBoss wither = spawnWither(helper);
        killWith(helper, wither, helper.getLevel().damageSources().playerAttack(player));
        helper.assertValueEqual(crownsNear(helper, wither), 1, "Wither's Crowns dropped by a player kill");
        helper.succeed();
    }

    @GameTest
    public void playerArrowKilledWitherDropsOneCrown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockServerPlayer(GameType.SURVIVAL);
        WitherBoss wither = spawnWither(helper);
        // The arrow is the direct entity; the player is only the credited owner.
        Arrow arrow = new Arrow(
                level, wither.getX(), wither.getY(), wither.getZ(), new ItemStack(Items.ARROW), null);
        killWith(helper, wither, level.damageSources().arrow(arrow, player));
        helper.assertValueEqual(crownsNear(helper, wither), 1, "Wither's Crowns dropped by a player's arrow kill");
        helper.succeed();
    }

    @GameTest
    public void environmentKilledWitherDropsNoCrown(GameTestHelper helper) {
        WitherBoss wither = spawnWither(helper);
        killWith(helper, wither, helper.getLevel().damageSources().genericKill());
        helper.assertValueEqual(crownsNear(helper, wither), 0, "Wither's Crowns dropped by an environmental kill");
        helper.succeed();
    }

    @GameTest
    public void mobKilledWitherDropsNoCrown(GameTestHelper helper) {
        IronGolem golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new Vec3(1.5, 1.0, 1.5));
        WitherBoss wither = spawnWither(helper);
        killWith(helper, wither, helper.getLevel().damageSources().mobAttack(golem));
        helper.assertValueEqual(crownsNear(helper, wither), 0, "Wither's Crowns dropped by a mob kill");
        golem.discard();
        helper.succeed();
    }

    // -------------------------------------------------------------- command

    @GameTest
    public void gremlinsCommandReportsVersionWithoutPermissions(GameTestHelper helper) {
        String expectedVersion = System.getProperty(EXPECTED_VERSION_PROPERTY);
        helper.assertTrue(
                expectedVersion != null && !expectedVersion.isBlank(),
                "system property " + EXPECTED_VERSION_PROPERTY + " is not set by the run config");

        List<String> output = new ArrayList<>();
        CommandSource capture = new CommandSource() {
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

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        ServerLevel level = helper.getLevel();
        // A non-player source holding no permissions at all: the command must still run.
        CommandSourceStack source = level.getServer().createCommandSourceStack()
                .withSource(capture)
                .withPermission(PermissionSet.NO_PERMISSIONS);
        level.getServer().getCommands().performPrefixedCommand(source, "gremlins");

        helper.assertValueEqual(output.size(), 1, "messages sent by /gremlins (got " + output + ")");
        helper.assertValueEqual(
                output.get(0),
                "Gremlins v" + expectedVersion + " \u2014 modules: Wither Wings",
                "/gremlins output");
        // The companion-dog module must not be revealed by /gremlins (no in-game reveal).
        helper.assertFalse(
                output.get(0).toLowerCase(java.util.Locale.ROOT).contains("scooter"),
                "/gremlins output names the companion module: " + output.get(0));
        helper.succeed();
    }

    // -------------------------------------------------------------- helpers

    private static ResourceKey<Recipe<?>> recipeKey(String path) {
        return ResourceKey.create(Registries.RECIPE, Gremlins.id(path));
    }

    /** A classpath resource: the mod's own assets, or vanilla's from the Minecraft jar. */
    private static InputStream resource(String path) {
        return GremlinsGameTests.class.getClassLoader().getResourceAsStream(path);
    }

    private static byte[] readResource(GameTestHelper helper, String path) {
        try (InputStream in = resource(path)) {
            helper.assertTrue(in != null, path + " is not on the classpath");
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JsonObject readJson(GameTestHelper helper, String path) {
        return JsonParser.parseString(new String(readResource(helper, path), StandardCharsets.UTF_8))
                .getAsJsonObject();
    }

    /**
     * The {@code when -> model} pairs of a select definition in file order, asserting
     * every case is a plain {@code minecraft:model} and no {@code when} repeats.
     */
    private static Map<String, String> selectCases(GameTestHelper helper, JsonObject select, String label) {
        Map<String, String> cases = new LinkedHashMap<>();
        for (JsonElement element : select.getAsJsonArray("cases")) {
            JsonObject entry = element.getAsJsonObject();
            String when = entry.get("when").getAsString();
            JsonObject model = entry.getAsJsonObject("model");
            helper.assertValueEqual(
                    model.get("type").getAsString(), "minecraft:model", label + " model type for case " + when);
            helper.assertTrue(
                    cases.put(when, model.get("model").getAsString()) == null,
                    label + " icon definition lists " + when + " twice");
        }
        return cases;
    }

    private static JsonObject modelTextures(GameTestHelper helper, String path) {
        JsonObject model = readJson(helper, path);
        helper.assertValueEqual(
                model.get("parent").getAsString(), "minecraft:item/generated", "parent of " + path);
        return model.getAsJsonObject("textures");
    }

    /**
     * Every Wither Wings model is the wings sprite with vanilla's chestplate drawn over it,
     * and exactly {@code expectedLayers} texture keys in all: a stray extra layer would be
     * drawn on the icon too.
     */
    private static void assertWingsBaseLayers(
            GameTestHelper helper, JsonObject textures, String modelPath, int expectedLayers) {
        helper.assertValueEqual(
                textures.size(), expectedLayers,
                "texture layers in " + modelPath + " (keys " + textures.keySet() + ")");
        helper.assertValueEqual(
                textures.get("layer0").getAsString(), "gremlins:item/wither_wings", "layer0 of " + modelPath);
        helper.assertValueEqual(
                textures.get("layer1").getAsString(), "minecraft:item/netherite_chestplate",
                "layer1 of " + modelPath);
    }

    /** Runs the real smithing lookup for template + base + elytra and returns the output. */
    private static ItemStack smith(GameTestHelper helper, ItemStack base) {
        ServerLevel level = helper.getLevel();
        RecipeManager recipes = level.getServer().getRecipeManager();
        helper.assertTrue(
                recipes.byKey(recipeKey("wither_wings")).isPresent(),
                "recipe gremlins:wither_wings was not loaded");

        SmithingRecipeInput input = new SmithingRecipeInput(
                new ItemStack(WitherWings.WITHER_WING_TEMPLATE), base, new ItemStack(Items.ELYTRA));
        Optional<RecipeHolder<SmithingRecipe>> match =
                recipes.getRecipeFor(RecipeType.SMITHING, input, level);
        helper.assertTrue(match.isPresent(), "template + chestplate + elytra matched no smithing recipe");
        helper.assertValueEqual(match.get().id(), recipeKey("wither_wings"), "matched smithing recipe");
        return match.get().value().assemble(input);
    }

    private static WitherBoss spawnWither(GameTestHelper helper) {
        return helper.spawnWithNoFreeWill(EntityTypes.WITHER, new Vec3(4.5, 2.0, 4.5));
    }

    private static void killWith(GameTestHelper helper, WitherBoss wither, DamageSource source) {
        helper.hurt(wither, source, Float.MAX_VALUE);
        helper.assertTrue(wither.isDeadOrDying(), "the Wither survived " + source.getMsgId());
    }

    /** Counts Wither's Crown item entities at the Wither's position, then clears all drops. */
    private static int crownsNear(GameTestHelper helper, WitherBoss wither) {
        List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(
                ItemEntity.class, wither.getBoundingBox().inflate(2.0));
        // The vanilla Nether Star always drops; seeing it proves the death was processed
        // and that this search box really does cover where death drops land.
        helper.assertTrue(
                drops.stream().anyMatch(drop -> drop.getItem().is(Items.NETHER_STAR)),
                "no Nether Star found near the dead Wither, so drops were not observed");
        int crowns = 0;
        for (ItemEntity drop : drops) {
            if (drop.getItem().is(WitherWings.WITHERS_CROWN)) {
                crowns += drop.getItem().getCount();
            }
            drop.discard();
        }
        wither.discard();
        return crowns;
    }
}
