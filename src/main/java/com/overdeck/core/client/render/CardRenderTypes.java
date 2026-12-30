package com.overdeck.core.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Custom mipmapped & anisotropically filtered {@link RenderType}s for HD 3D playing cards.
 * Eliminates minification aliasing and rank striping at far camera distances and shallow viewing angles.
 */
public final class CardRenderTypes extends RenderType {
    private static final Set<ResourceLocation> MIPMAPPED_TEXTURES =
            Collections.synchronizedSet(new HashSet<>());

    private static final Function<ResourceLocation, RenderType> CARD_CUTOUT = Util.memoize(tex ->
            create("overdeck_card_cutout",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    1536,
                    true,
                    false,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                            .setTextureState(new TextureStateShard(tex, true, true))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .createCompositeState(true)));

    private static final Function<ResourceLocation, RenderType> CARD_EMISSIVE = Util.memoize(tex ->
            create("overdeck_card_emissive",
                    DefaultVertexFormat.NEW_ENTITY,
                    VertexFormat.Mode.QUADS,
                    1536,
                    true,
                    true,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                            .setTextureState(new TextureStateShard(tex, true, true))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .createCompositeState(true)));

    private static final Function<ResourceLocation, RenderType> CARD_GLINT = Util.memoize(tex ->
            create("overdeck_card_glint",
                    DefaultVertexFormat.POSITION_TEX,
                    VertexFormat.Mode.QUADS,
                    1536,
                    false,
                    false,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_GLINT_SHADER)
                            .setTextureState(new TextureStateShard(tex, true, false))
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setTransparencyState(GLINT_TRANSPARENCY)
                            .setTexturingState(ENTITY_GLINT_TEXTURING)
                            .createCompositeState(false)));

    private CardRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                            boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    public static RenderType cardCutout(ResourceLocation texture) {
        ensureMipmaps(texture);
        return CARD_CUTOUT.apply(texture);
    }

    public static RenderType cardEmissive(ResourceLocation texture) {
        ensureMipmaps(texture);
        return CARD_EMISSIVE.apply(texture);
    }

    public static RenderType cardGlint(ResourceLocation texture) {
        return CARD_GLINT.apply(texture);
    }

    public static void ensureMipmaps(ResourceLocation texture) {
        if (MIPMAPPED_TEXTURES.contains(texture)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        AbstractTexture texObj = mc.getTextureManager().getTexture(texture);
        if (texObj == null) {
            return;
        }
        int glId = texObj.getId();
        if (glId <= 0) {
            return;
        }
        GlStateManager._bindTexture(glId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 4);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameterf(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_LOD_BIAS, 0.4F);
        if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
            float maxAniso = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D,
                    EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                    Math.min(8.0F, Math.max(1.0F, maxAniso)));
        }
        MIPMAPPED_TEXTURES.add(texture);
    }

    public static void clearMipmapCache() {
        MIPMAPPED_TEXTURES.clear();
    }
}
