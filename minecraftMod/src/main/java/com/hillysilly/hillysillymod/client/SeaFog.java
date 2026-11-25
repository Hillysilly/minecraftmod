package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.sea.SeaBands;
import com.hillysilly.hillysillymod.sea.SeaTint;
import com.hillysilly.hillysillymod.sea.SeaView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.ViewportEvent;
import org.jspecify.annotations.Nullable;

/**
 * How far you can see through the water, by how deep you are.
 *
 * <p>Client-only, and necessarily so: fog distance is decided at render time
 * and there is nowhere else to decide it. This is the reason the depth bands
 * are bands rather than biomes - a biome can choose the water's colour, but it
 * has no say at all in how far it reaches.
 *
 * <p>Both hooks bail out unless the camera is actually underwater in the Deep
 * Sea, so a boat on the surface, another dimension and a pack with no bands all
 * behave exactly as vanilla does.
 */
final class SeaFog {
    private SeaFog() {}

    static void register() {
        ViewportEvent.RenderFog.BUS.addListener(SeaFog::onRenderFog);
        ViewportEvent.ComputeFogColor.BUS.addListener(SeaFog::onFogColor);
    }

    /**
     * The band the camera is in, or null if this is not a moment we touch.
     *
     * <p>{@code FogType.WATER} is the gate that matters: these numbers describe
     * looking through water, and applying them to a player standing in an air
     * pocket would black out a room for no reason.
     */
    private static SeaView viewFor(FogType type) {
        if (type != FogType.WATER) {
            return null;
        }
        Entity camera = Minecraft.getInstance().getCameraEntity();
        return SeaBands.around(camera);
    }

    /**
     * Water fog is the <em>environmental</em> pair, not the render-distance
     * one. {@code setNearPlaneDistance} and {@code setFarPlaneDistance} write
     * to {@link FogData#renderDistanceStart} and {@code renderDistanceEnd},
     * which is the haze at the edge of the loaded world; how far you can see
     * through water is {@code environmentalStart} / {@code environmentalEnd},
     * set from the biome's attributes by vanilla's {@code WaterFogEnvironment}
     * just before this fires. Writing the wrong pair leaves that untouched,
     * which looks exactly like the mod doing nothing.
     *
     * @return false, always. Forge hands over the live {@link FogData} and
     *         ignores whether the event was cancelled, so there is nothing to
     *         cancel for, and other listeners may as well get their turn.
     */
    private static boolean onRenderFog(ViewportEvent.RenderFog event) {
        SeaView band = viewFor(event.getType());
        if (band == null) {
            return false;
        }
        FogData fog = event.getData();
        fog.environmentalStart = band.fogStart();

        if (band.nightVision()) {
            // Up top, a potion may still push the water further back - vanilla
            // already widens underwater fog for night vision, and taking that
            // away where it does no harm would only be surprising.
            fog.environmentalEnd = Math.max(band.fogEnd(), fog.environmentalEnd);
        } else {
            // Down here the band's number is final. This is the whole of "night
            // vision does not help in the deep": the potion still brightens
            // what is within reach, and the water still ends where it ends.
            fog.environmentalEnd = band.fogEnd();
        }

        // WaterFogEnvironment keeps both of these level with the water's reach;
        // leaving them on vanilla's number would put a horizon behind the fog.
        fog.skyEnd = fog.environmentalEnd;
        fog.cloudEnd = fog.environmentalEnd;
        return false;
    }

    /**
     * The band's colour, pulled toward the biome's own where one asks for it.
     *
     * <p>A pure band colour was fine while the whole dimension was blue. The
     * deep ocean is not: its biomes are told apart by their tint before they
     * are told apart by anything else, and a band that overwrites the colour
     * leaves a graveyard and a vent field looking identical. So a biome may
     * claim the colour - see {@link SeaTint} - and the lerp is what keeps the
     * claim from also costing the depth: at full strength the abyss would be
     * as bright as the shallows, which is a worse lie than a navy graveyard.
     */
    private static void onFogColor(ViewportEvent.ComputeFogColor event) {
        SeaView band = viewFor(event.getCamera().getFluidInCamera());
        if (band == null) {
            return;
        }
        float red = band.red();
        float green = band.green();
        float blue = band.blue();

        SeaTint tint = SeaBands.tintFor(biomeAt(event.getCamera()));
        if (tint != null) {
            // By height, not just by biome: see SeaTint.strengthAt.
            float t = tint.strengthAt(event.getCamera().position().y());
            if (t <= 0.0F) {
                return;
            }
            red = Mth.lerp(t, red, tint.red());
            green = Mth.lerp(t, green, tint.green());
            blue = Mth.lerp(t, blue, tint.blue());
        }

        event.setRed(red);
        event.setGreen(green);
        event.setBlue(blue);
    }

    /** Which biome the camera is standing in, or null if that cannot be said. */
    private static net.minecraft.resources.@Nullable Identifier biomeAt(Camera camera) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        Holder<Biome> holder = level.getBiome(camera.blockPosition());
        return holder.unwrapKey().<net.minecraft.resources.Identifier>map(
            ResourceKey::identifier).orElse(null);
    }
}
