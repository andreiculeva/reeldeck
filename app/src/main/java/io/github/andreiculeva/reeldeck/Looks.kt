package io.github.andreiculeva.reeldeck

import io.github.andreiculeva.reeldeck.visual.engine.Blend
import io.github.andreiculeva.reeldeck.visual.engine.ColorMode
import io.github.andreiculeva.reeldeck.visual.engine.CutRate
import io.github.andreiculeva.reeldeck.visual.engine.Look
import io.github.andreiculeva.reeldeck.visual.engine.Palette
import io.github.andreiculeva.reeldeck.visual.engine.Scene

/** What scenes and palettes are called, and the looks that set everything at once. */
internal object Looks {
    fun sceneName(s: Scene) = when (s) {
        Scene.SPEAKERS -> R.string.scene_speakers
        Scene.DOODLES -> R.string.scene_doodles
        Scene.LASERS -> R.string.scene_lasers
        Scene.AURORA -> R.string.scene_aurora
        Scene.VINYL -> R.string.scene_vinyl
        Scene.SKULL -> R.string.scene_skull
        Scene.CRAWLER -> R.string.scene_crawler
        Scene.JELLY -> R.string.scene_jelly
        Scene.SWARM -> R.string.scene_swarm
        Scene.SMOKE -> R.string.scene_smoke
        Scene.ARC -> R.string.scene_arc
        Scene.CORAL -> R.string.scene_coral
        Scene.SHATTER -> R.string.scene_shatter
        Scene.CIRCUIT -> R.string.scene_circuit
        Scene.HELIX -> R.string.scene_helix
        Scene.PLANET -> R.string.scene_planet
        Scene.WARP -> R.string.scene_warp
        Scene.STAIRS -> R.string.scene_stairs
        Scene.GEARS -> R.string.scene_gears
        Scene.DIGITS -> R.string.scene_digits
        Scene.SCOPE -> R.string.scene_scope
        Scene.RIBBONS -> R.string.scene_ribbons
        Scene.BLOBS -> R.string.scene_blobs
        Scene.FRACTAL -> R.string.scene_fractal
        Scene.JULIA -> R.string.scene_julia
        Scene.FLOWER -> R.string.scene_flower
        Scene.HIGHWAY -> R.string.scene_highway
        Scene.RAIN -> R.string.scene_rain
        Scene.BOUNCE -> R.string.scene_bounce
        Scene.FACADE -> R.string.scene_facade
        Scene.ECLIPSE -> R.string.scene_eclipse
        Scene.SCALES -> R.string.scene_scales
        Scene.INKBLOT -> R.string.scene_inkblot
        Scene.TERRAIN -> R.string.scene_terrain
        Scene.CONSOLE -> R.string.scene_console
        Scene.CODE -> R.string.scene_code
        Scene.TRAILS -> R.string.scene_trails
        Scene.SHROOMS -> R.string.scene_shrooms
        Scene.MOTH -> R.string.scene_moth
        Scene.CUBES -> R.string.scene_cubes
        Scene.CASSETTE -> R.string.scene_cassette
        Scene.KEYS -> R.string.scene_keys
        Scene.PENDULUM -> R.string.scene_pendulum
        Scene.CLOCK -> R.string.scene_clock
        Scene.KNOT -> R.string.scene_knot
        Scene.OCEAN -> R.string.scene_ocean
        Scene.PIPES -> R.string.scene_pipes
        Scene.BALLOONS -> R.string.scene_balloons
        Scene.CONFETTI -> R.string.scene_confetti
        Scene.DOMINOES -> R.string.scene_dominoes
        Scene.SHAPES -> R.string.scene_shapes
        Scene.BLOCKS -> R.string.scene_blocks
        Scene.TUNNEL -> R.string.scene_tunnel
        Scene.DOTS -> R.string.scene_dots
        Scene.MACHINE -> R.string.scene_machine
        Scene.IRIS -> R.string.scene_iris
        Scene.BARS -> R.string.scene_bars
        Scene.LIQUID -> R.string.scene_liquid
        Scene.ORB -> R.string.scene_orb
        Scene.CORRIDOR -> R.string.scene_corridor
    }

