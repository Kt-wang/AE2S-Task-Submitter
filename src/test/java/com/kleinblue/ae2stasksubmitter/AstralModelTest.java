/*
 * Copyright (c) 2026 KleinBlue_
 */

package com.kleinblue.ae2stasksubmitter;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.kleinblue.ae2stasksubmitter.block.OrbitTheme;
import org.junit.jupiter.api.Test;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockPart;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ModelBlock;
import net.minecraft.client.renderer.block.model.ModelRotation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AstralModelTest {

    private static final String MOD_ID = "ae2s_task_submitter";
    private static final Path ASSETS = Path.of("src/main/resources/assets", MOD_ID);
    private static final Map<String, Integer> YAW = Map.of("north", 0, "east", 90, "south", 180, "west", 270);
    private static final float EPSILON = 0.0001F;

    private static void checkTexture(String location, ModelBlock model, String key) {
        String texture = model.resolveTextureName(key);
        assertThat(texture).as("%s texture %s", location, key).startsWith(MOD_ID + ":");
        Path file = ASSETS.resolve("textures").resolve(texture.substring(MOD_ID.length() + 1) + ".png");
        assertThat(file).as("%s texture %s", location, key).isRegularFile();
    }

    private static void checkVertices(String location, BakedQuad quad) {
        // Baked positions include the element's rotation, origin, rescale and the blockstate rotation.
        int[] data = quad.getVertexData();
        int stride = quad.getFormat().getIntegerSize();
        for (int i = 0; i < data.length; i += stride) {
            float x = Float.intBitsToFloat(data[i]) * 16;
            float y = Float.intBitsToFloat(data[i + 1]) * 16;
            float z = Float.intBitsToFloat(data[i + 2]) * 16;
            assertThat(x).as("%s x", location).isBetween(-16 - EPSILON, 32 + EPSILON);
            assertThat(y).as("%s y", location).isBetween(-EPSILON, 4 + EPSILON);
            assertThat(z).as("%s z", location).isBetween(-16 - EPSILON, 32 + EPSILON);
        }
    }

    @Test
    void eachFacingSelectsTheRightModelAndRotation() throws IOException {
        String json = Files.readString(ASSETS.resolve("blockstates/task_submitter.json"));
        JsonObject variants = new Gson().fromJson(json, JsonObject.class).getAsJsonObject("variants");
        assertThat(variants.entrySet()).hasSize(7 * YAW.size());
        for (OrbitTheme theme : OrbitTheme.values()) {
            if (theme == OrbitTheme.AUTO) {
                continue;
            }
            String suffix = theme == OrbitTheme.NEBULA ? "" : "_" + theme.name().toLowerCase(Locale.ROOT);
            String name = "task_submitter" + suffix;
            if (!suffix.isEmpty()) {
                Path file = ASSETS.resolve("models/block/" + name + ".json");
                JsonObject model = new Gson().fromJson(Files.readString(file), JsonObject.class);
                assertThat(model.get("parent").getAsString()).isEqualTo(MOD_ID + ":block/task_submitter");
                JsonObject textures = model.getAsJsonObject("textures");
                for (String texture : new String[] { "particle", "panel", "wall", "deck", "gem", "metal" }) {
                    assertThat(textures.get(texture).getAsString()).startsWith(MOD_ID + ":blocks/" +
                            suffix.substring(1) + "/"
                    );
                }
            }
            for (var facing : YAW.entrySet()) {
                String key = "facing=" + facing.getKey() + ",theme=" + theme.id();
                JsonObject variant = variants.getAsJsonObject(key);
                assertThat(variant).as(key).isNotNull();
                assertThat(variant.get("model").getAsString()).as(key).isEqualTo(MOD_ID + ":" + name);
                assertThat(variant.has("x") ? variant.get("x").getAsInt() : 0).as(key).isZero();
                assertThat(variant.has("y") ? variant.get("y").getAsInt() : 0).as(key).isEqualTo(facing.getValue());
            }
        }
    }

    @Test
    void geometryFitsLowThreeByThreePlatform() throws IOException {
        String name = "task_submitter";
        // Use Minecraft's own parser for legal element axes/angles, UV rotations and default UVs.
        ModelBlock model = ModelBlock.deserialize(Files.readString(ASSETS.resolve("models/block/" + name + ".json")));
        assertThat(model.getElements()).as(name).isNotEmpty();
        checkTexture(name, model, "particle");
        FaceBakery bakery = new FaceBakery();
        TextureAtlasSprite sprite = new TextureAtlasSprite("test") { };
        sprite.setIconWidth(16);
        sprite.setIconHeight(16);
        sprite.initSprite(16, 16, 0, 0, false);
        for (int index = 0; index < model.getElements().size(); index++) {
            BlockPart part = model.getElements().get(index);
            for (var face : part.mapFaces.entrySet()) {
                String location = name + " element " + index + " " + face.getKey();
                checkTexture(location, model, face.getValue().texture);
                for (float uv : face.getValue().blockFaceUV.uvs) {
                    assertThat(uv).as("%s UV", location).isBetween(0F, 16F);
                }
                for (var facing : YAW.entrySet()) {
                    ModelRotation rotation = ModelRotation.getModelRotation(0, facing.getValue());
                    BakedQuad quad = bakery.makeBakedQuad(part.positionFrom, part.positionTo, face.getValue(), sprite,
                        face.getKey(), rotation, part.partRotation, false, part.shade
                    );
                    checkVertices(location + " facing " + facing.getKey(), quad);
                }
            }
        }
    }

}
