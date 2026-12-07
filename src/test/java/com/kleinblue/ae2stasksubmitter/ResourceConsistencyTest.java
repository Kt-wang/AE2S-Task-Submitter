/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the mod's own assets against each other, so a wrong model path, a missing texture or an untranslated key fails
 * the build instead of showing up as a purple cube in game.
 */
class ResourceConsistencyTest {

    private static final String MOD_ID = "ae2s_task_submitter";
    private static final Path ASSETS = Paths.get("src", "main", "resources", "assets", MOD_ID);
    private static final Path BLOCKSTATES = ASSETS.resolve("blockstates");
    private static final Path MODELS = ASSETS.resolve("models");
    private static final Path TEXTURES = ASSETS.resolve("textures");
    private static final Path RESOURCES = Paths.get("src", "main", "resources");
    private static final Path JAVA_SOURCES = Paths.get("src", "main", "java");

    private static final Pattern MODEL_REF = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TEXTURE_BLOCK = Pattern.compile("\"textures\"\\s*:\\s*\\{([^}]*)}");
    private static final Pattern TEXTURE_REF = Pattern.compile("\"([a-z_]+)\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern LANG_KEY = Pattern.compile("\"((?:tile|gui|jei)\\.ae2s_task_submitter\\.[^\"]+)\"");
    private static final Pattern PARENT = Pattern.compile("\"parent\"\\s*:\\s*\"([^\"]+)\"");