    fun paletteName(id: String) = when (id) {
        Palette.MIX -> R.string.palette_mix
        "redline" -> R.string.palette_redline
        "voltage" -> R.string.palette_voltage
        "mono" -> R.string.palette_mono
        "deepsea" -> R.string.palette_deepsea
        "acid" -> R.string.palette_acid
        "sodium" -> R.string.palette_sodium
        "ultraviolet" -> R.string.palette_ultraviolet
        "infrared" -> R.string.palette_infrared
        "glacier" -> R.string.palette_glacier
        "toxic" -> R.string.palette_toxic
        "clash" -> R.string.palette_clash
        "poison" -> R.string.palette_poison
        "overheat" -> R.string.palette_overheat
        "laser" -> R.string.palette_laser
        "siren" -> R.string.palette_siren
        "battery" -> R.string.palette_battery
        "candy" -> R.string.palette_candy
        "riot" -> R.string.palette_riot
        "venom" -> R.string.palette_venom
        "frost" -> R.string.palette_frost
        else -> R.string.palette_copper
    }

    private fun named(id: String) = Palette.byId(id)!!

    val presets: List<Pair<Int, (Look) -> Look>> = listOf(
        R.string.preset_all to { l -> Look(text = l.text, textPlace = l.textPlace, timecode = l.timecode, seed = l.seed) },
        R.string.preset_club to { l ->
            l.copy(scenes = setOf(Scene.LASERS, Scene.DOODLES, Scene.SPEAKERS, Scene.VINYL, Scene.CONSOLE, Scene.CASSETTE, Scene.ORB, Scene.KEYS, Scene.HIGHWAY, Scene.CONFETTI, Scene.ARC, Scene.WARP, Scene.SCOPE), palette = Palette.mix)
        },
        R.string.preset_neon to { l ->
            l.copy(scenes = setOf(Scene.SHAPES, Scene.TUNNEL, Scene.DOTS, Scene.CORRIDOR, Scene.ARC, Scene.RIBBONS, Scene.TRAILS, Scene.HIGHWAY, Scene.LASERS, Scene.WARP, Scene.CIRCUIT, Scene.SCOPE), palette = named("voltage"), colorMode = ColorMode.SWAP, glow = 0.8f, grain = 0.15f)
        },
        R.string.preset_industrial to { l ->
            l.copy(scenes = setOf(Scene.BLOCKS, Scene.MACHINE, Scene.GEARS, Scene.PIPES, Scene.CRAWLER, Scene.SPEAKERS, Scene.CONSOLE, Scene.FRACTAL, Scene.CODE, Scene.CIRCUIT, Scene.CUBES, Scene.BARS, Scene.SKULL), palette = named("redline"), colorMode = ColorMode.FIXED, glitch = 0.65f, glow = 0.3f, punch = 0.7f, grain = 0.5f)
        },
        R.string.preset_dream to { l ->
            l.copy(scenes = setOf(Scene.LIQUID, Scene.AURORA, Scene.SMOKE, Scene.JELLY, Scene.OCEAN, Scene.RIBBONS, Scene.FLOWER, Scene.PLANET, Scene.ECLIPSE, Scene.MOTH, Scene.BLOBS, Scene.RAIN, Scene.SWARM, Scene.BALLOONS, Scene.TERRAIN), palette = named("ultraviolet"), blend = Blend.LONG, cutRate = CutRate.SLOW, colorMode = ColorMode.SWAP, chaos = 0.15f, lights = 0.3f, contrast = 0.4f, glitch = 0.1f, smear = 0.55f, glow = 0.6f, punch = 0.35f, flash = 0.1f, grain = 0.2f)
        },
        R.string.preset_creepy to { l ->
            l.copy(scenes = setOf(Scene.SKULL, Scene.CRAWLER, Scene.IRIS, Scene.MOTH, Scene.INKBLOT, Scene.JELLY, Scene.SMOKE, Scene.CLOCK, Scene.STAIRS, Scene.SCALES, Scene.ECLIPSE), palette = named("infrared"), colorMode = ColorMode.FIXED, grain = 0.6f)
        },
        R.string.preset_mono to { l -> l.copy(scenes = Scene.entries.toSet(), palette = named("mono"), colorMode = ColorMode.FIXED, grain = 0.6f) },
        R.string.preset_broken to { l ->
            l.copy(scenes = Scene.entries.toSet(), variety = 1f, chaos = 1f, lights = 1f, contrast = 1f, colorMode = ColorMode.BEAT, glitch = 1f, smear = 1f, glow = 0.5f, punch = 0.8f, grain = 0.7f, timecode = true, cutRate = CutRate.FAST)
        },
        R.string.preset_clean to { l -> l.copy(variety = 0.25f, chaos = 0f, lights = 0f, contrast = 0.5f, colorMode = ColorMode.SWAP, glitch = 0f, smear = 0f, flash = 0f, grain = 0f, glow = 0.45f, punch = 0.4f, timecode = false) },
    )

}