    private static String read(Path path) {
        try {
            return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> blockstates() {
        try (Stream<Path> stream = Files.list(BLOCKSTATES)) {
            List<Path> result = new ArrayList<>();
            stream.filter(path -> path.toString().endsWith(".json")).forEach(result::add);
            return result;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Resolves a block model reference the way Forge does: a bare name lives in {@code models/block/}, a name that
     * already carries a folder is used as is. Vanilla references are not our business and return {@code null}.
     *
     * @param ref model reference taken from a blockstate file
     * @return the file the reference points at, or {@code null} for vanilla models
     */
    private static Path resolveBlockModel(String ref) {
        if (!ref.contains(":") || ref.startsWith("minecraft:")) {
            return null;
        }
        String path = stripNamespace(ref);
        return path.contains("/") ? MODELS.resolve(path + ".json") : MODELS.resolve("block").resolve(path + ".json");
    }

    /**
     * Resolves an item model reference.
     *
     * @param ref parent reference taken from an item model
     * @return the file the reference points at, or {@code null} for vanilla models
     */
    private static Path resolveItemModel(String ref) {
        if (!ref.contains(":") || ref.startsWith("minecraft:")) {
            return null;
        }
        return MODELS.resolve(stripNamespace(ref) + ".json");
    }

    /**
     * Resolves a texture reference to a png file.
     *
     * @param ref texture reference taken from a model file
     * @return the file the reference points at, or {@code null} for vanilla textures
     */
    private static Path resolveTexture(String ref) {
        if (!ref.contains(":") || ref.startsWith("minecraft:")) {
            return null;
        }
        return TEXTURES.resolve(stripNamespace(ref) + ".png");
    }

    private static String stripNamespace(String ref) {
        int colon = ref.indexOf(':');
        return colon < 0 ? ref : ref.substring(colon + 1);
    }

    @Test
    void everyBlockstateModelExists() {
        List<Path> files = blockstates();
        assertThat(files).as("no blockstate files found in %s", BLOCKSTATES.toAbsolutePath()).isNotEmpty();

        for (Path file : files) {
            Matcher matcher = MODEL_REF.matcher(read(file));
            int variants = 0;
            while (matcher.find()) {
                variants++;
                Path model = resolveBlockModel(matcher.group(1));
                assertThat(model == null || Files.isRegularFile(model))
                    .as("%s points at a missing model: %s -> %s", file.getFileName(), matcher.group(1), model)
                    .isTrue();
            }
            assertThat(variants).as("%s declares no model at all", file.getFileName()).isPositive();
        }
    }

    @Test
    void blockstateModelNamesHaveNoDoubledFolder() {
        // Forge prefixes "block/" itself, so a value such as "modid:block/foo" resolves to "models/block/block/foo".
        for (Path file : blockstates()) {
            Matcher matcher = MODEL_REF.matcher(read(file));
            while (matcher.find()) {
                String ref = matcher.group(1);
                assertThat(ref)
                    .as("%s must not repeat the block folder", file.getFileName())
                    .doesNotStartWith(MOD_ID + ":block/");
            }
        }
    }

    @Test
    void everyModelTextureExists() {
        try (Stream<Path> stream = Files.walk(MODELS)) {
            stream.filter(path -> path.toString().endsWith(".json")).forEach(file -> {
                Matcher block = TEXTURE_BLOCK.matcher(read(file));
                if (!block.find()) {
                    return;
                }
                Matcher matcher = TEXTURE_REF.matcher(block.group(1));
                while (matcher.find()) {
                    Path texture = resolveTexture(matcher.group(2));
                    assertThat(texture == null || Files.isRegularFile(texture)).as("%s points at a missing texture: %s -> %s", file, matcher.group(2), texture).isTrue();
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void everyModelParentExists() {
        try (Stream<Path> stream = Files.walk(MODELS)) {
            stream.filter(path -> path.toString().endsWith(".json")).forEach(file -> {
                Matcher matcher = PARENT.matcher(read(file));
                if (!matcher.find()) {
                    return;
                }
                String parent = matcher.group(1);
                Path resolved = file.getParent().toString().endsWith("item") ? resolveItemModel(parent) : resolveBlockModel(parent);
                assertThat(resolved == null || Files.isRegularFile(resolved)).as("%s points at a missing parent: %s", file, parent).isTrue();
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void blockTexturesAreSixteenBySixteen() throws IOException {
        try (Stream<Path> stream = Files.list(TEXTURES.resolve("blocks"))) {
            for (Path texture : (Iterable<Path>) stream::iterator) {
                byte[] bytes = Files.readAllBytes(texture);
                assertThat(bytes.length).as("%s is too small to be a png", texture.getFileName()).isGreaterThan(24);
                assertThat(bytes[0]).as("%s is not a png", texture.getFileName()).isEqualTo((byte) 0x89);
                assertThat(bytes[1]).isEqualTo((byte) 'P');
                int width = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16) | ((bytes[18] & 0xFF) << 8) |
                    (bytes[19] & 0xFF);
                int height = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16) | ((bytes[22] & 0xFF) << 8) |
                    (bytes[23] & 0xFF);
                assertThat(width).as("%s width", texture.getFileName()).isEqualTo(16);
                assertThat(height).as("%s height", texture.getFileName()).isEqualTo(16);
            }
        }
    }

    @Test
    void everyLangKeyUsedInCodeIsTranslated() {
        Set<String> keys = new LinkedHashSet<>();
        try (Stream<Path> stream = Files.walk(JAVA_SOURCES)) {
            stream.filter(path -> path.toString().endsWith(".java")).forEach(file -> {
                Matcher matcher = LANG_KEY.matcher(read(file));
                while (matcher.find()) {
                    keys.add(matcher.group(1));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        assertThat(keys).as("no translation keys found in the sources").isNotEmpty();

        for (String locale : new String[] { "en_us", "zh_cn" }) {
            String lang = read(RESOURCES.resolve("assets").resolve(MOD_ID).resolve("lang").resolve(locale + ".lang"));
            for (String key : keys) {
                int start = lang.indexOf(key + "=");
                assertThat(start).as("%s is missing the key %s", locale, key).isNotNegative();
                int end = lang.indexOf('\n', start);
                String value = lang.substring(start + key.length() + 1, end < 0 ? lang.length() : end).trim();
                assertThat(value).as("%s has an empty value for %s", locale, key).isNotEmpty();
            }
        }
    }

    @Test
    void recipeCraftsTheBlockItself() {
        Path recipe = RESOURCES.resolve("assets").resolve(MOD_ID).resolve("recipes").resolve("task_submitter.json");
        assertThat(recipe).as("recipe file is missing").isRegularFile();

        String content = read(recipe);
        assertThat(content)
            .as("recipe does not produce %s:task_submitter", MOD_ID)
            .contains("\"" + MOD_ID + ":task_submitter\"");
        assertThat(content).as("recipe has no type").contains("\"type\"");
    }

    @Test
    void mcmodInfoDeclaresTheRealDependencies() {
        String info = read(RESOURCES.resolve("mcmod.info"));
        for (String dependency : new String[] { "ae2", "ftblib", "ftbquests", "itemfilters" }) {
            assertThat(info).as("mcmod.info does not declare %s", dependency).contains("\"" + dependency + "\"");
        }
        assertThat(info).as("mcmod.info has no modid field").contains("\"modid\"");

        // Token Envoy also rewrites tokens inside compiled classes, so the token itself cannot be asserted here.
        // The packaged copy is the one that has to carry the real values.
        Path packaged = Paths.get("build", "resources", "main", "mcmod.info");
        if (Files.isRegularFile(packaged)) {
            String resolved = read(packaged);
            assertThat(resolved)
                .as("tokens were not replaced in the packaged mcmod.info")
                .contains("\"" + MOD_ID + "\"")
                .doesNotContain("{MOD_ID}");
        }
    }

    @Test
    void itemModelInheritsFromTheBlockModel() {
        Path itemModel = MODELS.resolve("item").resolve("task_submitter.json");
        assertThat(itemModel).as("item model is missing").isRegularFile();

        Matcher matcher = PARENT.matcher(read(itemModel));
        assertThat(matcher.find()).as("item model has no parent").isTrue();
        assertThat(matcher.group(1))
            .as("item model must inherit from the block model")
            .isEqualTo(MOD_ID + ":block/task_submitter");
    }

    @Test
    void blockRendersItsOwnModel() {
        // BlockContainer answers EnumBlockRenderType.INVISIBLE, so a block model alone never reaches the world.
        Path block = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("BlockTaskSubmitter.java");
        String source = read(block);
        assertThat(source)
            .as("the block must opt back into EnumBlockRenderType.MODEL to be drawn in the world")
            .contains("public EnumBlockRenderType getRenderType(IBlockState state)")
            .contains("return EnumBlockRenderType.MODEL;");
    }

    @Test
    void onlyOneSubmitterPerNetworkIsAllowed() {
        Path tile = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("TileTaskSubmitter.java");
        String source = read(tile);
        assertThat(source)
            .as("the submitter must ask the per-network registry before it scans")
            .contains("GridOwner.claim(grid, this,");
        assertThat(source)
            .as("a submitter that lost the network slot must say so instead of working")
            .contains("STATUS_DUPLICATE");
    }

    @Test
    void creativeTabIsOwnedAndTranslated() {
        Path block = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("BlockTaskSubmitter.java");
        String source = read(block);
        assertThat(source)
            .as("the block must sit in the mod's own creative tab")
            .contains("setCreativeTab(ModCreativeTabs.MAIN)");
        assertThat(source).as("the block must not be parked in a vanilla tab").doesNotContain("CreativeTabs.REDSTONE");

        for (String locale : new String[] { "en_us", "zh_cn" }) {
            String lang = read(RESOURCES.resolve("assets").resolve(MOD_ID).resolve("lang").resolve(locale + ".lang"));
            String key = "itemGroup." + MOD_ID + "=";
            int start = lang.indexOf(key);
            assertThat(start).as("%s does not name the creative tab", locale).isNotNegative();
            int end = lang.indexOf('\n', start);
            String value = lang.substring(start + key.length(), end < 0 ? lang.length() : end).trim();
            assertThat(value).as("%s has an empty creative tab name", locale).isNotEmpty();
        }
    }

    @Test
    void scanCostDoesNotGrowWithTheDisk() {
        Path block = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("TileTaskSubmitter.java");
        String source = read(block);
        assertThat(source)
            .as("a scan must not copy every key on the network, or a huge disk makes every tick slower")
            .doesNotContain("cachedInventory.forEach(");
        assertThat(source)
            .as("the submitter must look stacks up through the item index")
            .contains("inventoryIndex.refresh(");
        assertThat(source).as("tasks must be spread over several scans").contains("Config.tasksPerScan");

        Path index = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("storage")
            .resolve("InventoryIndex.java");
        assertThat(index).as("the item index must exist").exists();
        assertThat(read(index))
            .as("the index must group keys by item so a lookup costs one map access")
            .contains("computeIfAbsent(itemKey.getItem()");
        assertThat(read(index))
            .as("the index must only keep the item types tasks ask for, or every machine pays for its whole disk")
            .contains("needed.contains(itemKey.getItem()");
        assertThat(source)
            .as("the index restriction must come from the shared quest book, not from one network")
            .contains("TargetCache.required()");
    }

    @Test
    void statsCommandIsRegisteredAndReadable() {
        Path command = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("command")
            .resolve("CommandStats.java");
        assertThat(command).as("the stats command must exist").exists();
        assertThat(read(command))
            .as("the command must be callable as /ae2sts")
            .contains("return \"ae2sts\";")
            .contains("getRequiredPermissionLevel()");
        Path main = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("AE2STaskSubmitter.java");
        assertThat(read(main))
            .as("the command has to be registered when the server starts")
            .contains("registerServerCommand(new CommandStats())");

        Path block = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("TileTaskSubmitter.java");
        String tile = read(block);
        assertThat(tile)
            .as("the command needs a list of loaded submitters")
            .contains("public static List<TileTaskSubmitter> loaded()");
        assertThat(tile)
            .as("a scan has to be timed, or the command has nothing to report")
            .contains("this.recordScan(System.nanoTime() - start)");
        assertThat(tile).as("a submitter that is gone must leave the list").contains("LOADED.remove(this)");
    }

    @Test
    void extractionIsCheckedAndReversible() {
        Path block = JAVA_SOURCES.resolve("com")
            .resolve("kleinblue")
            .resolve("ae2stasksubmitter")
            .resolve("block")
            .resolve("TileTaskSubmitter.java");
        String source = read(block);
        assertThat(source)
            .as("a plan built from the cached inventory must be simulated before anything is taken")
            .contains("Actionable.SIMULATE");
        assertThat(source)
            .as("a short extraction has to put the already taken items back")
            .contains("private void refund(MEStorage storage, Map<AEKey, Long> taken)")
            .contains("storage.insert(key, amount, Actionable.MODULATE");
        assertThat(source)
            .as("addProgress can refuse silently, so the progress has to be compared")
            .contains("if (taskData.progress <= before) {");
        assertThat(source)
            .as("items must not be taken before the task data exists")
            .contains("Map<AEKey, Long> taken = taskConsumes ? this.consume(plan, storage) : null;");
    }

    @Test
    void submitterOnlyServesItsOwnTeam() {
        String block = read(JAVA_SOURCES.resolve("com")
                .resolve("kleinblue")
                .resolve("ae2stasksubmitter")
                .resolve("block")
                .resolve("BlockTaskSubmitter.java")
        );
        assertThat(block)
            .as("the block must respect the game's own edit rules before opening the gui")
            .contains("player.canPlayerEdit(pos, side, player.getHeldItem(hand))");
        assertThat(block).as("a stranger must not be able to open the gui").contains("submitter.mayUse(player)");

        String container = read(JAVA_SOURCES.resolve("com")
                .resolve("kleinblue")
                .resolve("ae2stasksubmitter")
                .resolve("container")
                .resolve("ContainerTaskSubmitter.java")
        );
        assertThat(container).as("a closed gui must also drop the container").contains("this.tile.mayUse(player)");

        String packet = read(JAVA_SOURCES.resolve("com")
                .resolve("kleinblue")
                .resolve("ae2stasksubmitter")
                .resolve("network")
                .resolve("MessageAutoConsume.java")
        );
        assertThat(packet)
            .as("the switch has to be validated server side, the client can send anything")
            .contains("((TileTaskSubmitter) tileEntity).mayUse(player)")
            .contains("player.canPlayerEdit(message.pos, EnumFacing.UP, player.getHeldItemMainhand())");
    }

    @Test
    void aFailingScanCannotKillTheServerTick() {
        String source = read(JAVA_SOURCES.resolve("com")
                .resolve("kleinblue")
                .resolve("ae2stasksubmitter")
                .resolve("block")
                .resolve("TileTaskSubmitter.java")
        );
        assertThat(source)
            .as("third party tasks and storage providers may throw, and an escaping exception kills the tick")
            .contains("try {\n            this.scanNetwork();\n        } catch (RuntimeException error) {")
            .contains("this.publishState(STATUS_ERROR, 0)")
            .contains("this.reportScanFailure(error)");

        assertThat(source)
            .as("a repeatable task must not be finished again on the very next scan")
            .doesNotContain("if (!taskConsumes) {\n            this.cooldowns.put");

        String gui = read(JAVA_SOURCES.resolve("com")
                .resolve("kleinblue")
                .resolve("ae2stasksubmitter")
                .resolve("client")
                .resolve("GuiTaskSubmitter.java")
        );
        assertThat(gui)
            .as("the new state needs a key, a colour and a translated line")
            .contains("TileTaskSubmitter.STATUS_ERROR")
            .contains("gui.ae2s_task_submitter.status.error");
    }

}
