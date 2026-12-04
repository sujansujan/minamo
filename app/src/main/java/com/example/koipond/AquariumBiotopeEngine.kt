package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Zero-Allocation Nature Aquarium × Southeast Asian Betta Biotope Engine (v2.12.0).
 *
 * Highlights:
 * - Takashi Amano Nature Aquarium composition: sloped aquasoil-to-cosmetic-sand valley,
 *   gnarled 5-branch Asian spiderwood centerpiece with Java Moss cushions & shadowed hiding arch,
 *   and 5 distinct aquatic plant species across 4 depth planes (red-tipped Rotala, Vallisneria,
 *   Java Fern, Anubias/Bucephalandra hammocks, bronze Cryptocoryne, Dwarf Hairgrass, Catappa leaves
 *   & alder cones, floating Frogbit/Salvinia with dappled light rays & bubble nest).
 * - Distinct Betta Varieties with genuinely different silhouettes & behaviors:
 *   HALFMOON (180° scalloped fan), CROWNTAIL (dramatic comb-spiked rays), DUMBO_VEIL (huge fluttering
 *   elephant-ear pectorals + drooping veil), and PLAKAT (agile compact Koi fighter), all driven by
 *   12-joint 3D articulated spines swimming freely in 360° X/Y/Z with true depth perspective sizing.
 * - Anatomically detailed 3D Tank Cleaners & Critters in a Unified Painter's Algorithm Z-Sort:
 *   Otocinclus & Bristlenose Pleco cling to FRONT glass (showing ventral belly + pulsing sucker mouth!),
 *   BACK glass (smaller hazed dorsal view!), SIDE glass, and driftwood; articulated Panda Corydoras
 *   forage in 3D depth across the sloped sand; segmented Red Cherry Shrimps hop between depth planes;
 *   and a Golden Mystery Snail climbs front glass, back glass, and stones.
 * - Rare occasional curious pet cat visitor peeking over the rim and dipping a playful paw while
 *   every Betta always darts safely into plant cover.
 */
class AquariumBiotopeEngine {

    private enum class BettaVariety { HALFMOON, CROWNTAIL, DUMBO_VEIL, PLAKAT }
    private enum class BettaState { CRUISE, HOVER, HIDE, REST, BREATH, INSPECT, CHASE, ESCAPE }
    private enum class CatState { HIDDEN, PEEKING, STALKING, DIPPING, RETRACT, LEAVING }
    private enum class SurfacePlane { FRONT_GLASS, BACK_GLASS, LEFT_GLASS, RIGHT_GLASS, WOOD, STONE, TRANSIT }

    private class BettaFish(
        var variety: BettaVariety,
        var bodyCol: Int,
        var bodyHi: Int,
        var finBase: Int,
        var finMid: Int,
        var finTip: Int,
        var spotCol: Int,
        val restAnchorIdx: Int,
        val hideAnchorIdx: Int
    ) {
        val nx = FloatArray(SPINE_N)
        val ny = FloatArray(SPINE_N)
        val nz = FloatArray(SPINE_N)
        var vx = 16f
        var vy = 0f
        var vz = 0f
        var speed = 16f
        var swimPhase = 0f
        var pecPhase = 0f
        var state = BettaState.CRUISE
        var stateTimer = 2.5f
        var breathTimer = 18f
        var hideCooldown = 6f
        var targetX = 0.5f
        var targetY = 0.45f
        var targetZ = 0.45f
        var flare = 0f
        var zDepth = 0.45f
        var sortZ = 0.45f
        var smoothFacing = 1f
        var chaseTargetKind = 0 // 0=Betta, 1=Rasbora, 2=GlassCatfish
        var chaseTargetIdx = 0
        var chaseCooldown = 9f
    }

    private class OtoCleaner(
        var plane: SurfacePlane,
        var normX: Float,
        var normY: Float,
        var zDepth: Float,
        var angleRad: Float, // travel orientation on front/back glass
        var pauseTimer: Float,
        var transitProgress: Float = 0f,
        var startX: Float = 0.03f,
        var startY: Float = 0.45f,
        var startZ: Float = 0.40f,
        var endX: Float = 0.50f,
        var endY: Float = 0.50f,
        var endZ: Float = 0.03f,
        var nextPlane: SurfacePlane = SurfacePlane.FRONT_GLASS,
        var phase: Float = 0f
    )

    private class BristlenosePleco(
        var plane: SurfacePlane = SurfacePlane.WOOD,
        var woodT: Float = 0.24f,
        var woodDir: Float = 1f,
        var normX: Float = 0.44f,
        var normY: Float = 0.68f,
        var zDepth: Float = 0.54f,
        var angleRad: Float = -0.35f,
        var pauseTimer: Float = 3.5f,
        var transitProgress: Float = 0f,
        var startX: Float = 0.44f,
        var startY: Float = 0.68f,
        var startZ: Float = 0.54f,
        var endX: Float = 0.34f,
        var endY: Float = 0.52f,
        var endZ: Float = 0.04f,
        var nextPlane: SurfacePlane = SurfacePlane.FRONT_GLASS,
        var phase: Float = 0f
    )

    private class CoryCatfish(
        var normX: Float,
        var normY: Float,
        var zDepth: Float,
        var targetX: Float,
        var targetZ: Float,
        var dir: Float,
        var pauseTimer: Float,
        var dashPhase: Float = 0f,
        var dashTimer: Float = 28f,
        var snuffleTimer: Float = 0f,
        var phase: Float = 0f,
        var sortZ: Float = zDepth
    )

    private class CherryShrimp(
        var homeKind: Int, // 0=woodMain(z=0.52), 1=woodBranch(z=0.56), 2=frontStone(z=0.18), 3=midMoss(z=0.44), 4=backMoss(z=0.78), 5=catappa(z=0.28)
        var t: Float,
        var zDepth: Float,
        var dir: Float,
        var hopProgress: Float = 0f,
        var hopStartX: Float = 0f,
        var hopStartY: Float = 0f,
        var hopStartZ: Float = 0.5f,
        var hopEndX: Float = 0f,
        var hopEndY: Float = 0f,
        var hopEndZ: Float = 0.5f,
        var phase: Float = 0f
    )

    private class MysterySnail(
        var plane: SurfacePlane = SurfacePlane.STONE,
        var normX: Float = 0.56f,
        var normY: Float = 0.96f,
        var zDepth: Float = 0.24f,
        var angleRad: Float = 0f,
        var dir: Float = 1f,
        var retractTimer: Float = 0f,
        var stateTimer: Float = 18f,
        var phase: Float = 0f
    )

    private enum class ShoalSpecies(val displayName: String) {
        HARLEQUIN_RASBORA("harlequin rasboras"),
        CARDINAL_TETRA("cardinal tetras"),
        CELESTIAL_PEARL_DANIO("galaxy danios"),
        RUMMY_NOSE_TETRA("rummy-nose tetras")
    }

    private enum class PairSpecies(val displayName: String) {
        GLASS_CATFISH("glass catfish"),
        HONEY_GOURAMI("honey gouramis")
    }

    private enum class CleanerStarSpecies(val displayName: String) {
        BRISTLENOSE_PLECO("pleco"),
        HILLSTREAM_LOACH("hillstream loach")
    }

    private enum class ShrimpMorph(val displayName: String) {
        RED_CHERRY("cherry shrimp"),
        BLUE_DREAM("blue dream shrimp"),
        CRYSTAL_RED_BEE("crystal bee shrimp")
    }

    private class HarlequinRasbora(
        var x: Float = 0f,
        var y: Float = 0f,
        var z: Float = 0.45f,
        var vx: Float = 18f,
        var vy: Float = 0f,
        var vz: Float = 0f,
        var phase: Float = 0f,
        var dartTimer: Float = 0f,
        var smoothFacing: Float = 1f,
        var smoothPitch: Float = 0f,
        var sortZ: Float = 0.45f
    )

    private class GlassCatfish(
        var normX: Float,
        var normY: Float,
        var zDepth: Float,
        var phase: Float,
        var vx: Float = 0.03f,
        var vy: Float = 0f,
        var vz: Float = 0f,
        var smoothFacing: Float = 1f,
        var smoothPitch: Float = 0f,
        var spookOffset: Float = 0f,
        var sortZ: Float = zDepth
    )

    private class KuhliLoach {
        val kx = FloatArray(KUHLI_N)
        val ky = FloatArray(KUHLI_N)
        val kz = FloatArray(KUHLI_N)
        var vx = 14f
        var vy = 0f
        var vz = 0f
        var phase = 0f
        var targetX = 0.46f
        var targetY = 0.90f
        var targetZ = 0.42f
        var stateTimer = 3.0f
        var zDepth = 0.42f
        var sortZ = 0.42f
    }

    private class MicroBubble(
        var x: Float = 0f,
        var y: Float = 0f,
        var r: Float = 2f,
        var vy: Float = 28f,
        var phase: Float = 0f,
        var kind: Int = 0, // 0=diffuser, 1=breath/splash, 2=plant pearling
        var active: Boolean = false
    )

    private class WaterMote(
        var nx: Float = 0.5f,
        var ny: Float = 0.5f,
        var r: Float = 1.2f,
        var phase: Float = 0f,
        var drift: Float = 0f
    )

    private class SandPuff(
        var x: Float = 0f,
        var y: Float = 0f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var age: Float = 0f,
        var maxAge: Float = 1.2f,
        var active: Boolean = false
    )

    private class TankPellet(
        var x: Float = 0f,
        var y: Float = 0f,
        var z: Float = 0.35f,
        var isWafer: Boolean = false,
        var restTimer: Float = 0f,
        var active: Boolean = false
    )

    private data class AquariumPalette(
        var roomTop: Int = 0,
        var roomBot: Int = 0,
        var shelfTop: Int = 0,
        var shelfFront: Int = 0,
        var shelfGrain: Int = 0,
        var lampBody: Int = 0,
        var lampGlow: Int = 0,
        var beamTop: Int = 0,
        var beamBot: Int = 0,
        var waterTop: Int = 0,
        var waterMid: Int = 0,
        var waterBot: Int = 0,
        var fogColor: Int = 0,
        var tanninColor: Int = 0,
        var glassEdge: Int = 0,
        var glassTint: Int = 0,
        var contour: Int = 0,
        var soilBack: Int = 0,
        var sandTop: Int = 0,
        var sandBot: Int = 0,
        var caustic: Int = 0,
        var woodDark: Int = 0,
        var woodMid: Int = 0,
        var woodRim: Int = 0,
        var rotalaStem: Int = 0,
        var rotalaTip: Int = 0,
        var plantBack: Int = 0,
        var plantMid: Int = 0,
        var plantFront: Int = 0,
        var fernDark: Int = 0,
        var fernHi: Int = 0,
        var anubias: Int = 0,
        var anubiasHi: Int = 0,
        var cryptBronze: Int = 0,
        var cryptOlive: Int = 0,
        var moss: Int = 0,
        var mossHi: Int = 0,
        var catappa: Int = 0,
        var stoneDark: Int = 0,
        var stoneMid: Int = 0,
        var stoneHi: Int = 0,
        var catBody: Int = 0,
        var catRim: Int = 0,
        var catEye: Int = 0,
        var moteColor: Int = 0,
        var bubbleColor: Int = 0,
        var isAmoled: Boolean = false,
        var isDaylight: Boolean = false,
        var isNight: Boolean = false
    )

    private val rand = Random(System.nanoTime())
    private var simTime = 0f
    private var initialized = false
    private var lastWidth = 0f
    private var lastHeight = 0f

    // Tank rectangle in pixels
    private var tankX = 24f
    private var tankY = 400f
    private var tankW = 420f
    private var tankH = 520f
    private var waterY = 436f
    private var sandY = 860f
    private var lampY = 270f
    private var lampW = 310f
    private var lampPulseTimer = 0f
    private var pearlingCooldown = 1.2f

    // 1D Spring-Wave Water Surface Heightfield
    private val waveN = 48
    private val waveH = FloatArray(waveN)
    private val waveV = FloatArray(waveN)

    // 3 Genuinely Distinct Betta Varieties (Different silhouettes, fins & movement!)
    private val bettas = arrayOf(
        // 0: Royal Halfmoon (180° sweeping scalloped silk fan, deliberate majestic swimmer)
        BettaFish(
            variety = BettaVariety.HALFMOON,
            bodyCol = 0xFFDF4E3C.toInt(), bodyHi = 0xFFFA9E78.toInt(),
            finBase = 0xFFD63B34.toInt(), finMid = 0xFFF26C56.toInt(), finTip = 0xFF7BE2EA.toInt(),
            spotCol = 0xFF283A5E.toInt(),
            restAnchorIdx = 0, hideAnchorIdx = 0
        ),
        // 1: Spiky Crowntail (dramatic web-reduced comb-spiked rays, agile explorer!)
        BettaFish(
            variety = BettaVariety.CROWNTAIL,
            bodyCol = 0xFF218696.toInt(), bodyHi = 0xFF6BE4EE.toInt(),
            finBase = 0xFF1E6E82.toInt(), finMid = 0xFFD94A84.toInt(), finTip = 0xFFFFB2D0.toInt(),
            spotCol = 0xFF15384A.toInt(),
            restAnchorIdx = 1, hideAnchorIdx = 1
        ),
        // 2: Dumbo Elephant-Ear Veiltail (huge fluttering luminous pectoral ears + drooping pointed veil!)
        BettaFish(
            variety = BettaVariety.DUMBO_VEIL,
            bodyCol = 0xFF2E4D92.toInt(), bodyHi = 0xFF6B98EE.toInt(),
            finBase = 0xFF264080.toInt(), finMid = 0xFF4C72C6.toInt(), finTip = 0xFFF4C860.toInt(),
            spotCol = 0xFFF5ECE0.toInt(),
            restAnchorIdx = 2, hideAnchorIdx = 2
        )
    )

    // Upgraded 3D Tank Cleaners & Critters (can stick to FRONT glass, BACK glass, SIDE glass & wood!)
    private val otos = arrayOf(
        OtoCleaner(SurfacePlane.FRONT_GLASS, 0.24f, 0.56f, 0.03f, -1.25f, 2.2f, phase = 0.4f),
        OtoCleaner(SurfacePlane.BACK_GLASS, 0.78f, 0.44f, 0.94f, -1.85f, 3.4f, phase = 2.6f)
    )
    private val pleco = BristlenosePleco()
    private val corys = arrayOf(
        CoryCatfish(0.24f, 0.95f, 0.22f, 0.38f, 0.34f, 1f, 1.4f, dashTimer = 30f, phase = 0.2f),
        CoryCatfish(0.36f, 0.96f, 0.48f, 0.22f, 0.26f, -1f, 2.4f, dashTimer = 48f, phase = 2.1f)
    )
    private val snail = MysterySnail()
    private val shrimps = arrayOf(
        CherryShrimp(0, 0.28f, 0.52f, 1f, phase = 0.3f),
        CherryShrimp(0, 0.72f, 0.52f, -1f, phase = 1.5f),
        CherryShrimp(1, 0.58f, 0.56f, -1f, phase = 2.7f),
        CherryShrimp(2, 0.0f, 0.18f, 1f, phase = 3.6f),  // Foreground mossy stone (larger & crisp!)
        CherryShrimp(4, 0.0f, 0.78f, -1f, phase = 4.9f)  // Background moss (smaller & depth-hazed!)
    )

    // Unique Rotating Community Tankmates (Spacious 4-fish shoal + 2 gliding pair fish + rotating star cleaner & designer shrimps!)
    private var activeShoalSpecies = ShoalSpecies.HARLEQUIN_RASBORA
    private var activePairSpecies = PairSpecies.GLASS_CATFISH
    private var activeCleanerStar = CleanerStarSpecies.BRISTLENOSE_PLECO
    private var activeShrimpMorph = ShrimpMorph.RED_CHERRY
    private val rasboras = Array(4) { HarlequinRasbora() }
    private var rasboraGoalX = 0.36f
    private var rasboraGoalY = 0.30f
    private var rasboraGoalZ = 0.36f
    private var rasboraGoalTimer = 4.5f

    private val glassCats = arrayOf(
        GlassCatfish(0.28f, 0.34f, 0.36f, 0.4f),
        GlassCatfish(0.36f, 0.40f, 0.54f, 2.3f)
    )
    private var pairGoalX = 0.68f
    private var pairGoalY = 0.36f
    private var pairGoalZ = 0.44f
    private var pairHoverTimer = 2.4f
    private val kuhli = KuhliLoach()

    val activeCommunitySummary: String
        get() = "bettas · " + activeShoalSpecies.displayName + " · " + activePairSpecies.displayName + " · " + activeCleanerStar.displayName

    // Reactive Spring-Damped Plant Sway (passing fish physically part the foreground Vallisneria!)
    private var leftPlantBend = 0f
    private var leftPlantVel = 0f
    private var rightPlantBend = 0f
    private var rightPlantVel = 0f

    // Unified Zero-Allocation Depth-Sorted Draw Queue across ALL living creatures & hardscape layers!
    // Kind: 0=Betta, 1=Oto, 2=Pleco, 3=Cory, 4=Shrimp, 5=Snail, 6=MidHardscape, 7=FgBotanicals, 8=FgPlants,
    //       9=HarlequinRasbora, 10=GlassCatfish, 11=KuhliLoach
    private val maxEntities = 36
    private val drawKind = IntArray(maxEntities)
    private val drawIdx = IntArray(maxEntities)
    private val drawZ = FloatArray(maxEntities)

    // Ambient particles & food
    private val bubbles = Array(30) { MicroBubble() }
    private val motes = Array(24) { WaterMote() }
    private val sandPuffs = Array(14) { SandPuff() }
    private var nextPuffIdx = 0
    private val pellets = Array(8) { TankPellet() }
    private var nextPelletIdx = 0

    // Rare Occasional Pet Cat Visitor (absent ~88% of the time!)
    private var catState = CatState.HIDDEN
    private var catTimer = 42f
    private var catRise = 0f
    private var catPawDip = 0f
    private var catSide = 1f
    private var catSwipesLeft = 0
    private var catEyeLookX = -0.6f
    private var catEyeLookY = 0.4f
    private var catTargetBetta = 0
    private var catEarTwitch = 0f
    private var catSplashFired = false
    private var catActionIsGlassPat = false
    private var catGlassPatYFrac = 0.42f
    private var catBlinkTimer = 2.4f
    private var catBlinkDur = 0f
    private var catHeadTiltDeg = 0f
    private var catCalmWatchOnly = false

    // Active sunken wafer coordinates (so Cherry Shrimps gather around it too!)
    private var activeWaferPxX = -1f
    private var activeWaferPxY = -1f
    private var activeWaferZ = 0.32f

    // Living Betta Surface Bubble Nest state (grows when Halfmoon Betta blows fresh bubbles!)
    private var bubbleNestCount = 9
    private var bubbleNestDecayTimer = 28f
    private val floaterBaseFracs = floatArrayOf(0.18f, 0.24f, 0.29f, 0.58f, 0.65f, 0.73f)
    private val floaterLiveFracs = floatArrayOf(0.18f, 0.24f, 0.29f, 0.58f, 0.65f, 0.73f)

    val isHighMotion: Boolean
        get() = catState != CatState.HIDDEN ||
            lampPulseTimer > 0f ||
            pellets.any { it.active }

    // Reusable Zero-Alloc Paints, Paths, Matrix & Scratch Buffers
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderMatrix = Matrix()
    private val destRect = RectF()
    private val shapePath = Path()
    private val detailPath = Path()
    private val veilPath = Path()
    private val bodyPath = Path()
    private val rayStartsBuf = FloatArray(4)
    private val rayWidthsBuf = FloatArray(4)
    private val mossTFracs = floatArrayOf(0.22f, 0.42f, 0.64f)
    private val fernAngles = floatArrayOf(-52f, -26f, -4f, 20f, 44f)
    private val anubiasOffX = floatArrayOf(-24f, 0f, 23f, -17f, 17f)
    private val anubiasOffY = floatArrayOf(-11f, -22f, -12f, -1f, -1f)
    private val anubiasAngles = floatArrayOf(-33f, -4f, 32f, -52f, 50f)
    private val cryptAngles = floatArrayOf(-64f, -34f, -6f, 26f, 58f)

    /**
     * Smooth, flicker-proof 2.5D Painter's Algorithm Z-layering!
     * - Prevents fish from flickering in & out of foliage via hysteresis deadbands around each plant plane.
     * - Prevents fish from popping straight through solid foliage ("appearing out of nowhere") by locking
     *   their Z-side while overlapping a foliage bounding box, so they always emerge naturally around the edges!
     */
    private fun advanceSafeSortZ(currentSortZ: Float, rawZ: Float, xFrac: Float, yFrac: Float, dt: Float): Float {
        var target = rawZ.coerceIn(0.14f, 0.88f)

        // 1. Midground Spiderwood + Java Fern + Anubias Island (plane z = 0.54f)
        val overlapsMidHardscape = (xFrac in 0.36f..0.94f && yFrac > 0.40f)
        if (overlapsMidHardscape) {
            target = if (currentSortZ < 0.54f) target.coerceAtMost(0.50f) else target.coerceAtLeast(0.58f)
        } else if (abs(target - 0.54f) < 0.045f) {
            target = if (currentSortZ < 0.54f) 0.495f else 0.585f
        }

        // 2. Foreground Stones + Cryptocoryne + Hairgrass (plane z = 0.25f)
        val overlapsForeBotanicals = (yFrac > 0.72f)
        if (overlapsForeBotanicals) {
            target = if (currentSortZ < 0.25f) target.coerceAtMost(0.22f) else target.coerceAtLeast(0.28f)
        } else if (abs(target - 0.25f) < 0.035f) {
            target = if (currentSortZ < 0.25f) 0.215f else 0.285f
        }

        // 3. Foreground Framing Vallisneria (plane z = 0.11f) — swimmers stay behind or cleanly clear!
        if ((xFrac < 0.16f || xFrac > 0.84f) && yFrac > 0.32f) {
            target = target.coerceAtLeast(0.15f)
        }

        return currentSortZ + (target - currentSortZ) * (1f - exp(-4.2f * dt))
    }

    private var isBakingAtlas = false
    private var morphVersion = 1
    private var gpuQueueCount = 0

    // Parallax-Invariant Cached LinearGradients + Tiny 128x128 Pre-Baked Radial Bitmaps (64KB each, zero per-tilt allocs!)
    private val aqPal = AquariumPalette()
    private var cachedRoomH = -1f; private var cachedRoomTop = 0; private var cachedRoomBot = 0
    private var roomGrad: LinearGradient? = null
    private var cachedWaterSpan = -1f
    private var cachedWaterTop = 0; private var cachedWaterMid = 0; private var cachedWaterBot = 0
    private var waterGrad: LinearGradient? = null
    private var cachedBeamSpan = -1f
    private var cachedBeamTop = 0; private var cachedBeamBot = 0
    private var beamGrad: LinearGradient? = null
    private var cachedSandSpan = -1f
    private var cachedSandTop = 0; private var cachedSandBot = 0
    private var sandGrad: LinearGradient? = null
    private var cachedHaloCol = 0
    private var wallHaloBitmap: Bitmap? = null
    private var interiorVignetteBitmap: Bitmap? = null

    // Static Aquascape Layer Caches (rebuilt ONLY on resize/theme change — collapses 15M+ px overdraw to 1 memcpy!)
    private var cachedBackdropW = 0
    private var cachedBackdropH = 0
    private var cachedBackdropTankY = -1
    private var cachedBackdropClarity = -1
    private var cachedStaticW = 0
    private var cachedStaticH = 0
    private var cachedStaticPalHash = 0
    private var fullBackdropBitmap: Bitmap? = null
    private var staticMidHardscapeBitmap: Bitmap? = null
    private var staticForeBotanicalsBitmap: Bitmap? = null
    private var liveParallaxX = 0f

    private fun computeStaticPalHash(): Int {
        var h = aqPal.roomTop
        h = h * 31 + aqPal.roomBot
        h = h * 31 + aqPal.waterTop
        h = h * 31 + aqPal.waterMid
        h = h * 31 + aqPal.waterBot
        h = h * 31 + aqPal.soilBack
        h = h * 31 + aqPal.sandTop
        h = h * 31 + aqPal.sandBot
        h = h * 31 + aqPal.stoneDark
        h = h * 31 + aqPal.woodMid
        h = h * 31 + aqPal.moss
        h = h * 31 + aqPal.catappa
        h = h * 31 + if (aqPal.isAmoled) 1 else 0
        return h
    }

    private fun invalidateStaticLayersIfNeeded(w: Int, h: Int, waterClarity: Float) {
        val tw = tankW.roundToInt().coerceAtLeast(64)
        val th = tankH.roundToInt().coerceAtLeast(64)
        val ty = tankY.roundToInt()
        val clarityKey = (waterClarity * 20f).roundToInt()
        val ph = computeStaticPalHash()
        if (cachedBackdropW != w || cachedBackdropH != h || cachedBackdropTankY != ty ||
            cachedBackdropClarity != clarityKey ||
            cachedStaticW != tw || cachedStaticH != th || cachedStaticPalHash != ph
        ) {
            cachedBackdropW = w
            cachedBackdropH = h
            cachedBackdropTankY = ty
            cachedBackdropClarity = clarityKey
            cachedStaticW = tw
            cachedStaticH = th
            cachedStaticPalHash = ph
            fullBackdropBitmap?.let { if (!it.isRecycled) it.recycle() }
            fullBackdropBitmap = null
            staticMidHardscapeBitmap?.let { if (!it.isRecycled) it.recycle() }
            staticMidHardscapeBitmap = null
            staticForeBotanicalsBitmap?.let { if (!it.isRecycled) it.recycle() }
            staticForeBotanicalsBitmap = null
        }
    }

    fun releaseCaches() {
        gradPaint.shader = null
        roomGrad = null
        waterGrad = null
        beamGrad = null
        sandGrad = null
        cachedRoomH = -1f
        cachedWaterSpan = -1f
        cachedBeamSpan = -1f
        cachedSandSpan = -1f
        cachedHaloCol = 0
        cachedBackdropW = 0
        cachedBackdropH = 0
        cachedBackdropTankY = -1
        cachedStaticW = 0
        cachedStaticH = 0
        cachedStaticPalHash = 0
        wallHaloBitmap?.let { if (!it.isRecycled) it.recycle() }
        wallHaloBitmap = null
        interiorVignetteBitmap?.let { if (!it.isRecycled) it.recycle() }
        interiorVignetteBitmap = null
        fullBackdropBitmap?.let { if (!it.isRecycled) it.recycle() }
        fullBackdropBitmap = null
        staticMidHardscapeBitmap?.let { if (!it.isRecycled) it.recycle() }
        staticMidHardscapeBitmap = null
        staticForeBotanicalsBitmap?.let { if (!it.isRecycled) it.recycle() }
        staticForeBotanicalsBitmap = null
    }

    // Betta 3D Spine Scratch Buffers (Zero-Allocation!)
    private val projX = FloatArray(SPINE_N)
    private val projY = FloatArray(SPINE_N)
    private val projS = FloatArray(SPINE_N)
    private val tangX = FloatArray(SPINE_N)
    private val tangY = FloatArray(SPINE_N)
    private val upX = FloatArray(SPINE_N)
    private val upY = FloatArray(SPINE_N)
    private val outX = FloatArray(SPINE_N)
    private val outY = FloatArray(SPINE_N)
    private val topEdgeX = FloatArray(8)
    private val topEdgeY = FloatArray(8)
    private val botEdgeX = FloatArray(8)
    private val botEdgeY = FloatArray(8)
    private val bodyRadii = floatArrayOf(0.036f, 0.118f, 0.154f, 0.144f, 0.112f, 0.074f, 0.044f, 0.024f)

    // Tapered driftwood scratch buffers
    private val woodSteps = 14
    private val woodLX = FloatArray(woodSteps + 1)
    private val woodLY = FloatArray(woodSteps + 1)
    private val woodRX = FloatArray(woodSteps + 1)
    private val woodRY = FloatArray(woodSteps + 1)

    // =========================================================================
    // PUBLIC INTERACTION & LIFECYCLE HOOKS
    // =========================================================================

    fun summonCatVisitNow(): String = startCatVisit(allowCalmWatch = false)

    private fun startCatVisit(allowCalmWatch: Boolean): String {
        if (catState == CatState.HIDDEN) {
            catSide = if (rand.nextFloat() < 0.65f) 1f else -1f
            catState = CatState.PEEKING
            catTimer = 0f
            catCalmWatchOnly = allowCalmWatch && rand.nextFloat() < 0.34f
            catSwipesLeft = if (catCalmWatchOnly) 0 else (1 + if (rand.nextFloat() < 0.45f) 1 else 0)
            catSplashFired = false
            catActionIsGlassPat = rand.nextFloat() < 0.45f
            catBlinkTimer = 1.6f + rand.nextFloat() * 1.8f
            catBlinkDur = 0f
            catHeadTiltDeg = 0f
            val rimX = if (catSide > 0f) tankX + tankW * 0.76f else tankX + tankW * 0.24f
            var best = 0
            var bestD = Float.MAX_VALUE
            for (i in bettas.indices) {
                val d = abs(bettas[i].nx[0] - rimX)
                if (d < bestD) { bestD = d; best = i }
            }
            catTargetBetta = best
        }
        return "curious cat peeking at the tank!"
    }

    fun randomizeMorphs(seed: Long) {
        val r = Random(seed)
        val morphs = arrayOf(
            // Koi-Vermilion Halfmoon
            intArrayOf(0xFFDF4E3C.toInt(), 0xFFFA9E78.toInt(), 0xFFD63B34.toInt(), 0xFFF26C56.toInt(), 0xFF7BE2EA.toInt(), 0xFF283A5E.toInt()),
            // Turquoise-Rose Crowntail
            intArrayOf(0xFF218696.toInt(), 0xFF6BE4EE.toInt(), 0xFF1E6E82.toInt(), 0xFFD94A84.toInt(), 0xFFFFB2D0.toInt(), 0xFF15384A.toInt()),
            // Cobalt-Mustard Dumbo Veil
            intArrayOf(0xFF2E4D92.toInt(), 0xFF6B98EE.toInt(), 0xFF264080.toInt(), 0xFF4C72C6.toInt(), 0xFFF4C860.toInt(), 0xFFF5ECE0.toInt()),
            // Calico Galaxy Koi Plakat
            intArrayOf(0xFFE66B32.toInt(), 0xFFFFC078.toInt(), 0xFFC94A22.toInt(), 0xFFE8864C.toInt(), 0xFFFFF0C8.toInt(), 0xFF1D3554.toInt()),
            // Orchid-Teal Crowntail / Dumbo
            intArrayOf(0xFF6B429E.toInt(), 0xFFBA8CF2.toInt(), 0xFF533082.toInt(), 0xFF9C5AD6.toInt(), 0xFF82ECE6.toInt(), 0xFFF7E2EE.toInt())
        )
        val varietySets = arrayOf(
            arrayOf(BettaVariety.HALFMOON, BettaVariety.CROWNTAIL, BettaVariety.DUMBO_VEIL),
            arrayOf(BettaVariety.HALFMOON, BettaVariety.PLAKAT, BettaVariety.CROWNTAIL),
            arrayOf(BettaVariety.DUMBO_VEIL, BettaVariety.PLAKAT, BettaVariety.HALFMOON)
        )
        val vSet = varietySets[r.nextInt(varietySets.size)]
        val offset = r.nextInt(morphs.size)
        for (i in bettas.indices) {
            val m = morphs[(offset + i) % morphs.size]
            bettas[i].variety = vSet[i]
            bettas[i].bodyCol = m[0]
            bettas[i].bodyHi = m[1]
            bettas[i].finBase = m[2]
            bettas[i].finMid = m[3]
            bettas[i].finTip = m[4]
            bettas[i].spotCol = m[5]
        }
        // Rotate community shoal, pair, star cleaner & designer shrimp morphs cleanly without crowding!
        val shoalEntries = ShoalSpecies.entries
        val nextShoalIdx = (activeShoalSpecies.ordinal + 1 + r.nextInt(shoalEntries.size - 1)) % shoalEntries.size
        activeShoalSpecies = shoalEntries[nextShoalIdx]
        val pairEntries = PairSpecies.entries
        activePairSpecies = pairEntries[(activePairSpecies.ordinal + 1) % pairEntries.size]
        val cleanerEntries = CleanerStarSpecies.entries
        activeCleanerStar = cleanerEntries[(activeCleanerStar.ordinal + 1) % cleanerEntries.size]
        val shrimpEntries = ShrimpMorph.entries
        activeShrimpMorph = shrimpEntries[(activeShrimpMorph.ordinal + 1) % shrimpEntries.size]
        morphVersion++
    }

    fun onTouch(screenX: Float, screenY: Float) {
        if (!initialized) return

        // 1. Tap overhead LED lamp bar -> warm light shimmer pulse
        val lampLeft = (lastWidth - lampW) * 0.5f
        if (screenX in (lampLeft - 24f)..(lampLeft + lampW + 24f) &&
            screenY in (lampY - 34f)..(lampY + 42f)
        ) {
            lampPulseTimer = 1.8f
            return
        }

        // 2. Tap top glass rim -> summon or shoo cat
        if (screenX in tankX..(tankX + tankW) && screenY in (tankY - 76f)..(tankY + 26f)) {
            if (catState != CatState.HIDDEN && catState != CatState.LEAVING) {
                catEarTwitch = 1.0f
                catState = CatState.LEAVING
                catTimer = 0.25f
                catPawDip = 0f
            } else if (catState == CatState.HIDDEN) {
                summonCatVisitNow()
            }
            return
        }

        // 3. Tap inside tank
        if (screenX in tankX..(tankX + tankW) && screenY in tankY..(tankY + tankH)) {
            val waterSpan = (sandY - waterY).coerceAtLeast(60f)
            val sx = tankX + snail.normX * tankW
            val sy = if (snail.plane == SurfacePlane.FRONT_GLASS || snail.plane == SurfacePlane.BACK_GLASS) {
                waterY + snail.normY * waterSpan
            } else {
                sandY + tankH * 0.022f
            }
            if (hypot(screenX - sx, screenY - sy) < tankW * 0.075f) {
                snail.retractTimer = 3.2f
                return
            }

            // Tap a front-glass Otocinclus -> nimble dart away to another pane!
            for (o in otos) {
                val ox = tankX + o.normX * tankW
                val oy = waterY + o.normY * waterSpan
                if (o.plane != SurfacePlane.TRANSIT && hypot(screenX - ox, screenY - oy) < tankW * 0.07f) {
                    startOtoTransit(o)
                    return
                }
            }

            // Tap directly on a Betta -> curved 3D escape into plant shelter!
            for (b in bettas) {
                if (hypot(screenX - b.nx[0], screenY - b.ny[0]) < tankW * 0.085f) {
                    b.state = BettaState.ESCAPE
                    b.stateTimer = 1.6f
                    b.flare = 0.80f
                    b.targetX = if (b.nx[0] < tankX + tankW * 0.5f) 0.86f else 0.14f
                    b.targetY = 0.42f + rand.nextFloat() * 0.34f
                    b.targetZ = 0.80f
                    spawnBubble(b.nx[0], b.ny[0] - 4f, 1)
                    injectRipple(screenX, 14f)
                    return
                }
            }

            dropFood(screenX, screenY, isWafer = false)
        }
    }

    fun onLongPress(screenX: Float, screenY: Float) {
        if (!initialized) return
        val px = screenX.coerceIn(tankX + tankW * 0.12f, tankX + tankW * 0.88f)
        val py = screenY.coerceIn(waterY + 8f, sandY - 12f)
        dropFood(px, py, isWafer = true)
    }

    fun onDrag(screenX: Float, screenY: Float, deltaX: Float) {
        if (!initialized) return
        if (screenX in tankX..(tankX + tankW) && screenY in (tankY - 12f)..(tankY + tankH)) {
            injectRipple(screenX, (abs(deltaX) * 0.25f).coerceIn(5f, 16f))
            for (b in bettas) {
                val dx = b.nx[0] - screenX
                val dy = b.ny[0] - screenY
                val d = hypot(dx, dy)
                if (d < tankW * 0.16f && d > 1f) {
                    b.vx += (dx / d) * 32f
                    b.vy += (dy / d) * 24f
                }
            }
        }
    }

    private fun dropFood(screenX: Float, screenY: Float, isWafer: Boolean) {
        val p = pellets[nextPelletIdx]
        p.x = screenX.coerceIn(tankX + tankW * 0.08f, tankX + tankW * 0.92f)
        p.y = screenY.coerceIn(waterY + 6f, sandY - 10f)
        p.z = 0.20f + rand.nextFloat() * 0.40f
        p.isWafer = isWafer
        p.restTimer = 0f
        p.active = true
        nextPelletIdx = (nextPelletIdx + 1) % pellets.size
        injectRipple(p.x, if (isWafer) 24f else 15f)
    }

    private fun injectRipple(worldX: Float, strength: Float) {
        val idx = (((worldX - tankX) / tankW.coerceAtLeast(1f)) * (waveN - 1)).roundToInt()
        for (k in -3..3) {
            val i = idx + k
            if (i in 1 until (waveN - 1)) {
                waveV[i] += strength * exp(-(k * k) * 0.35f)
            }
        }
    }

    private fun spawnBubble(x: Float, y: Float, kind: Int) {
        for (i in 14 until bubbles.size) {
            val b = bubbles[i]
            if (!b.active) {
                b.x = x
                b.y = y
                b.r = if (kind == 2) (tankW * 0.0030f).coerceIn(1.2f, 2.5f) else (tankW * 0.0046f).coerceIn(1.6f, 3.5f)
                b.vy = (tankH * if (kind == 2) 0.052f else 0.092f) * (0.85f + rand.nextFloat() * 0.3f)
                b.phase = rand.nextFloat() * 6.28f
                b.kind = kind
                b.active = true
                return
            }
        }
    }

    private fun spawnSandPuff(x: Float, y: Float) {
        val sp = sandPuffs[nextPuffIdx]
        sp.x = x
        sp.y = y
        sp.vx = (rand.nextFloat() - 0.5f) * tankW * 0.035f
        sp.vy = -(tankH * (0.024f + rand.nextFloat() * 0.024f))
        sp.age = 0f
        sp.maxAge = 0.9f + rand.nextFloat() * 0.5f
        sp.active = true
        nextPuffIdx = (nextPuffIdx + 1) % sandPuffs.size
    }

    /** Unified 3D Depth Perspective Scale: 1.24x right on front glass -> 0.58x against back glass! */
    internal fun perspScale(z: Float): Float = if (isBakingAtlas) 1f else (1.24f - z.coerceIn(0f, 1f) * 0.66f).coerceIn(0.56f, 1.26f)

    /** Unified Beer-Lambert water depth haze: 0% on front glass -> ~44% on back glass! */
    internal fun depthFog(z: Float): Float = if (isBakingAtlas || aqPal.isAmoled) 0f else (z.coerceIn(0f, 1f) * 0.45f).coerceIn(0f, 0.48f)

    // =========================================================================
    // MAIN UPDATE & UNIFIED 3D DEPTH-SORTED RENDER PIPELINE
    // =========================================================================

    fun updateAndRender(
        canvas: Canvas,
        dt: Float,
        config: WallpaperConfig,
        snapshot: TimeOfDayPalette.TimeSnapshot,
        parallaxX: Float,
        parallaxY: Float,
        isBatterySaver: Boolean,
        isWallpaperMode: Boolean,
        isCharging: Boolean
    ) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        simTime += clampedDt
        if (simTime >= 86400f) simTime -= 86400f

        val w = canvas.width.toFloat().coerceAtLeast(240f)
        val h = canvas.height.toFloat().coerceAtLeast(320f)
        updateGeometry(w, h, config.waterlinePercent, isWallpaperMode, parallaxX, parallaxY)
        if (!initialized) {
            initializeEntities()
            initialized = true
        }

        val activeBettaCount = if (config.heroFishCount <= 4) 2 else 3
        resolveAquariumPalette(config, snapshot)
        invalidateStaticLayersIfNeeded(w.roundToInt(), h.roundToInt(), config.waterClarity)

        // 1. Physics Update
        updateSimulation(clampedDt, activeBettaCount, config.enableBottomFeeders, config.enableCatVisitor, isBatterySaver)

        // 2. Single-Blit Pre-Baked Static Backdrop (Room + Halo + Shelf + Lamp + Water + Sunbeams + Background Flora + Depth Vignette + Substrate + ADA Hardware!)
        drawBakedBackdropAndDynamicLamp(
            canvas, w.roundToInt(), h.roundToInt(),
            config.waterClarity, isBatterySaver, config.enableBatteryLantern, isCharging
        )
        if (catState != CatState.HIDDEN) {
            canvas.save()
            canvas.clipRect(0f, 0f, w, tankY + 2f)
            drawCatBehindGlass(canvas)
            canvas.restore()
        }

        // 3. Aquarium Interior (Clipped cleanly to Glass Walls!)
        canvas.save()
        canvas.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)

        // 3A. Dynamic Floating Motes & Underside Meniscus Reflections
        drawWaterMotesOnly(canvas, isBatterySaver)
        drawUndersideMeniscusReflections(canvas, activeBettaCount)

        // 3B. Dancing Sand Caustics + Fish Cast Sand Shadows (Substrate itself is baked into fullBackdropBitmap!)
        drawSandCausticsOnly(canvas, isBatterySaver)
        drawCreatureSandShadows(canvas, activeBettaCount, config.enableBottomFeeders)

        // 3C. Unified Painter's Algorithm Z-Sorted Layer (Back Glass -> Deep Fish -> Hardscape/Wood -> Mid Fish -> Foreground Plants -> Front Glass!)
        var qCount = 0
        fun enqueue(kind: Int, idx: Int, z: Float) {
            if (qCount < maxEntities) {
                drawKind[qCount] = kind
                drawIdx[qCount] = idx
                drawZ[qCount] = z
                qCount++
            }
        }
        // Enqueue Midground Spiderwood + Java Fern + Anubias Hardscape Island at z = 0.54
        enqueue(6, 0, 0.54f)
        // Enqueue Foreground Stones, Cryptocoryne, Catappa Leaves & Hairgrass at z = 0.25
        enqueue(7, 0, 0.25f)
        // Enqueue Foreground Framing Vallisneria at z = 0.11 (Bettas hide right behind these!)
        enqueue(8, 0, 0.11f)

        // Enqueue Active Bettas & Unique Community Species using flicker-proof, overlap-locked sortZ!
        for (i in 0 until activeBettaCount) enqueue(0, i, bettas[i].sortZ)
        for (i in rasboras.indices) enqueue(9, i, rasboras[i].sortZ)
        for (i in glassCats.indices) enqueue(10, i, glassCats[i].sortZ)
        enqueue(11, 0, kuhli.sortZ)

        // Enqueue Tank Cleaners & Critters (so front-glass Oto/Pleco/Snail draw OVER everything,
        // and back-glass Oto/Pleco/Snail draw BEHIND hardscape & Bettas!)
        if (config.enableBottomFeeders) {
            for (i in otos.indices) enqueue(1, i, otos[i].zDepth)
            enqueue(2, 0, pleco.zDepth)
            for (i in corys.indices) enqueue(3, i, corys[i].sortZ)
            for (i in shrimps.indices) enqueue(4, i, shrimps[i].zDepth)
            enqueue(5, 0, snail.zDepth)
        }

        // Insertion sort descending by Z (back = 1.0 -> front = 0.0, zero allocations!)
        for (i in 1 until qCount) {
            val kK = drawKind[i]; val kI = drawIdx[i]; val kZ = drawZ[i]
            var j = i - 1
            while (j >= 0 && drawZ[j] < kZ) {
                drawKind[j + 1] = drawKind[j]; drawIdx[j + 1] = drawIdx[j]; drawZ[j + 1] = drawZ[j]
                j--
            }
            drawKind[j + 1] = kK; drawIdx[j + 1] = kI; drawZ[j + 1] = kZ
        }

        for (q in 0 until qCount) {
            when (drawKind[q]) {
                0 -> drawArticulatedBetta(canvas, bettas[drawIdx[q]], isBatterySaver)
                1 -> drawOtocinclus(canvas, otos[drawIdx[q]])
                2 -> drawBristlenosePleco(canvas)
                3 -> drawCorydoras(canvas, corys[drawIdx[q]])
                4 -> drawCherryShrimp(canvas, shrimps[drawIdx[q]])
                5 -> drawMysterySnail(canvas)
                6 -> drawMidgroundHardscape(canvas, isBatterySaver)
                7 -> drawForegroundBotanicals(canvas)
                8 -> drawForegroundFramingPlants(canvas)
                9 -> drawHarlequinRasbora(canvas, rasboras[drawIdx[q]])
                10 -> drawGlassCatfish(canvas, glassCats[drawIdx[q]])
                11 -> drawKuhliLoach(canvas)
            }
        }

        // 3D. Floating Frogbit/Salvinia Canopy, Bubble Nest, Diffuser Bubbles & Meniscus
        drawSandPuffs(canvas)
        drawFloatingCanopyAndBubbleNest(canvas)
        drawBubblesAndPellets(canvas)
        drawMeniscusHighlight(canvas)

        canvas.restore()

        // 4. Low-Iron Rimless Glass Frame, Diagonal Specular Glint, Swishing Cat Tail & Dipping/Patting Paw
        drawGlassFrame(canvas)
        drawCatTailPeek(canvas)
        drawCatPawOverlay(canvas)
    }

    private fun updateGeometry(
        w: Float,
        h: Float,
        waterlinePct: Int,
        isWallpaperMode: Boolean,
        parallaxX: Float,
        parallaxY: Float
    ) {
        val prevTankX = tankX; val prevTankY = tankY; val prevTankW = tankW; val prevTankH = tankH

        val marginX = (w * 0.044f).coerceIn(10f, 36f)
        liveParallaxX = parallaxX

        val topFrac = if (isWallpaperMode) {
            (waterlinePct / 100f).coerceIn(0.32f, 0.50f) + 0.03f
        } else {
            0.26f
        }
        val shelfReserve = h * (if (isWallpaperMode) 0.075f else 0.052f)

        tankW = (w - marginX * 2f).coerceAtLeast(180f)
        tankX = marginX
        tankY = (h * topFrac).coerceIn(h * 0.21f, h * 0.54f)
        tankH = (h - tankY - shelfReserve).coerceIn(h * 0.36f, h * 0.68f)
        waterY = tankY + tankH * 0.070f
        sandY = tankY + tankH * 0.895f
        lampW = tankW * 0.76f
        lampY = (tankY - tankH * (if (isWallpaperMode) 0.26f else 0.20f)).coerceAtLeast(h * 0.055f)

        if (initialized && (abs(prevTankW - tankW) > 2f || abs(prevTankH - tankH) > 2f || abs(prevTankY - tankY) > 2f)) {
            val invPrevW = 1f / prevTankW.coerceAtLeast(1f)
            val invPrevH = 1f / prevTankH.coerceAtLeast(1f)
            for (b in bettas) {
                for (i in 0 until SPINE_N) {
                    val u = ((b.nx[i] - prevTankX) * invPrevW).coerceIn(0.05f, 0.95f)
                    val v = ((b.ny[i] - prevTankY) * invPrevH).coerceIn(0.10f, 0.86f)
                    b.nx[i] = tankX + u * tankW
                    b.ny[i] = tankY + v * tankH
                }
            }
            for (r in rasboras) {
                val u = ((r.x - prevTankX) * invPrevW).coerceIn(0.08f, 0.92f)
                val v = ((r.y - prevTankY) * invPrevH).coerceIn(0.12f, 0.80f)
                r.x = tankX + u * tankW
                r.y = tankY + v * tankH
            }
            for (i in 0 until KUHLI_N) {
                val u = ((kuhli.kx[i] - prevTankX) * invPrevW).coerceIn(0.08f, 0.92f)
                val v = ((kuhli.ky[i] - prevTankY) * invPrevH).coerceIn(0.60f, 0.96f)
                kuhli.kx[i] = tankX + u * tankW
                kuhli.ky[i] = tankY + v * tankH
            }
        }
        lastWidth = w
        lastHeight = h
    }

    private fun initializeEntities() {
        val initPositions = arrayOf(
            floatArrayOf(0.32f, 0.34f, 0.24f, 0.2f),
            floatArrayOf(0.66f, 0.48f, 0.54f, 2.8f),
            floatArrayOf(0.48f, 0.64f, 0.72f, -0.7f)
        )
        val segLen = bettaSegLen()
        for (idx in bettas.indices) {
            val b = bettas[idx]
            val p = initPositions[idx]
            val hx = tankX + p[0] * tankW
            val hy = waterY + p[1] * (sandY - waterY)
            val hz = p[2]
            val yaw = p[3]
            for (i in 0 until SPINE_N) {
                b.nx[i] = hx - cos(yaw) * i * segLen
                b.ny[i] = hy
                b.nz[i] = (hz - sin(yaw) * i * 0.012f).coerceIn(0.12f, 0.88f)
            }
            b.vx = cos(yaw) * (tankW * 0.042f)
            b.vy = 0f
            b.vz = sin(yaw) * 0.025f
            b.zDepth = hz
            b.sortZ = hz
            b.swimPhase = idx * 2.1f
            b.pecPhase = idx * 1.4f
            b.breathTimer = 14f + idx * 9f
            b.chaseCooldown = 7f + idx * 6f
            b.targetX = p[0]; b.targetY = p[1]; b.targetZ = hz
        }

        // Initialize 5 Schooling Harlequin Rasboras in mid-upper water
        val waterSpan = (sandY - waterY).coerceAtLeast(80f)
        for (i in rasboras.indices) {
            val r = rasboras[i]
            r.x = tankX + tankW * (0.28f + (i % 3) * 0.065f + (rand.nextFloat() - 0.5f) * 0.02f)
            r.y = waterY + waterSpan * (0.26f + (i / 3) * 0.085f + (rand.nextFloat() - 0.5f) * 0.03f)
            r.z = (0.26f + i * 0.09f).coerceIn(0.20f, 0.72f)
            r.sortZ = r.z
            r.vx = tankW * 0.065f
            r.vy = 0f
            r.vz = 0f
            r.phase = i * 1.3f
            r.dartTimer = 0f
        }

        // Initialize 10-joint Articulated Banded Kuhli Loach weaving along the sand bed
        val kSeg = (tankW * 0.0115f).coerceIn(3.5f, 10f)
        val kStartX = tankX + tankW * 0.44f
        val kStartY = sandFloorYAtZ(0.42f) - tankH * 0.012f
        for (i in 0 until KUHLI_N) {
            kuhli.kx[i] = kStartX - i * kSeg
            kuhli.ky[i] = kStartY + sin(i * 0.65f) * (kSeg * 0.35f)
            kuhli.kz[i] = 0.42f
        }
        kuhli.vx = tankW * 0.055f
        kuhli.vy = 0f
        kuhli.vz = 0f
        kuhli.zDepth = 0.42f
        kuhli.sortZ = 0.42f

        // Diffuser micro-bubbles (slots 0..13)
        for (i in 0 until 14) {
            val b = bubbles[i]
            b.x = tankX + tankW * 0.125f + (rand.nextFloat() - 0.5f) * (tankW * 0.014f)
            b.y = waterY + rand.nextFloat() * (sandY - waterY - tankH * 0.06f)
            b.r = (tankW * (0.0026f + rand.nextFloat() * 0.0034f)).coerceIn(1.2f, 3.2f)
            b.vy = tankH * (0.058f + rand.nextFloat() * 0.036f)
            b.phase = rand.nextFloat() * 6.28f
            b.kind = 0
            b.active = true
        }
        for (m in motes) {
            m.nx = 0.06f + rand.nextFloat() * 0.88f
            m.ny = 0.12f + rand.nextFloat() * 0.72f
            m.r = 1.0f + rand.nextFloat() * 1.4f
            m.phase = rand.nextFloat() * 6.28f
            m.drift = (rand.nextFloat() - 0.5f) * 0.012f
        }
    }

    private fun bettaSegLen(): Float = (tankW * 0.0072f).coerceIn(2.5f, 8.0f)

    // =========================================================================
    // SPIDERWOOD & HARDSCAPE GEOMETRY CURVES (Golden-Ratio Amano Slope!)
    // =========================================================================

    private fun evalWoodMainX(t: Float): Float {
        val x0 = tankX + tankW * 0.78f; val cx = tankX + tankW * 0.56f; val x1 = tankX + tankW * 0.28f
        val u = 1f - t
        return u * u * x0 + 2f * u * t * cx + t * t * x1
    }

    private fun evalWoodMainY(t: Float): Float {
        val y0 = sandY - tankH * 0.02f; val cy = sandY - tankH * 0.25f; val y1 = sandY - tankH * 0.44f
        val u = 1f - t
        return u * u * y0 + 2f * u * t * cy + t * t * y1
    }

    private fun evalWoodMainAng(t: Float): Float {
        val x0 = tankX + tankW * 0.78f; val cx = tankX + tankW * 0.56f; val x1 = tankX + tankW * 0.28f
        val y0 = sandY - tankH * 0.02f; val cy = sandY - tankH * 0.25f; val y1 = sandY - tankH * 0.44f
        val u = 1f - t
        return atan2(2f * u * (cy - y0) + 2f * t * (y1 - cy), 2f * u * (cx - x0) + 2f * t * (x1 - cx))
    }

    private fun evalWoodUpperX(t: Float): Float {
        val x0 = tankX + tankW * 0.72f; val cx = tankX + tankW * 0.65f; val x1 = tankX + tankW * 0.50f
        val u = 1f - t
        return u * u * x0 + 2f * u * t * cx + t * t * x1
    }

    private fun evalWoodUpperY(t: Float): Float {
        val y0 = sandY - tankH * 0.08f; val cy = sandY - tankH * 0.34f; val y1 = sandY - tankH * 0.57f
        val u = 1f - t
        return u * u * y0 + 2f * u * t * cy + t * t * y1
    }

    private fun evalWoodUpperAng(t: Float): Float {
        val x0 = tankX + tankW * 0.72f; val cx = tankX + tankW * 0.65f; val x1 = tankX + tankW * 0.50f
        val y0 = sandY - tankH * 0.08f; val cy = sandY - tankH * 0.34f; val y1 = sandY - tankH * 0.57f
        val u = 1f - t
        return atan2(2f * u * (cy - y0) + 2f * t * (y1 - cy), 2f * u * (cx - x0) + 2f * t * (x1 - cx))
    }

    private fun evalWoodRootX(t: Float): Float {
        val x0 = tankX + tankW * 0.68f; val cx = tankX + tankW * 0.50f; val x1 = tankX + tankW * 0.38f
        val u = 1f - t
        return u * u * x0 + 2f * u * t * cx + t * t * x1
    }

    private fun evalWoodRootY(t: Float): Float {
        val y0 = sandY - tankH * 0.10f; val cy = sandY - tankH * 0.12f; val y1 = sandY + tankH * 0.01f
        val u = 1f - t
        return u * u * y0 + 2f * u * t * cy + t * t * y1
    }

    private fun evalWoodRootAng(t: Float): Float {
        val x0 = tankX + tankW * 0.68f; val cx = tankX + tankW * 0.50f; val x1 = tankX + tankW * 0.38f
        val y0 = sandY - tankH * 0.10f; val cy = sandY - tankH * 0.12f; val y1 = sandY + tankH * 0.01f
        val u = 1f - t
        return atan2(2f * u * (cy - y0) + 2f * t * (y1 - cy), 2f * u * (cx - x0) + 2f * t * (x1 - cx))
    }

    private fun evalShrimpHomeX(kind: Int, t: Float): Float = when (kind) {
        0 -> evalWoodMainX(t)
        1 -> evalWoodUpperX(t)
        2 -> tankX + tankW * 0.24f // Foreground mossy stone (z=0.18)
        3 -> tankX + tankW * 0.58f // Midground stone moss (z=0.44)
        4 -> tankX + tankW * 0.84f // Background moss cushion (z=0.78)
        6 -> if (activeWaferPxX > 0f) activeWaferPxX + (t - 0.5f) * tankW * 0.045f else tankX + tankW * 0.38f
        else -> tankX + tankW * 0.38f // Fallen Catappa leaf (z=0.28)
    }

    private fun evalShrimpHomeY(kind: Int, t: Float): Float = when (kind) {
        0 -> evalWoodMainY(t) - tankH * 0.012f
        1 -> evalWoodUpperY(t) - tankH * 0.010f
        2 -> sandY - tankH * 0.036f
        3 -> sandY - tankH * 0.056f
        4 -> sandY - tankH * 0.095f
        6 -> if (activeWaferPxY > 0f) activeWaferPxY - tankH * 0.006f else sandY + tankH * 0.018f
        else -> sandY + tankH * 0.018f
    }

    private fun evalShrimpHomeZ(kind: Int): Float = when (kind) {
        0 -> 0.52f
        1 -> 0.56f
        2 -> 0.18f
        3 -> 0.44f
        4 -> 0.78f
        6 -> activeWaferZ
        else -> 0.28f
    }

    /** Returns true when a fish is gliding inside one of the open sunlit overhead LED light shafts! */
    internal fun isInLightShaft(worldX: Float): Boolean {
        if (isBakingAtlas || aqPal.isAmoled || tankW <= 1f) return false
        val u = (worldX - tankX) / tankW
        val leftEnd = floaterLiveFracs[2] + 0.024f
        val rightStart = floaterLiveFracs[3] - 0.024f
        val rightEnd = floaterLiveFracs[5] + 0.024f
        return u < (floaterLiveFracs[0] - 0.020f) || (u in leftEnd..rightStart) || u > rightEnd
    }

    /** Sand floor Y rises smoothly from front glass (z=0) toward back wall (z=1) for Amano depth! */
    private fun sandFloorYAtZ(z: Float): Float = sandY + tankH * 0.025f - z.coerceIn(0f, 1f) * (tankH * 0.095f)

    // =========================================================================
    // SIMULATION PHYSICS UPDATE
    // =========================================================================

    private fun updateSimulation(
        dt: Float,
        activeBettaCount: Int,
        enableCleaners: Boolean,
        enableCatVisitor: Boolean,
        isBatterySaver: Boolean
    ) {
        if (lampPulseTimer > 0f) lampPulseTimer = (lampPulseTimer - dt).coerceAtLeast(0f)
        if (catEarTwitch > 0f) catEarTwitch = (catEarTwitch - dt * 2.5f).coerceAtLeast(0f)
        if (snail.retractTimer > 0f) snail.retractTimer = (snail.retractTimer - dt).coerceAtLeast(0f)

        // Live gentle circular lily-pipe drift on the floating frogbit canopy (drives dappled light rays too!)
        for (i in floaterBaseFracs.indices) {
            floaterLiveFracs[i] = (floaterBaseFracs[i] + sin(simTime * 0.34f + i * 0.85f) * 0.015f).coerceIn(0.10f, 0.88f)
        }
        // Gradual natural popping of extra bubble-nest bubbles so Halfmoon Betta keeps refreshing it
        if (bubbleNestCount > 8) {
            bubbleNestDecayTimer -= dt
            if (bubbleNestDecayTimer <= 0f) {
                bubbleNestCount--
                bubbleNestDecayTimer = 26f + rand.nextFloat() * 18f
            }
        }

        // 1. 1D Spring-Wave Water Surface
        val damp = exp(-2.7f * dt)
        for (i in 1 until waveN - 1) {
            val force = 30f * (waveH[i - 1] + waveH[i + 1] - 2f * waveH[i]) - 9f * waveH[i]
            waveV[i] = (waveV[i] + force * dt) * damp
        }
        val maxWave = (tankH * 0.020f).coerceIn(5f, 14f)
        for (i in 1 until waveN - 1) {
            waveH[i] = (waveH[i] + waveV[i] * dt).coerceIn(-maxWave, maxWave)
        }

        // 2. Water Motes, Diffuser Micro-Bubbles & Daytime Oxygen Pearling
        val waterSpanY = (sandY - waterY).coerceAtLeast(80f)
        if (!isBatterySaver) {
            for (m in motes) {
                m.nx += (sin(simTime * 0.4f + m.phase) * 0.008f + m.drift) * dt
                m.ny += cos(simTime * 0.35f + m.phase) * 0.005f * dt
                if (m.nx < 0.04f) m.nx = 0.96f
                if (m.nx > 0.96f) m.nx = 0.04f
                if (m.ny < 0.10f) m.ny = 0.85f
                if (m.ny > 0.88f) m.ny = 0.14f
            }
            if (aqPal.isDaylight) {
                pearlingCooldown -= dt
                if (pearlingCooldown <= 0f) {
                    pearlingCooldown = 1.4f + rand.nextFloat() * 1.9f
                    val px = tankX + tankW * (if (rand.nextBoolean()) 0.64f else 0.82f) + (rand.nextFloat() - 0.5f) * tankW * 0.08f
                    val py = sandY - tankH * (0.24f + rand.nextFloat() * 0.14f)
                    spawnBubble(px, py, 2)
                }
            }
        }

        for (i in bubbles.indices) {
            val b = bubbles[i]
            if (!b.active) continue
            b.y -= b.vy * dt
            // True circular ADA lily-pipe flow: fine CO2 mist from corner diffuser sweeps rightward across upper water!
            val heightFrac = ((sandY - b.y) / waterSpanY).coerceIn(0f, 1f)
            val lilyCurrentX = if (b.kind == 0) {
                val upperBand = ((heightFrac - 0.35f) / 0.65f).coerceIn(0f, 1f)
                upperBand * upperBand * (tankW * 0.095f) * (1f - ((b.x - tankX) / tankW).coerceIn(0f, 0.85f))
            } else 0f
            b.x += (sin(simTime * 2.9f + b.phase) * (tankW * 0.015f) + lilyCurrentX) * dt
            if (b.y <= waterY + 2f || b.x >= tankX + tankW * 0.94f) {
                if (b.kind == 0) {
                    b.x = tankX + tankW * 0.125f + (rand.nextFloat() - 0.5f) * (tankW * 0.014f)
                    b.y = sandY - tankH * 0.056f
                } else {
                    b.active = false
                }
            }
        }

        for (sp in sandPuffs) {
            if (!sp.active) continue
            sp.age += dt
            sp.x += sp.vx * dt
            sp.y += sp.vy * dt
            sp.vy += tankH * 0.032f * dt
            if (sp.age >= sp.maxAge) sp.active = false
        }

        for (p in pellets) {
            if (!p.active) continue
            val floorLim = sandFloorYAtZ(p.z) - tankH * 0.012f
            if (p.y < floorLim) {
                p.y = (p.y + tankH * (if (p.isWafer) 0.14f else 0.042f) * dt).coerceAtMost(floorLim)
                if (!p.isWafer) p.x += sin(simTime * 2.2f + p.z * 8f) * tankW * 0.008f * dt
            } else {
                p.restTimer += dt
                if (p.restTimer > (if (p.isWafer) 14f else 8f)) p.active = false
            }
        }

        // 3. Rare Cat Visitor State Machine (Water Paw-Dip OR Front-Glass Curiosity Paw-Pat + Blink + Head Tilt!)
        val rimX = if (catSide > 0f) tankX + tankW * 0.76f else tankX + tankW * 0.24f
        val pawDipX = rimX - catSide * (tankW * 0.048f)
        if (!enableCatVisitor && catState != CatState.HIDDEN && catState != CatState.LEAVING) {
            catState = CatState.LEAVING
            catTimer = 0.1f
            catPawDip = 0f
        }
        if (catState != CatState.HIDDEN) {
            if (catBlinkDur > 0f) {
                catBlinkDur = (catBlinkDur - dt).coerceAtLeast(0f)
            } else {
                catBlinkTimer -= dt
                if (catBlinkTimer <= 0f) {
                    catBlinkDur = 0.16f
                    catBlinkTimer = 2.4f + rand.nextFloat() * 2.6f
                }
            }
        }
        when (catState) {
            CatState.HIDDEN -> {
                catRise = 0f; catPawDip = 0f; catHeadTiltDeg = 0f
                if (enableCatVisitor) {
                    catTimer -= dt
                    if (catTimer <= 0f) startCatVisit(allowCalmWatch = true)
                }
            }
            CatState.PEEKING -> {
                catRise = (catRise + dt * 0.72f).coerceAtMost(1f)
                if (catRise >= 1f) {
                    catState = CatState.STALKING
                    catTimer = if (catCalmWatchOnly) (3.6f + rand.nextFloat() * 1.6f) else (1.6f + rand.nextFloat() * 0.8f)
                }
            }
            CatState.STALKING -> {
                catTimer -= dt
                val tb = bettas[catTargetBetta.coerceIn(0, activeBettaCount - 1)]
                val targetLookX = ((tb.nx[0] - rimX) / (tankW * 0.45f)).coerceIn(-1f, 1f)
                val targetLookY = ((tb.ny[0] - waterY) / (waterSpanY * 0.8f)).coerceIn(-0.2f, 1f)
                catEyeLookX += (targetLookX - catEyeLookX) * (dt * 4.2f).coerceAtMost(1f)
                catEyeLookY += (targetLookY - catEyeLookY) * (dt * 4.2f).coerceAtMost(1f)
                val desiredTilt = (targetLookX * -8.5f * catSide).coerceIn(-10f, 10f)
                catHeadTiltDeg += (desiredTilt - catHeadTiltDeg) * (dt * 3.2f).coerceAtMost(1f)
                catGlassPatYFrac = ((tb.ny[0] - waterY) / waterSpanY).coerceIn(0.10f, 0.35f)
                if (rand.nextFloat() < dt * 0.55f) catEarTwitch = 0.7f
                if (catTimer <= 0f) {
                    if (catCalmWatchOnly) {
                        catState = CatState.LEAVING
                        catTimer = 0.7f
                    } else {
                        catState = CatState.DIPPING
                        catSplashFired = false
                    }
                }
            }
            CatState.DIPPING -> {
                catPawDip = (catPawDip + dt * 2.65f).coerceAtMost(1f)
                if (catPawDip >= 0.82f && !catSplashFired) {
                    catSplashFired = true
                    if (!catActionIsGlassPat) {
                        injectRipple(pawDipX, 30f)
                        spawnBubble(pawDipX - tankW * 0.012f, waterY + tankH * 0.028f, 1)
                        spawnBubble(pawDipX + tankW * 0.014f, waterY + tankH * 0.036f, 1)
                    } else {
                        injectRipple(pawDipX, 8f) // tiny glass vibration ripple!
                    }
                    val patY = if (catActionIsGlassPat) (waterY + tankH * 0.09f) else waterY
                    for (i in 0 until activeBettaCount) {
                        val b = bettas[i]
                        if (hypot(b.nx[0] - pawDipX, b.ny[0] - patY) < tankW * 0.64f) {
                            b.state = BettaState.ESCAPE
                            b.stateTimer = 2.0f + rand.nextFloat() * 0.7f
                            b.flare = 0.95f
                            b.targetX = if (catSide > 0f) (0.10f + rand.nextFloat() * 0.16f) else (0.74f + rand.nextFloat() * 0.16f)
                            b.targetY = 0.44f + rand.nextFloat() * 0.34f
                            b.targetZ = 0.80f + rand.nextFloat() * 0.10f
                        }
                    }
                    // Synchronized Rasbora school dart away from the cat's paw + Glass Catfish duck into cover!
                    rasboraGoalX = if (catSide > 0f) 0.18f else 0.82f
                    rasboraGoalY = 0.54f
                    rasboraGoalZ = 0.72f
                    rasboraGoalTimer = 3.2f
                    for (r in rasboras) {
                        r.dartTimer = 1.6f
                        r.vx += (if (catSide > 0f) -tankW else tankW) * 0.22f
                        r.vy += tankH * 0.08f
                    }
                    for (g in glassCats) g.spookOffset = 1.0f
                }
                if (catPawDip >= 1f) { catState = CatState.RETRACT; catTimer = if (catActionIsGlassPat) 0.95f else 0.65f }
            }
            CatState.RETRACT -> {
                catTimer -= dt
                if (catTimer <= 0f) {
                    catPawDip = (catPawDip - dt * 2.1f).coerceAtLeast(0f)
                    if (catPawDip <= 0f) {
                        catSwipesLeft--
                        if (catSwipesLeft > 0) {
                            catActionIsGlassPat = !catActionIsGlassPat // Alternate behavior on 2nd swipe!
                            catState = CatState.STALKING; catTimer = 1.8f
                        } else {
                            catState = CatState.LEAVING; catTimer = 0.9f
                        }
                    }
                }
            }
            CatState.LEAVING -> {
                catTimer -= dt
                catHeadTiltDeg *= exp(-3f * dt)
                if (catTimer <= 0f) {
                    catRise = (catRise - dt * 0.62f).coerceAtLeast(0f)
                    if (catRise <= 0f) { catState = CatState.HIDDEN; catTimer = 60f + rand.nextFloat() * 52f }
                }
            }
        }

        // 4. Update Betta Trio (True 3D Articulated Spine + Variety-Specific Speed & Behavior!)
        val zScalePx = tankW * 0.58f
        val segLen = bettaSegLen()
        val nightCalm = if (aqPal.isNight) 0.72f else 1.0f

        for (idx in 0 until activeBettaCount) {
            val b = bettas[idx]
            val hx = b.nx[0]; val hy = b.ny[0]; val hz = b.nz[0]
            b.flare = (b.flare - dt * 0.48f).coerceAtLeast(0f)
            b.breathTimer -= dt
            if (b.hideCooldown > 0f) b.hideCooldown -= dt
            if (b.chaseCooldown > 0f) b.chaseCooldown -= dt

            // Variety-authentic swim agility (Plakat is swift & agile; Halfmoon/Dumbo are serene & deliberate!)
            val varietySpdMult = when (b.variety) {
                BettaVariety.PLAKAT -> 1.24f
                BettaVariety.CROWNTAIL -> 1.06f
                BettaVariety.DUMBO_VEIL -> 0.88f
                BettaVariety.HALFMOON -> 0.92f
            }

            var foodPellet: TankPellet? = null
            if (b.state != BettaState.ESCAPE && b.state != BettaState.CHASE) {
                var bestD = tankW * 0.54f
                for (p in pellets) {
                    if (!p.active || p.isWafer) continue
                    val d = hypot(p.x - hx, p.y - hy)
                    if (d < bestD) { bestD = d; foodPellet = p }
                }
            }

            if (foodPellet != null) {
                b.targetX = ((foodPellet.x - tankX) / tankW).coerceIn(0.08f, 0.92f)
                b.targetY = ((foodPellet.y - waterY) / waterSpanY).coerceIn(0.04f, 0.90f)
                b.targetZ = foodPellet.z
                if (hypot(foodPellet.x - hx, foodPellet.y - hy) < tankW * 0.038f) {
                    foodPellet.active = false
                    spawnBubble(hx, hy - 4f, 1)
                    b.state = BettaState.HOVER; b.stateTimer = 1.8f
                }
            } else {
                when (b.state) {
                    BettaState.ESCAPE -> {
                        b.stateTimer -= dt
                        if (b.stateTimer <= 0f) {
                            b.state = BettaState.HIDE
                            b.stateTimer = 3.2f + rand.nextFloat() * 3.0f
                        }
                    }
                    BettaState.CHASE -> {
                        // Territorial Betta flaring gill-beard & chasing an intruder out of its turf!
                        b.stateTimer -= dt
                        b.flare = (b.flare + dt * 2.4f).coerceAtMost(1f)
                        var targetDistPx = 0f
                        when (b.chaseTargetKind) {
                            0 -> {
                                val tIdx = b.chaseTargetIdx.coerceIn(0, activeBettaCount - 1)
                                if (tIdx == idx) {
                                    b.stateTimer = 0f
                                } else {
                                    val o = bettas[tIdx]
                                    b.targetX = ((o.nx[0] - tankX) / tankW).coerceIn(0.08f, 0.92f)
                                    b.targetY = ((o.ny[0] - waterY) / waterSpanY).coerceIn(0.08f, 0.88f)
                                    b.targetZ = o.nz[0]
                                    targetDistPx = hypot(o.nx[0] - hx, o.ny[0] - hy)
                                    if (targetDistPx < tankW * 0.23f && o.state != BettaState.ESCAPE) {
                                        o.state = BettaState.ESCAPE
                                        o.stateTimer = 1.45f + rand.nextFloat() * 0.55f
                                        o.flare = 0.85f
                                        val fleeDir = if (o.nx[0] >= hx) 1f else -1f
                                        o.targetX = ((o.nx[0] - tankX) / tankW + fleeDir * 0.36f).coerceIn(0.09f, 0.91f)
                                        o.targetY = (0.28f + rand.nextFloat() * 0.46f)
                                        o.targetZ = (0.22f + rand.nextFloat() * 0.62f)
                                    }
                                    if (targetDistPx > tankW * 0.44f && b.stateTimer < 1.1f) b.stateTimer = 0f
                                }
                            }
                            1 -> {
                                val r = rasboras[b.chaseTargetIdx.coerceIn(0, rasboras.size - 1)]
                                b.targetX = ((r.x - tankX) / tankW).coerceIn(0.08f, 0.92f)
                                b.targetY = ((r.y - waterY) / waterSpanY).coerceIn(0.08f, 0.82f)
                                b.targetZ = r.z
                                targetDistPx = hypot(r.x - hx, r.y - hy)
                                if (targetDistPx < tankW * 0.22f) {
                                    val fleeDir = if (r.x >= hx) 1f else -1f
                                    rasboraGoalX = ((r.x - tankX) / tankW + fleeDir * 0.42f).coerceIn(0.12f, 0.88f)
                                    rasboraGoalY = (0.18f + rand.nextFloat() * 0.44f)
                                    rasboraGoalTimer = 2.8f
                                    for (rs in rasboras) {
                                        rs.dartTimer = 1.4f
                                        rs.vx += fleeDir * tankW * 0.16f
                                        rs.vy += (rand.nextFloat() - 0.5f) * tankH * 0.08f
                                    }
                                    if (b.stateTimer < 0.8f) b.stateTimer = 0f
                                }
                            }
                            else -> {
                                val g = glassCats[b.chaseTargetIdx.coerceIn(0, glassCats.size - 1)]
                                val gx = tankX + g.normX * tankW
                                val gy = waterY + g.normY * waterSpanY
                                b.targetX = g.normX
                                b.targetY = g.normY
                                b.targetZ = g.zDepth
                                targetDistPx = hypot(gx - hx, gy - hy)
                                if (targetDistPx < tankW * 0.20f) {
                                    g.spookOffset = 1.0f
                                    b.stateTimer = (b.stateTimer - dt * 2.5f).coerceAtLeast(0f)
                                }
                            }
                        }
                        if (b.stateTimer <= 0f) {
                            // Proud victorious hover with fading gill-beard flare after driving intruder away!
                            b.state = BettaState.HOVER
                            b.stateTimer = 1.6f + rand.nextFloat() * 1.2f
                            b.chaseCooldown = 13f + rand.nextFloat() * 15f
                        }
                    }
                    BettaState.BREATH -> {
                        b.targetY = 0.025f
                        if (hy <= waterY + tankH * 0.034f) {
                            injectRipple(hx, 11f)
                            spawnBubble(hx - tankW * 0.008f, waterY + tankH * 0.022f, 1)
                            spawnBubble(hx + tankW * 0.008f, waterY + tankH * 0.030f, 1)
                            // Halfmoon Betta blows fresh shimmering bubbles into its floating bubble nest!
                            if (idx == 0 && hx > tankX + tankW * 0.50f) {
                                bubbleNestCount = (bubbleNestCount + 2).coerceAtMost(16)
                                bubbleNestDecayTimer = 30f
                            }
                            b.breathTimer = 24f + rand.nextFloat() * 18f
                            b.state = BettaState.CRUISE; b.stateTimer = 3.2f
                            b.targetX = 0.16f + rand.nextFloat() * 0.68f
                            b.targetY = 0.26f + rand.nextFloat() * 0.48f
                            b.targetZ = 0.14f + rand.nextFloat() * 0.70f
                        }
                    }
                    else -> {
                        b.stateTimer -= dt
                        if (b.breathTimer <= 0f && catState == CatState.HIDDEN) {
                            b.state = BettaState.BREATH
                            b.targetX = (((hx - tankX) / tankW) + (rand.nextFloat() - 0.5f) * 0.18f).coerceIn(0.18f, 0.82f)
                            b.targetY = 0.022f
                            b.targetZ = 0.22f + rand.nextFloat() * 0.38f
                        } else if (b.stateTimer <= 0f) {
                            val roll = rand.nextFloat()
                            when {
                                // Territorial burst: randomly flare & chase a Rasbora, another Betta, or Glass Catfish!
                                roll < (if (aqPal.isNight) 0.08f else 0.18f) && b.chaseCooldown <= 0f && catState == CatState.HIDDEN -> {
                                    b.state = BettaState.CHASE
                                    b.stateTimer = 1.65f + rand.nextFloat() * 0.85f
                                    b.flare = 1.0f
                                    val pick = rand.nextFloat()
                                    if (pick < 0.55f) {
                                        // Chase nearest Harlequin Rasbora!
                                        var bestR = 0; var bestD = Float.MAX_VALUE
                                        for (ri in rasboras.indices) {
                                            val d = hypot(rasboras[ri].x - hx, rasboras[ri].y - hy)
                                            if (d < bestD) { bestD = d; bestR = ri }
                                        }
                                        b.chaseTargetKind = 1; b.chaseTargetIdx = bestR
                                    } else if (pick < 0.85f && activeBettaCount > 1) {
                                        // Chase another Betta out of its territory!
                                        var otherIdx = (idx + 1) % activeBettaCount
                                        if (activeBettaCount > 2 && rand.nextBoolean()) otherIdx = (idx + 2) % activeBettaCount
                                        b.chaseTargetKind = 0; b.chaseTargetIdx = otherIdx
                                    } else {
                                        // Chase a hovering Glass Catfish!
                                        b.chaseTargetKind = 2; b.chaseTargetIdx = rand.nextInt(glassCats.size)
                                    }
                                }
                                // Hide behind foreground Vallisneria or tucked under spiderwood cave arch!
                                roll < (if (aqPal.isNight) 0.28f else 0.28f) && b.hideCooldown <= 0f -> {
                                    b.state = BettaState.HIDE
                                    b.stateTimer = 3.0f + rand.nextFloat() * 2.8f
                                    b.hideCooldown = 16f + rand.nextFloat() * 12f
                                    when (b.hideAnchorIdx) {
                                        0 -> { b.targetX = 0.10f; b.targetY = 0.56f; b.targetZ = 0.82f }
                                        1 -> { b.targetX = 0.89f; b.targetY = 0.54f; b.targetZ = 0.82f }
                                        else -> { b.targetX = 0.54f; b.targetY = 0.72f; b.targetZ = 0.68f }
                                    }
                                }
                                // Lounge on broad Java Fern / Anubias hammock leaves or under frogbit roots!
                                roll < (if (aqPal.isNight) 0.48f else 0.40f) -> {
                                    b.state = BettaState.REST
                                    b.stateTimer = 2.8f + rand.nextFloat() * 2.6f
                                    when (b.restAnchorIdx) {
                                        0 -> { b.targetX = 0.64f; b.targetY = 0.56f; b.targetZ = 0.44f }
                                        1 -> { b.targetX = 0.44f; b.targetY = 0.64f; b.targetZ = 0.48f }
                                        else -> { b.targetX = 0.62f; b.targetY = 0.14f; b.targetZ = 0.32f }
                                    }
                                }
                                // Curiously inspect a shrimp or front-glass Otocinclus!
                                roll < 0.52f && enableCleaners -> {
                                    b.state = BettaState.INSPECT
                                    b.stateTimer = 2.4f + rand.nextFloat() * 1.6f
                                    val sh = shrimps[rand.nextInt(shrimps.size)]
                                    val sx = evalShrimpHomeX(sh.homeKind, sh.t)
                                    val sy = evalShrimpHomeY(sh.homeKind, sh.t)
                                    b.targetX = ((sx - tankX) / tankW - 0.06f).coerceIn(0.14f, 0.86f)
                                    b.targetY = ((sy - waterY) / waterSpanY - 0.08f).coerceIn(0.16f, 0.82f)
                                    b.targetZ = evalShrimpHomeZ(sh.homeKind).coerceIn(0.16f, 0.76f)
                                }
                                roll < 0.60f -> {
                                    b.state = BettaState.HOVER
                                    b.stateTimer = 1.8f + rand.nextFloat() * 1.8f
                                }
                                else -> {
                                    b.state = BettaState.CRUISE
                                    b.stateTimer = 3.4f + rand.nextFloat() * 3.6f
                                    b.targetX = 0.14f + rand.nextFloat() * 0.72f
                                    b.targetY = 0.12f + rand.nextFloat() * 0.68f
                                    // Keep normal cruising cleanly in open mid-front water (avoids popping out of back foliage!)
                                    b.targetZ = if (b.targetX > 0.36f && b.targetY > 0.40f) {
                                        0.18f + rand.nextFloat() * 0.30f
                                    } else {
                                        0.16f + rand.nextFloat() * 0.54f
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val txPx = tankX + b.targetX * tankW
            val tyPx = waterY + b.targetY * waterSpanY
            val dx = txPx - hx; val dy = tyPx - hy; val dzPx = (b.targetZ - hz) * zScalePx
            val dist3D = sqrtSafe(dx * dx + dy * dy + dzPx * dzPx)

            var repX = 0f; var repY = 0f; var repZ = 0f
            val personalSpace = tankW * 0.19f
            for (j in 0 until activeBettaCount) {
                if (j == idx) continue
                // Skip repulsion against the Betta we're actively chasing so territorial pursuit feels real!
                if (b.state == BettaState.CHASE && b.chaseTargetKind == 0 && b.chaseTargetIdx == j) continue
                val o = bettas[j]
                val rx = hx - o.nx[0]; val ry = hy - o.ny[0]; val rz = (hz - o.nz[0]) * zScalePx
                val rd = sqrtSafe(rx * rx + ry * ry + rz * rz)
                if (rd < personalSpace && rd > 1f) {
                    b.flare = (b.flare + dt * 1.45f).coerceAtMost(1f)
                    // Close territorial encounter can spontaneously spark a chase!
                    if (b.state != BettaState.ESCAPE && b.state != BettaState.CHASE && b.state != BettaState.BREATH &&
                        b.chaseCooldown <= 0f && o.state != BettaState.ESCAPE && catState == CatState.HIDDEN &&
                        rand.nextFloat() < dt * 0.55f
                    ) {
                        b.state = BettaState.CHASE
                        b.stateTimer = 1.6f + rand.nextFloat() * 0.7f
                        b.chaseTargetKind = 0
                        b.chaseTargetIdx = j
                        b.flare = 1.0f
                    }
                    val push = (personalSpace - rd) * 0.62f
                    repX += (rx / rd) * push; repY += (ry / rd) * push; repZ += (rz / rd) * push
                }
            }

            val baseSpd = tankW * when {
                b.state == BettaState.ESCAPE -> 0.36f
                b.state == BettaState.CHASE -> 0.255f
                foodPellet != null -> 0.175f
                b.state == BettaState.BREATH -> 0.105f
                b.state == BettaState.HOVER -> 0.015f
                b.state == BettaState.HIDE || b.state == BettaState.REST -> if (dist3D > tankW * 0.045f) 0.070f else 0.012f
                b.state == BettaState.INSPECT -> 0.060f
                else -> 0.084f
            } * varietySpdMult * nightCalm

            val steerRate = when (b.state) {
                BettaState.ESCAPE -> 5.6f
                BettaState.CHASE -> 4.3f
                else -> 1.72f
            }
            var desVx = b.vx * 0.9f; var desVy = b.vy * 0.9f; var desVzPx = b.vz * zScalePx * 0.9f

            if ((b.state == BettaState.HOVER || ((b.state == BettaState.HIDE || b.state == BettaState.REST) && dist3D < tankW * 0.045f)) && foodPellet == null) {
                desVx = cos(simTime * 0.65f + idx * 2.1f) * (tankW * 0.012f) + repX
                desVy = sin(simTime * 1.05f + idx * 1.7f) * (tankW * 0.009f) + repY
                desVzPx = sin(simTime * 0.55f + idx) * (tankW * 0.010f) + repZ
            } else if (dist3D > 5f) {
                val ramp = (dist3D / (tankW * 0.085f)).coerceIn(0.15f, 1f)
                desVx = (dx / dist3D) * baseSpd * ramp + repX
                desVy = (dy / dist3D) * baseSpd * ramp + repY
                desVzPx = (dzPx / dist3D) * baseSpd * ramp + repZ
            }

            val blend = (steerRate * dt).coerceAtMost(1f)
            b.vx += (desVx - b.vx) * blend
            b.vy += (desVy - b.vy) * blend
            b.vz = (b.vz * zScalePx + (desVzPx - b.vz * zScalePx) * blend) / zScalePx.coerceAtLeast(1f)

            val padX = tankW * 0.075f
            if (hx < tankX + padX) b.vx += (tankX + padX - hx) * 3.4f * dt
            if (hx > tankX + tankW - padX) b.vx -= (hx - (tankX + tankW - padX)) * 3.4f * dt
            if (hy < waterY + tankH * 0.032f) b.vy += (waterY + tankH * 0.032f - hy) * 4.0f * dt
            if (hy > sandY - tankH * 0.068f) b.vy -= (hy - (sandY - tankH * 0.068f)) * 4.0f * dt
            if (hz < 0.10f) b.vz += (0.10f - hz) * 1.8f * dt
            if (hz > 0.88f) b.vz -= (hz - 0.88f) * 1.8f * dt

            // Organic burst-and-coast tail propulsion pulse (subtle natural glide surge!)
            val thrustPulse = 1f + sin(b.swimPhase) * (if (b.state == BettaState.CRUISE) 0.13f else 0.05f)
            b.nx[0] = (hx + b.vx * thrustPulse * dt).coerceIn(tankX + tankW * 0.04f, tankX + tankW * 0.96f)
            b.ny[0] = (hy + b.vy * thrustPulse * dt).coerceIn(waterY + tankH * 0.018f, sandY - tankH * 0.045f)
            b.nz[0] = (hz + b.vz * dt).coerceIn(0.08f, 0.90f)

            b.speed = sqrtSafe(b.vx * b.vx + b.vy * b.vy + (b.vz * zScalePx) * (b.vz * zScalePx))
            val spdNorm = b.speed / tankW.coerceAtLeast(1f)
            // Smooth continuous facing blend so dorsal/pectoral wing basis NEVER snaps when turning!
            val targetFacing = if (b.vx >= 0f) 1f else -1f
            b.smoothFacing += (targetFacing - b.smoothFacing) * (1f - exp(-5.2f * dt))
            // Smooth capped oscillation speeds prevent aliasing/stuttering on fast turns or 30fps!
            b.swimPhase = (b.swimPhase + dt * (2.3f + (spdNorm * 16f).coerceAtMost(6.4f))) % 628.3185f
            b.pecPhase = (b.pecPhase + dt * (if (b.variety == BettaVariety.DUMBO_VEIL) (2.5f + (spdNorm * 6.5f).coerceAtMost(2.6f)) else (3.4f + (spdNorm * 9.0f).coerceAtMost(3.5f)))) % 628.3185f

            // Clean damped follow-the-leader 3D backbone (kink-free! Traveling S-wave applied smoothly at render!)
            for (i in 1 until SPINE_N) {
                val px = b.nx[i - 1]; val py = b.ny[i - 1]; val pz = b.nz[i - 1]
                var sdx = b.nx[i] - px; var sdy = b.ny[i] - py; var sdzPx = (b.nz[i] - pz) * zScalePx
                var d = sqrtSafe(sdx * sdx + sdy * sdy + sdzPx * sdzPx)
                if (d < 0.001f) { sdx = -b.smoothFacing.coerceIn(-1f, 1f); d = 1f }

                val frac = i.toFloat() / (SPINE_N - 1).toFloat()
                val hLen = hypot(sdx, sdzPx).coerceAtLeast(0.001f)
                val perpX = -sdzPx / hLen; val perpZ = sdx / hLen
                val gentleZSwish = sin(b.swimPhase - i * 0.52f) * (0.20f + frac * frac * 1.15f) * (segLen * 0.16f)

                val tx = px + (sdx / d) * segLen + perpX * gentleZSwish * dt * 4.5f
                val ty = py + (sdy / d) * segLen
                val tzPx = pz * zScalePx + (sdzPx / d) * segLen + perpZ * gentleZSwish * dt * 4.5f

                val rdx = tx - px; val rdy = ty - py; val rdzPx = tzPx - pz * zScalePx
                val rd = sqrtSafe(rdx * rdx + rdy * rdy + rdzPx * rdzPx).coerceAtLeast(0.001f)
                b.nx[i] = px + (rdx / rd) * segLen
                b.ny[i] = py + (rdy / rd) * segLen
                b.nz[i] = (pz + ((rdzPx / rd) * segLen) / zScalePx).coerceIn(0.14f, 0.90f)
            }
            val bxFrac = ((b.nx[0] - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val byFrac = ((b.ny[0] - waterY) / waterSpanY.coerceAtLeast(1f)).coerceIn(0f, 1f)
            b.sortZ = advanceSafeSortZ(b.sortZ, b.nz[0], bxFrac, byFrac, dt)
            b.zDepth = b.sortZ
        }

        // 4B. Reactive Spring-Damped Plant Sway (passing Bettas & Rasboras part the Vallisneria leaves!)
        val leftZoneX = tankX + tankW * 0.16f
        val rightZoneX = tankX + tankW * 0.84f
        var leftImpulse = 0f
        var rightImpulse = 0f
        for (idx in 0 until activeBettaCount) {
            val b = bettas[idx]
            if (b.nx[0] < leftZoneX && b.ny[0] > waterY + waterSpanY * 0.32f) {
                leftImpulse += (b.vx / tankW.coerceAtLeast(1f)) * 18f
            } else if (b.nx[0] > rightZoneX && b.ny[0] > waterY + waterSpanY * 0.32f) {
                rightImpulse += (b.vx / tankW.coerceAtLeast(1f)) * 18f
            }
        }
        for (r in rasboras) {
            if (r.x < leftZoneX && r.y > waterY + waterSpanY * 0.35f) {
                leftImpulse += (r.vx / tankW.coerceAtLeast(1f)) * 6f
            } else if (r.x > rightZoneX && r.y > waterY + waterSpanY * 0.35f) {
                rightImpulse += (r.vx / tankW.coerceAtLeast(1f)) * 6f
            }
        }
        val plantDamp = exp(-3.8f * dt)
        leftPlantVel = (leftPlantVel + (-16f * leftPlantBend + leftImpulse) * dt) * plantDamp
        leftPlantBend = (leftPlantBend + leftPlantVel * dt).coerceIn(-1.2f, 1.2f)
        rightPlantVel = (rightPlantVel + (-16f * rightPlantBend + rightImpulse) * dt) * plantDamp
        rightPlantBend = (rightPlantBend + rightPlantVel * dt).coerceIn(-1.2f, 1.2f)

        // 5. Update Unique Community Species (Schooling Harlequin Rasboras, Glass Catfish, Kuhli Loach)
        updateCommunitySpecies(dt, waterSpanY, nightCalm)

        if (enableCleaners) {
            updateCleanersAndCritters(dt, activeBettaCount)
        }
    }

    /**
     * Updates the 3 unique Southeast Asian biotope companions:
     * - 5 Harlequin Rasboras (3D Boids schooling in mid-upper water!)
     * - 2 Ethereal Glass Catfish (hovering serenely in the shady lily-pipe flow!)
     * - 1 Banded Kuhli Loach (10-joint articulated eel weaving along the sand & spiderwood cave!)
     */
    private fun updateCommunitySpecies(dt: Float, waterSpanY: Float, nightCalm: Float) {
        val zScalePx = tankW * 0.56f

        // A. Schooling Harlequin Rasboras (Tight cohesive 3D Boids shoal + darting eagerly for floating pellets!)
        var rasboraPellet: TankPellet? = null
        for (p in pellets) {
            if (p.active && !p.isWafer) { rasboraPellet = p; break }
        }
        rasboraGoalTimer -= dt
        if (rasboraGoalTimer <= 0f) {
            rasboraGoalTimer = 4.2f + rand.nextFloat() * 4.5f
            rasboraGoalX = 0.16f + rand.nextFloat() * 0.68f
            rasboraGoalY = 0.18f + rand.nextFloat() * 0.44f
            rasboraGoalZ = 0.18f + rand.nextFloat() * 0.56f
        }
        val goalPxX = rasboraPellet?.x ?: (tankX + rasboraGoalX * tankW)
        val goalPxY = rasboraPellet?.y ?: (waterY + rasboraGoalY * waterSpanY)
        val goalZ = rasboraPellet?.z ?: rasboraGoalZ
        var cx = 0f; var cy = 0f; var cz = 0f
        var avx = 0f; var avy = 0f; var avz = 0f
        for (r in rasboras) { cx += r.x; cy += r.y; cz += r.z; avx += r.vx; avy += r.vy; avz += r.vz }
        val invN = 1f / rasboras.size.toFloat()
        cx *= invN; cy *= invN; cz *= invN
        avx *= invN; avy *= invN; avz *= invN

        val sepDist = tankW * 0.055f
        for (i in rasboras.indices) {
            val r = rasboras[i]
            if (r.dartTimer > 0f) r.dartTimer = (r.dartTimer - dt).coerceAtLeast(0f)
            if (rasboraPellet != null && rasboraPellet.active && hypot(rasboraPellet.x - r.x, rasboraPellet.y - r.y) < tankW * 0.032f) {
                rasboraPellet.active = false
                spawnBubble(r.x, r.y - 3f, 1)
                injectRipple(r.x, 8f)
            }
            var sx = 0f; var sy = 0f; var sz = 0f
            for (j in rasboras.indices) {
                if (i == j) continue
                val o = rasboras[j]
                val dx = r.x - o.x; val dy = r.y - o.y; val dz = (r.z - o.z) * zScalePx
                val d = sqrtSafe(dx * dx + dy * dy + dz * dz)
                if (d < sepDist && d > 0.5f) {
                    val push = (sepDist - d) / sepDist
                    sx += (dx / d) * push * tankW * 0.24f
                    sy += (dy / d) * push * tankW * 0.20f
                    sz += (dz / d) * push * 0.35f
                }
            }
            // Gently give Betta heroes respectful clearance
            for (b in bettas) {
                val dx = r.x - b.nx[0]; val dy = r.y - b.ny[0]
                val d = hypot(dx, dy)
                if (d < tankW * 0.11f && d > 1f) {
                    sx += (dx / d) * tankW * 0.16f
                    sy += (dy / d) * tankW * 0.12f
                }
            }

            // Combine Goal + Cohesion + Alignment + Separation (Rummy-Nose Tetras school in razor-tight formation!)
            val gdx = goalPxX - r.x; val gdy = goalPxY - r.y; val gdz = goalZ - r.z
            val goalWeight = if (rasboraPellet != null) 1.35f else 0.55f
            val tightSchool = if (activeShoalSpecies == ShoalSpecies.RUMMY_NOSE_TETRA) 1.42f else 1.0f
            val steerX = gdx * goalWeight + (cx - r.x) * (0.95f * tightSchool) + (avx - r.vx) * (1.15f * tightSchool) + sx
            val steerY = gdy * goalWeight + (cy - r.y) * (0.95f * tightSchool) + (avy - r.vy) * (1.15f * tightSchool) + sy
            val steerZ = gdz * 0.65f + (cz - r.z) * (0.90f * tightSchool) + (avz - r.vz) * (1.05f * tightSchool) + sz

            val blend = (dt * (if (r.dartTimer > 0f || rasboraPellet != null) 4.2f else 2.2f)).coerceAtMost(1f)
            r.vx += steerX * blend
            r.vy += steerY * blend
            r.vz += steerZ * blend

            // Clamp speed to lively silky schooling pace
            val maxSpd = tankW * (if (r.dartTimer > 0f) 0.28f else if (rasboraPellet != null) 0.175f else 0.105f) * nightCalm
            val minSpd = tankW * 0.036f * nightCalm
            val spd = hypot(r.vx, r.vy).coerceAtLeast(0.01f)
            if (spd > maxSpd) { r.vx = (r.vx / spd) * maxSpd; r.vy = (r.vy / spd) * maxSpd }
            else if (spd < minSpd) { r.vx = (r.vx / spd) * minSpd; r.vy = (r.vy / spd) * minSpd }
            r.vz = r.vz.coerceIn(-0.18f, 0.18f)

            r.x = (r.x + r.vx * dt).coerceIn(tankX + tankW * 0.07f, tankX + tankW * 0.93f)
            r.y = (r.y + r.vy * dt).coerceIn(waterY + tankH * 0.055f, sandY - tankH * 0.14f)
            r.z = (r.z + r.vz * dt).coerceIn(0.16f, 0.76f)
            val rxFrac = ((r.x - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val ryFrac = ((r.y - waterY) / waterSpanY.coerceAtLeast(1f)).coerceIn(0f, 1f)
            r.sortZ = advanceSafeSortZ(r.sortZ, r.z, rxFrac, ryFrac, dt)
            r.phase = (r.phase + dt * (5.6f + (spd / tankW.coerceAtLeast(1f)).coerceAtMost(0.22f) * 24f)) % 628.3185f
            val rTgtFace = if (r.vx >= 0f) 1f else -1f
            r.smoothFacing += (rTgtFace - r.smoothFacing) * (1f - exp(-7.5f * dt))
            val rTgtPitch = (atan2(r.vy, abs(r.vx).coerceAtLeast(8f)) * (180f / PI.toFloat())).coerceIn(-24f, 24f)
            r.smoothPitch += (rTgtPitch - r.smoothPitch) * (1f - exp(-6.5f * dt))
        }

        // B. Free-Swimming Gliding Pair (Glass Catfish OR Golden Honey Gouramis!)
        // Cruises gracefully as a synchronized pair across the entire tank with serene 3-5s hover pauses!
        val leadDist = hypot(pairGoalX - glassCats[0].normX, pairGoalY - glassCats[0].normY)
        if (leadDist < 0.055f) {
            pairHoverTimer -= dt
            if (pairHoverTimer <= 0f) {
                pairGoalX = 0.16f + rand.nextFloat() * 0.68f
                pairGoalY = 0.18f + rand.nextFloat() * 0.44f
                pairGoalZ = 0.22f + rand.nextFloat() * 0.50f
                pairHoverTimer = 3.2f + rand.nextFloat() * 2.8f
            }
        }
        for (i in glassCats.indices) {
            val g = glassCats[i]
            g.phase = (g.phase + dt * (if (activePairSpecies == PairSpecies.GLASS_CATFISH) 4.4f else 3.8f)) % 628.3185f
            if (g.spookOffset > 0f) {
                g.spookOffset = (g.spookOffset - dt * 0.65f).coerceAtLeast(0f)
                if (i == 0 && g.spookOffset > 0.85f) {
                    pairGoalX = (if (g.normX < 0.5f) 0.76f else 0.24f)
                    pairGoalY = 0.24f + rand.nextFloat() * 0.30f
                    pairHoverTimer = 2.0f
                }
            }
            val offX = if (i == 0) 0f else (if (g.smoothFacing >= 0f) -0.075f else 0.075f)
            val offY = if (i == 0) 0f else 0.055f
            val offZ = if (i == 0) 0f else 0.12f
            val tx = (pairGoalX + offX).coerceIn(0.12f, 0.88f)
            val ty = (pairGoalY + offY).coerceIn(0.16f, 0.68f)
            val tz = (pairGoalZ + offZ).coerceIn(0.18f, 0.76f)
            val dx = tx - g.normX
            val dy = ty - g.normY
            val dz = tz - g.zDepth
            val dist = hypot(dx, dy)
            val spdCap = (if (g.spookOffset > 0.1f) 0.16f else 0.068f) * nightCalm
            val desVx: Float
            val desVy: Float
            if (dist > 0.035f) {
                val ramp = (dist / 0.12f).coerceIn(0.22f, 1f)
                desVx = (dx / dist) * spdCap * ramp
                desVy = (dy / dist) * spdCap * ramp
            } else {
                // Gentle current hover bobbing while pausing together
                desVx = sin(simTime * 0.7f + i * 1.9f) * 0.008f
                desVy = cos(simTime * 0.9f + i * 1.4f) * 0.008f
            }
            val blend = (dt * (if (g.spookOffset > 0.1f) 4.2f else 2.0f)).coerceAtMost(1f)
            g.vx += (desVx - g.vx) * blend
            g.vy += (desVy - g.vy) * blend
            g.vz += ((dz * 0.65f) - g.vz) * blend
            g.normX = (g.normX + g.vx * dt).coerceIn(0.10f, 0.90f)
            g.normY = (g.normY + g.vy * dt).coerceIn(0.14f, 0.70f)
            g.zDepth = (g.zDepth + g.vz * dt).coerceIn(0.18f, 0.76f)
            g.sortZ = advanceSafeSortZ(g.sortZ, g.zDepth, g.normX, g.normY, dt)
            if (abs(g.vx) > 0.012f) {
                val tgtFace = if (g.vx >= 0f) 1f else -1f
                g.smoothFacing += (tgtFace - g.smoothFacing) * (1f - exp(-5.0f * dt))
            }
            val tgtPitch = (atan2(g.vy, abs(g.vx).coerceAtLeast(0.025f)) * (180f / PI.toFloat())).coerceIn(-18f, 18f)
            g.smoothPitch += (tgtPitch - g.smoothPitch) * (1f - exp(-4.8f * dt))
        }

        // C. Banded Kuhli Loach (10-joint articulated sinuous slitherer weaving in & out of the spiderwood cave!)
        val kSeg = (tankW * 0.0115f).coerceIn(3.5f, 10f)
        kuhli.stateTimer -= dt
        var waferX = -1f
        var waferZ = 0.40f
        for (p in pellets) {
            if (p.active && p.isWafer && p.y >= sandFloorYAtZ(p.z) - tankH * 0.06f) {
                waferX = ((p.x - tankX) / tankW).coerceIn(0.14f, 0.86f)
                waferZ = p.z.coerceIn(0.20f, 0.72f)
                break
            }
        }
        if (waferX > 0f) {
            kuhli.targetX = waferX
            kuhli.targetZ = waferZ
            kuhli.targetY = 0.94f
        } else if (kuhli.stateTimer <= 0f) {
            kuhli.stateTimer = 3.2f + rand.nextFloat() * 3.6f
            // Alternate between sneaking under the dark spiderwood root cave (x~0.52, z~0.58) & foraging foreground sand!
            if (rand.nextFloat() < 0.42f) {
                kuhli.targetX = 0.44f + rand.nextFloat() * 0.24f
                kuhli.targetZ = 0.54f + rand.nextFloat() * 0.16f
                kuhli.targetY = 0.92f
            } else {
                kuhli.targetX = 0.16f + rand.nextFloat() * 0.68f
                kuhli.targetZ = 0.20f + rand.nextFloat() * 0.46f
                kuhli.targetY = if (!aqPal.isDaylight && rand.nextFloat() < 0.30f) 0.72f else 0.95f
            }
        }

        val kTx = tankX + kuhli.targetX * tankW
        val kFloorY = sandFloorYAtZ(kuhli.targetZ) - tankH * 0.014f
        val kTy = if (kuhli.targetY < 0.85f) (waterY + kuhli.targetY * waterSpanY) else kFloorY
        val kdx = kTx - kuhli.kx[0]; val kdy = kTy - kuhli.ky[0]; val kdzPx = (kuhli.targetZ - kuhli.kz[0]) * zScalePx
        val kd = sqrtSafe(kdx * kdx + kdy * kdy + kdzPx * kdzPx)
        val kSpd = tankW * (if (waferX > 0f) 0.12f else if (aqPal.isNight) 0.095f else 0.068f)
        if (kd > 6f) {
            val ramp = (kd / (tankW * 0.06f)).coerceIn(0.25f, 1f)
            val bld = (dt * 2.8f).coerceAtMost(1f)
            kuhli.vx += ((kdx / kd) * kSpd * ramp - kuhli.vx) * bld
            kuhli.vy += ((kdy / kd) * kSpd * ramp - kuhli.vy) * bld
            kuhli.vz += (((kdzPx / kd) * kSpd * ramp) / zScalePx - kuhli.vz) * bld
        } else {
            kuhli.vx *= exp(-2.4f * dt)
            kuhli.vy *= exp(-2.4f * dt)
            kuhli.vz *= exp(-2.4f * dt)
        }
        kuhli.kx[0] = (kuhli.kx[0] + kuhli.vx * dt).coerceIn(tankX + tankW * 0.08f, tankX + tankW * 0.92f)
        val curFloor = sandFloorYAtZ(kuhli.kz[0]) - tankH * 0.010f
        kuhli.ky[0] = (kuhli.ky[0] + kuhli.vy * dt).coerceIn(waterY + waterSpanY * 0.52f, curFloor)
        kuhli.kz[0] = (kuhli.kz[0] + kuhli.vz * dt).coerceIn(0.18f, 0.74f)

        val kLiveSpd = hypot(kuhli.vx, kuhli.vy) / tankW.coerceAtLeast(1f)
        kuhli.phase += dt * (4.5f + kLiveSpd * 65f)
        for (i in 1 until KUHLI_N) {
            val px = kuhli.kx[i - 1]; val py = kuhli.ky[i - 1]; val pz = kuhli.kz[i - 1]
            var sdx = kuhli.kx[i] - px; var sdy = kuhli.ky[i] - py; var sdzPx = (kuhli.kz[i] - pz) * zScalePx
            var d = sqrtSafe(sdx * sdx + sdy * sdy + sdzPx * sdzPx)
            if (d < 0.001f) { sdx = -1f; d = 1f }
            val frac = i.toFloat() / (KUHLI_N - 1).toFloat()
            val slither = sin(kuhli.phase - i * 0.78f) * kSeg * (0.28f + frac * 0.55f)
            val tx = px + (sdx / d) * kSeg
            val ty = py + (sdy / d) * kSeg + slither * dt * 8.5f
            val tzPx = pz * zScalePx + (sdzPx / d) * kSeg + cos(kuhli.phase - i * 0.78f) * kSeg * 0.35f * dt * 7f
            val rdx = tx - px; val rdy = ty - py; val rdzPx = tzPx - pz * zScalePx
            val rd = sqrtSafe(rdx * rdx + rdy * rdy + rdzPx * rdzPx).coerceAtLeast(0.001f)
            kuhli.kx[i] = px + (rdx / rd) * kSeg
            kuhli.ky[i] = (py + (rdy / rd) * kSeg).coerceAtMost(sandFloorYAtZ(pz) - tankH * 0.006f)
            kuhli.kz[i] = (pz + ((rdzPx / rd) * kSeg) / zScalePx).coerceIn(0.16f, 0.76f)
        }
        val kxFrac = ((kuhli.kx[0] - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val kyFrac = ((kuhli.ky[0] - waterY) / waterSpanY.coerceAtLeast(1f)).coerceIn(0f, 1f)
        kuhli.sortZ = advanceSafeSortZ(kuhli.sortZ, kuhli.kz[0], kxFrac, kyFrac, dt)
        kuhli.zDepth = kuhli.sortZ
    }

    private fun startOtoTransit(o: OtoCleaner) {
        o.startX = o.normX; o.startY = o.normY; o.startZ = o.zDepth
        val pick = rand.nextFloat()
        when {
            pick < 0.34f -> {
                o.nextPlane = SurfacePlane.FRONT_GLASS
                o.endX = 0.14f + rand.nextFloat() * 0.72f
                o.endY = 0.22f + rand.nextFloat() * 0.56f
                o.endZ = 0.03f
                o.angleRad = -PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 1.4f
            }
            pick < 0.64f -> {
                o.nextPlane = SurfacePlane.BACK_GLASS
                o.endX = 0.16f + rand.nextFloat() * 0.68f
                o.endY = 0.20f + rand.nextFloat() * 0.52f
                o.endZ = 0.94f
                o.angleRad = -PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 1.4f
            }
            pick < 0.82f -> {
                o.nextPlane = SurfacePlane.LEFT_GLASS
                o.endX = 0.026f
                o.endY = 0.26f + rand.nextFloat() * 0.48f
                o.endZ = 0.25f + rand.nextFloat() * 0.45f
                o.angleRad = if (rand.nextBoolean()) -PI.toFloat() * 0.5f else PI.toFloat() * 0.5f
            }
            else -> {
                o.nextPlane = SurfacePlane.RIGHT_GLASS
                o.endX = 0.974f
                o.endY = 0.26f + rand.nextFloat() * 0.48f
                o.endZ = 0.25f + rand.nextFloat() * 0.45f
                o.angleRad = if (rand.nextBoolean()) -PI.toFloat() * 0.5f else PI.toFloat() * 0.5f
            }
        }
        o.transitProgress = 0f
        o.plane = SurfacePlane.TRANSIT
    }

    private fun updateCleanersAndCritters(dt: Float, activeBettaCount: Int) {
        var activeWaferX = -1f
        var activeWaferZLocal = 0.32f
        activeWaferPxX = -1f
        activeWaferPxY = -1f
        for (p in pellets) {
            if (p.active && p.isWafer && p.y >= sandFloorYAtZ(p.z) - tankH * 0.05f) {
                activeWaferX = ((p.x - tankX) / tankW).coerceIn(0.10f, 0.90f)
                activeWaferZLocal = p.z
                activeWaferPxX = p.x
                activeWaferPxY = p.y
                activeWaferZ = p.z.coerceIn(0.16f, 0.68f)
                break
            }
        }

        // A. Otocinclus Cleaners: cling to FRONT glass, BACK glass, LEFT/RIGHT glass & dart smoothly between them!
        for (o in otos) {
            o.phase += dt * 5.6f
            when (o.plane) {
                SurfacePlane.FRONT_GLASS, SurfacePlane.BACK_GLASS -> {
                    o.pauseTimer -= dt
                    if (o.pauseTimer <= 0f) {
                        val spd = 0.052f
                        o.normX += cos(o.angleRad) * spd * dt
                        o.normY += sin(o.angleRad) * spd * dt
                        if (o.normX < 0.12f || o.normX > 0.88f || o.normY < 0.18f || o.normY > 0.78f) {
                            o.normX = o.normX.coerceIn(0.12f, 0.88f)
                            o.normY = o.normY.coerceIn(0.18f, 0.78f)
                            o.angleRad = atan2(0.48f - o.normY, 0.50f - o.normX) + (rand.nextFloat() - 0.5f) * 0.7f
                            o.pauseTimer = 2.0f + rand.nextFloat() * 2.4f
                        } else if (rand.nextFloat() < dt * 0.085f) {
                            startOtoTransit(o)
                        } else if (rand.nextFloat() < dt * 0.38f) {
                            o.angleRad += (rand.nextFloat() - 0.5f) * 0.85f
                            o.pauseTimer = 1.6f + rand.nextFloat() * 2.6f
                        }
                    }
                }
                SurfacePlane.LEFT_GLASS, SurfacePlane.RIGHT_GLASS -> {
                    o.pauseTimer -= dt
                    if (o.pauseTimer <= 0f) {
                        val dirY = if (sin(o.angleRad) >= 0f) 1f else -1f
                        o.normY += dirY * 0.054f * dt
                        if (o.normY < 0.22f) { o.angleRad = PI.toFloat() * 0.5f; o.pauseTimer = 2.4f }
                        else if (o.normY > 0.78f) { o.angleRad = -PI.toFloat() * 0.5f; o.pauseTimer = 2.4f }
                        else if (rand.nextFloat() < dt * 0.095f) startOtoTransit(o)
                        else if (rand.nextFloat() < dt * 0.34f) o.pauseTimer = 1.8f + rand.nextFloat() * 2.5f
                    }
                }
                SurfacePlane.TRANSIT -> {
                    o.transitProgress += dt * 0.62f
                    val u = o.transitProgress.coerceIn(0f, 1f)
                    val ease = u * u * (3f - 2f * u)
                    o.normX = o.startX + (o.endX - o.startX) * ease
                    o.normY = o.startY + (o.endY - o.startY) * ease - sin(u * PI.toFloat()) * 0.08f
                    o.zDepth = o.startZ + (o.endZ - o.startZ) * ease
                    if (o.transitProgress >= 1f) {
                        o.plane = o.nextPlane
                        o.zDepth = o.endZ
                        o.pauseTimer = 2.2f + rand.nextFloat() * 2.2f
                    }
                }
                else -> o.plane = SurfacePlane.FRONT_GLASS
            }
        }

        // B. Bristlenose Pleco: moves between Spiderwood Arch (daytime hide) & Front/Back Glass (dusk/night grazing!)
        pleco.phase += dt * 2.8f
        when (pleco.plane) {
            SurfacePlane.WOOD -> {
                val minT = if (aqPal.isDaylight) 0.14f else 0.18f
                val maxT = if (aqPal.isDaylight) 0.34f else 0.74f
                pleco.zDepth = 0.535f
                pleco.pauseTimer -= dt
                if (pleco.pauseTimer <= 0f) {
                    if (pleco.woodT > maxT) pleco.woodDir = -1f
                    if (pleco.woodT < minT) pleco.woodDir = 1f
                    pleco.woodT = (pleco.woodT + pleco.woodDir * 0.032f * dt).coerceIn(0.12f, 0.78f)
                    if (pleco.woodT >= maxT || pleco.woodT <= minT) {
                        pleco.woodDir = -pleco.woodDir
                        pleco.pauseTimer = 4.2f + rand.nextFloat() * 3.8f
                    } else if ((!aqPal.isDaylight || activeCleanerStar == CleanerStarSpecies.HILLSTREAM_LOACH) && rand.nextFloat() < dt * 0.065f) {
                        // Venture onto Front Glass or Back Glass to graze algae!
                        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
                        pleco.startX = ((evalWoodMainX(pleco.woodT) - tankX) / tankW).coerceIn(0.1f, 0.9f)
                        pleco.startY = ((evalWoodMainY(pleco.woodT) - waterY) / waterSpan).coerceIn(0.2f, 0.85f)
                        pleco.startZ = 0.54f
                        val toFront = rand.nextFloat() < 0.62f
                        pleco.nextPlane = if (toFront) SurfacePlane.FRONT_GLASS else SurfacePlane.BACK_GLASS
                        pleco.endX = 0.22f + rand.nextFloat() * 0.56f
                        pleco.endY = 0.34f + rand.nextFloat() * 0.42f
                        pleco.endZ = if (toFront) 0.04f else 0.93f
                        pleco.angleRad = -PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 1.1f
                        pleco.transitProgress = 0f
                        pleco.plane = SurfacePlane.TRANSIT
                    } else if (rand.nextFloat() < dt * 0.25f) {
                        pleco.pauseTimer = 3.5f + rand.nextFloat() * 4.0f
                    }
                }
            }
            SurfacePlane.FRONT_GLASS, SurfacePlane.BACK_GLASS -> {
                pleco.pauseTimer -= dt
                if (pleco.pauseTimer <= 0f) {
                    pleco.normX += cos(pleco.angleRad) * 0.028f * dt
                    pleco.normY += sin(pleco.angleRad) * 0.028f * dt
                    if (pleco.normX < 0.16f || pleco.normX > 0.84f || pleco.normY < 0.24f || pleco.normY > 0.78f) {
                        pleco.normX = pleco.normX.coerceIn(0.16f, 0.84f)
                        pleco.normY = pleco.normY.coerceIn(0.24f, 0.78f)
                        pleco.angleRad = atan2(0.50f - pleco.normY, 0.50f - pleco.normX)
                        pleco.pauseTimer = 3.2f
                    } else if ((aqPal.isDaylight && rand.nextFloat() < dt * 0.20f) || rand.nextFloat() < dt * 0.055f) {
                        // Return calmly to the spiderwood arch!
                        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
                        pleco.startX = pleco.normX; pleco.startY = pleco.normY; pleco.startZ = pleco.zDepth
                        pleco.nextPlane = SurfacePlane.WOOD
                        pleco.woodT = 0.25f
                        pleco.endX = ((evalWoodMainX(pleco.woodT) - tankX) / tankW).coerceIn(0.1f, 0.9f)
                        pleco.endY = ((evalWoodMainY(pleco.woodT) - waterY) / waterSpan).coerceIn(0.2f, 0.85f)
                        pleco.endZ = 0.54f
                        pleco.transitProgress = 0f
                        pleco.plane = SurfacePlane.TRANSIT
                    } else if (rand.nextFloat() < dt * 0.30f) {
                        pleco.angleRad += (rand.nextFloat() - 0.5f) * 0.7f
                        pleco.pauseTimer = 2.6f + rand.nextFloat() * 3.2f
                    }
                }
            }
            SurfacePlane.TRANSIT -> {
                pleco.transitProgress += dt * 0.45f
                val u = pleco.transitProgress.coerceIn(0f, 1f)
                val ease = u * u * (3f - 2f * u)
                pleco.normX = pleco.startX + (pleco.endX - pleco.startX) * ease
                pleco.normY = pleco.startY + (pleco.endY - pleco.startY) * ease
                pleco.zDepth = pleco.startZ + (pleco.endZ - pleco.startZ) * ease
                if (pleco.transitProgress >= 1f) {
                    pleco.plane = pleco.nextPlane
                    pleco.zDepth = pleco.endZ
                    pleco.pauseTimer = 3.0f
                }
            }
            else -> pleco.plane = SurfacePlane.WOOD
        }

        // C. Shoaling Panda Corydoras Catfish (3D foraging across sloped sand: near glass = big, deep = small!)
        for (idx in corys.indices) {
            val c = corys[idx]
            c.phase += dt * 6.5f
            c.dashTimer -= dt
            if (c.dashPhase > 0f) {
                c.dashPhase += dt * 0.88f
                val u = c.dashPhase.coerceIn(0f, 1f)
                c.normY = 0.95f - sin(u * PI.toFloat()) * 0.88f
                c.normX = (c.normX + c.dir * 0.08f * dt).coerceIn(0.14f, 0.86f)
                if (u in 0.46f..0.54f && rand.nextFloat() < dt * 16f) {
                    injectRipple(tankX + c.normX * tankW, 10f)
                    spawnBubble(tankX + c.normX * tankW, waterY + tankH * 0.03f, 1)
                }
                if (c.dashPhase >= 1f) {
                    c.dashPhase = 0f; c.normY = 0.95f
                    c.dashTimer = 34f + rand.nextFloat() * 28f; c.pauseTimer = 1.6f
                }
                continue
            }
            if (c.dashTimer <= 0f && catState == CatState.HIDDEN) { c.dashPhase = 0.01f; continue }

            if (activeWaferX > 0f) {
                c.targetX = activeWaferX
                c.targetZ = activeWaferZLocal.coerceIn(0.14f, 0.68f)
            } else {
                c.pauseTimer -= dt
                if (c.pauseTimer <= 0f) {
                    val buddy = corys[1 - idx]
                    if (hypot(buddy.normX - c.normX, buddy.zDepth - c.zDepth) > 0.34f && rand.nextFloat() < 0.65f) {
                        c.targetX = (buddy.normX + (rand.nextFloat() - 0.5f) * 0.16f).coerceIn(0.14f, 0.74f)
                        c.targetZ = (buddy.zDepth + (rand.nextFloat() - 0.5f) * 0.18f).coerceIn(0.14f, 0.72f)
                    } else {
                        c.targetX = 0.14f + rand.nextFloat() * 0.62f
                        c.targetZ = 0.14f + rand.nextFloat() * 0.58f
                    }
                    c.pauseTimer = 2.6f + rand.nextFloat() * 3.0f
                }
            }

            val dx = c.targetX - c.normX
            val dz = c.targetZ - c.zDepth
            val d = hypot(dx, dz)
            if (d > 0.022f) {
                val spd = if (activeWaferX > 0f) 0.092f else 0.052f
                c.normX = (c.normX + (dx / d) * spd * dt).coerceIn(0.12f, 0.84f)
                c.zDepth = (c.zDepth + (dz / d) * spd * 0.85f * dt).coerceIn(0.16f, 0.72f)
                if (abs(dx) > 0.01f) c.dir = if (dx >= 0f) 1f else -1f
                c.snuffleTimer += dt
                if (c.snuffleTimer > 0.82f && rand.nextFloat() < 0.48f) {
                    c.snuffleTimer = 0f
                    spawnSandPuff(tankX + c.normX * tankW + c.dir * tankW * 0.018f, sandFloorYAtZ(c.zDepth))
                }
            }
            c.sortZ = advanceSafeSortZ(c.sortZ, c.zDepth, c.normX, c.normY, dt)
        }

        // D. Golden Mystery Snail (glides on Sand/Stones AND climbs Front Glass or Back Glass!)
        snail.phase += dt * 3.2f
        if (snail.retractTimer <= 0f) {
            snail.stateTimer -= dt
            when (snail.plane) {
                SurfacePlane.FRONT_GLASS, SurfacePlane.BACK_GLASS -> {
                    snail.normX = (snail.normX + cos(snail.angleRad) * 0.0085f * dt).coerceIn(0.14f, 0.86f)
                    snail.normY = (snail.normY + sin(snail.angleRad) * 0.0085f * dt).coerceIn(0.24f, 0.90f)
                    if (snail.normY <= 0.25f) snail.angleRad = PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 0.6f
                    if (snail.normY >= 0.89f && snail.stateTimer <= 0f) {
                        snail.plane = SurfacePlane.STONE
                        snail.zDepth = 0.24f
                        snail.stateTimer = 22f + rand.nextFloat() * 18f
                    }
                }
                else -> {
                    snail.normX += snail.dir * 0.0075f * dt
                    if (snail.normX > 0.72f) snail.dir = -1f
                    if (snail.normX < 0.26f) snail.dir = 1f
                    if (snail.stateTimer <= 0f) {
                        val toFront = rand.nextFloat() < 0.65f
                        snail.plane = if (toFront) SurfacePlane.FRONT_GLASS else SurfacePlane.BACK_GLASS
                        snail.zDepth = if (toFront) 0.03f else 0.94f
                        snail.normY = 0.88f
                        snail.angleRad = -PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 0.5f
                        snail.stateTimer = 24f + rand.nextFloat() * 20f
                    }
                }
            }
        }

        // E. Red Cherry Shrimps (3D depth-scaled grazing, hopping & gathering around sunken algae wafers!)
        for (sIdx in shrimps.indices) {
            val s = shrimps[sIdx]
            s.phase += dt * 6.0f
            if (s.hopProgress > 0f) {
                s.hopProgress += dt * 1.25f
                val u = s.hopProgress.coerceIn(0f, 1f)
                s.zDepth = s.hopStartZ + (s.hopEndZ - s.hopStartZ) * u
                if (s.hopProgress >= 1f) {
                    s.hopProgress = 0f
                    s.zDepth = evalShrimpHomeZ(s.homeKind)
                }
                continue
            }

            val sx = evalShrimpHomeX(s.homeKind, s.t)
            val sy = evalShrimpHomeY(s.homeKind, s.t)
            // Gather 3 shrimps eagerly around any sunken algae wafer on the sand bed!
            if (activeWaferPxX > 0f && sIdx < 3 && s.homeKind != 6 && rand.nextFloat() < dt * 1.6f) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                s.homeKind = 6
                s.t = 0.25f + sIdx * 0.25f
                s.hopEndX = evalShrimpHomeX(6, s.t)
                s.hopEndY = evalShrimpHomeY(6, s.t)
                s.hopEndZ = evalShrimpHomeZ(6)
                s.dir = if (s.hopEndX >= s.hopStartX) 1f else -1f
                s.hopProgress = 0.01f
                continue
            } else if (activeWaferPxX <= 0f && s.homeKind == 6) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                s.homeKind = rand.nextInt(6)
                s.t = 0.25f + rand.nextFloat() * 0.50f
                s.hopEndX = evalShrimpHomeX(s.homeKind, s.t)
                s.hopEndY = evalShrimpHomeY(s.homeKind, s.t)
                s.hopEndZ = evalShrimpHomeZ(s.homeKind)
                s.dir = if (s.hopEndX >= s.hopStartX) 1f else -1f
                s.hopProgress = 0.01f
                continue
            }

            var startled = false
            for (i in 0 until activeBettaCount) {
                if (hypot(bettas[i].nx[0] - sx, bettas[i].ny[0] - sy) < tankW * 0.085f) {
                    startled = true; break
                }
            }
            if (startled || (s.homeKind != 6 && rand.nextFloat() < dt * 0.055f)) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                if ((s.homeKind == 0 || s.homeKind == 1) && rand.nextFloat() < 0.6f) {
                    s.t = (s.t + (if (rand.nextBoolean()) 0.20f else -0.20f)).coerceIn(0.16f, 0.84f)
                } else {
                    s.homeKind = rand.nextInt(6)
                    s.t = 0.20f + rand.nextFloat() * 0.60f
                }
                s.hopEndX = evalShrimpHomeX(s.homeKind, s.t)
                s.hopEndY = evalShrimpHomeY(s.homeKind, s.t)
                s.hopEndZ = evalShrimpHomeZ(s.homeKind)
                s.dir = if (s.hopEndX >= s.hopStartX) 1f else -1f
                s.hopProgress = 0.01f
            } else if (s.homeKind == 0 || s.homeKind == 1) {
                s.t += s.dir * 0.014f * dt
                if (s.t > 0.85f) s.dir = -1f
                if (s.t < 0.15f) s.dir = 1f
            }
        }
    }

    // =========================================================================
    // PALETTE HARMONIZATION (Day / Dusk / Night / AMOLED x Lagoon/Ember/Moss)
    // =========================================================================

    private fun resolveAquariumPalette(config: WallpaperConfig, snapshot: TimeOfDayPalette.TimeSnapshot) {
        val pal = snapshot.colors
        val isAmoled = (config.paletteFamily == PaletteFamily.AMOLED && !pal.isLightSurface)
        val isDusk = !snapshot.isNight && (pal.phaseName == "dusk" || pal.phaseName == "sunset" || pal.phaseName == "dawn" || pal.phaseName == "twilight")
        val isDay = !snapshot.isNight && !isDusk

        aqPal.isAmoled = isAmoled
        aqPal.isDaylight = isDay
        aqPal.isNight = snapshot.isNight

        when {
            isAmoled -> {
                aqPal.roomTop = 0xFF000000.toInt(); aqPal.roomBot = 0xFF000000.toInt()
                aqPal.shelfTop = 0xFF0A0E12.toInt(); aqPal.shelfFront = 0xFF000000.toInt(); aqPal.shelfGrain = 0xFF151C22.toInt()
                aqPal.lampBody = 0xFF162028.toInt(); aqPal.lampGlow = 0xFF8CEBFF.toInt()
                aqPal.beamTop = 0x2266D8F0; aqPal.beamBot = 0x00000000
                aqPal.waterTop = 0xFF03080B.toInt(); aqPal.waterMid = 0xFF010406.toInt(); aqPal.waterBot = 0xFF000000.toInt()
                aqPal.fogColor = 0xFF020608.toInt(); aqPal.tanninColor = 0x00000000
                aqPal.glassEdge = 0x9974DCF0.toInt(); aqPal.glassTint = 0x104AB8CE
                aqPal.contour = 0x6E5CB4C8
                aqPal.soilBack = 0xFF0B1114.toInt(); aqPal.sandTop = 0xFF151E23.toInt(); aqPal.sandBot = 0xFF06090B.toInt()
                aqPal.caustic = 0x1E6AD8EE
                aqPal.woodDark = 0xFF18110E.toInt(); aqPal.woodMid = 0xFF281C16.toInt(); aqPal.woodRim = 0xFF4F3E35.toInt()
                aqPal.rotalaStem = 0xFF163834.toInt(); aqPal.rotalaTip = 0xFF5A3846.toInt()
                aqPal.plantBack = 0xFF102E2C.toInt(); aqPal.plantMid = 0xFF143C36.toInt(); aqPal.plantFront = 0xFF194A42.toInt()
                aqPal.fernDark = 0xFF123632.toInt(); aqPal.fernHi = 0xFF225C52.toInt()
                aqPal.anubias = 0xFF143E38.toInt(); aqPal.anubiasHi = 0xFF2B6F64.toInt()
                aqPal.cryptBronze = 0xFF3A2820.toInt(); aqPal.cryptOlive = 0xFF223C2C.toInt()
                aqPal.moss = 0xFF133629.toInt(); aqPal.mossHi = 0xFF28604A.toInt(); aqPal.catappa = 0xFF3A2418.toInt()
                aqPal.stoneDark = 0xFF121C21.toInt(); aqPal.stoneMid = 0xFF1C2A31.toInt(); aqPal.stoneHi = 0xFF2B3E47.toInt()
                aqPal.catBody = 0xFF05070B.toInt(); aqPal.catRim = 0xAA7EE0F4.toInt(); aqPal.catEye = 0xFFFFD65E.toInt()
                aqPal.moteColor = 0x3D82E0F4; aqPal.bubbleColor = 0x999AECFC.toInt()
            }
            snapshot.isNight -> {
                aqPal.roomTop = 0xFF070E1A.toInt(); aqPal.roomBot = 0xFF0F1B2C.toInt()
                aqPal.shelfTop = 0xFF241D1A.toInt(); aqPal.shelfFront = 0xFF130F0D.toInt(); aqPal.shelfGrain = 0xFF302621.toInt()
                aqPal.lampBody = 0xFF1A2634.toInt(); aqPal.lampGlow = 0xFFB8F2FF.toInt()
                aqPal.beamTop = 0x567AD6F0; aqPal.beamBot = 0x05226C8E
                aqPal.waterTop = 0xFF215165.toInt(); aqPal.waterMid = 0xFF133447.toInt(); aqPal.waterBot = 0xFF091E2C.toInt()
                aqPal.fogColor = 0xFF143447.toInt(); aqPal.tanninColor = 0x122A86A8
                aqPal.glassEdge = 0x8CA2E4F5.toInt(); aqPal.glassTint = 0x1C68C2DC
                aqPal.contour = 0x9E07121A.toInt()
                aqPal.soilBack = 0xFF1B242B.toInt(); aqPal.sandTop = 0xFF42515C.toInt(); aqPal.sandBot = 0xFF26323A.toInt()
                aqPal.caustic = 0x2694E6FA
                aqPal.woodDark = 0xFF241813.toInt(); aqPal.woodMid = 0xFF3A281F.toInt(); aqPal.woodRim = 0xFF604A3F.toInt()
                aqPal.rotalaStem = 0xFF1D4646.toInt(); aqPal.rotalaTip = 0xFF563B4C.toInt()
                aqPal.plantBack = 0xFF184241.toInt(); aqPal.plantMid = 0xFF143737.toInt(); aqPal.plantFront = 0xFF0E2B2E.toInt()
                aqPal.fernDark = 0xFF123A38.toInt(); aqPal.fernHi = 0xFF245A55.toInt()
                aqPal.anubias = 0xFF103234.toInt(); aqPal.anubiasHi = 0xFF27585B.toInt()
                aqPal.cryptBronze = 0xFF3E2D28.toInt(); aqPal.cryptOlive = 0xFF224236.toInt()
                aqPal.moss = 0xFF173D34.toInt(); aqPal.mossHi = 0xFF2C5F4F.toInt(); aqPal.catappa = 0xFF472E20.toInt()
                aqPal.stoneDark = 0xFF202E35.toInt(); aqPal.stoneMid = 0xFF2E4049.toInt(); aqPal.stoneHi = 0xFF435862.toInt()
                aqPal.catBody = 0xFF0B0F17.toInt(); aqPal.catRim = 0x8E92E2F6.toInt(); aqPal.catEye = 0xFFFFD562.toInt()
                aqPal.moteColor = 0x3DAAEAFA; aqPal.bubbleColor = 0x8ABCEEFB.toInt()
            }
            isDusk -> {
                aqPal.roomTop = 0xFF262D3E.toInt(); aqPal.roomBot = 0xFF48404E.toInt()
                aqPal.shelfTop = 0xFF4D3A2D.toInt(); aqPal.shelfFront = 0xFF2F221A.toInt(); aqPal.shelfGrain = 0xFF614A3B.toInt()
                aqPal.lampBody = 0xFF252B36.toInt(); aqPal.lampGlow = 0xFFFFE6B4.toInt()
                aqPal.beamTop = 0x74FFD48C; aqPal.beamBot = 0x085CA2A0
                aqPal.waterTop = 0xFF90BDB5.toInt(); aqPal.waterMid = 0xFF4E8285.toInt(); aqPal.waterBot = 0xFF284D56.toInt()
                aqPal.fogColor = 0xFF457579.toInt(); aqPal.tanninColor = 0x2AE4964A
                aqPal.glassEdge = 0xA0F6EAD4.toInt(); aqPal.glassTint = 0x2482BAB8
                aqPal.contour = 0x8C101C22.toInt()
                aqPal.soilBack = 0xFF3B3229.toInt(); aqPal.sandTop = 0xFFC2AC8C.toInt(); aqPal.sandBot = 0xFF8C765B.toInt()
                aqPal.caustic = 0x3AFFDEA5
                aqPal.woodDark = 0xFF3A261A.toInt(); aqPal.woodMid = 0xFF5D3F2C.toInt(); aqPal.woodRim = 0xFF946A4B.toInt()
                aqPal.rotalaStem = 0xFF3E6C56.toInt(); aqPal.rotalaTip = 0xFFAA5B4C.toInt()
                aqPal.plantBack = 0xFF396B59.toInt(); aqPal.plantMid = 0xFF295848.toInt(); aqPal.plantFront = 0xFF1D4538.toInt()
                aqPal.fernDark = 0xFF225241.toInt(); aqPal.fernHi = 0xFF3E785D.toInt()
                aqPal.anubias = 0xFF1E4A3B.toInt(); aqPal.anubiasHi = 0xFF3E745C.toInt()
                aqPal.cryptBronze = 0xFF6B4332.toInt(); aqPal.cryptOlive = 0xFF3D5E40.toInt()
                aqPal.moss = 0xFF2D563A.toInt(); aqPal.mossHi = 0xFF4C7F54.toInt(); aqPal.catappa = 0xFF7E4D29.toInt()
                aqPal.stoneDark = 0xFF364448.toInt(); aqPal.stoneMid = 0xFF4B5C60.toInt(); aqPal.stoneHi = 0xFF657A7D.toInt()
                aqPal.catBody = 0xFF161A22.toInt(); aqPal.catRim = 0x88FFD696.toInt(); aqPal.catEye = 0xFFF9BC44.toInt()
                aqPal.moteColor = 0x45FFE8BE; aqPal.bubbleColor = 0x94F2F6F0.toInt()
            }
            else -> { // Crisp Sunlit Nature Aquarium Daytime
                aqPal.roomTop = 0xFFAEC3C9.toInt(); aqPal.roomBot = 0xFFC9D8DC.toInt()
                aqPal.shelfTop = 0xFFA48E78.toInt(); aqPal.shelfFront = 0xFF7A6450.toInt(); aqPal.shelfGrain = 0xFFB59F88.toInt()
                aqPal.lampBody = 0xFF3D4B53.toInt(); aqPal.lampGlow = 0xFFFFFDF4.toInt()
                aqPal.beamTop = 0x7CFFFAE0; aqPal.beamBot = 0x06B0E0DA
                aqPal.waterTop = 0xFFB6DED8.toInt(); aqPal.waterMid = 0xFF82BCB5.toInt(); aqPal.waterBot = 0xFF528E89.toInt()
                aqPal.fogColor = 0xFF72B1AB.toInt(); aqPal.tanninColor = 0x22DCAD6B
                aqPal.glassEdge = 0xC6F8FFFD.toInt(); aqPal.glassTint = 0x2EB6E0DC
                aqPal.contour = 0x781C3034
                aqPal.soilBack = 0xFF4E4337.toInt(); aqPal.sandTop = 0xFFE5D7BE.toInt(); aqPal.sandBot = 0xFFBEA989.toInt()
                aqPal.caustic = 0x54FFFCE8
                aqPal.woodDark = 0xFF4A3324.toInt(); aqPal.woodMid = 0xFF70503A.toInt(); aqPal.woodRim = 0xFFA17B5D.toInt()
                aqPal.rotalaStem = 0xFF4C8664.toInt(); aqPal.rotalaTip = 0xFFD4745E.toInt()
                aqPal.plantBack = 0xFF4F8569.toInt(); aqPal.plantMid = 0xFF386F54.toInt(); aqPal.plantFront = 0xFF275941.toInt()
                aqPal.fernDark = 0xFF2D684B.toInt(); aqPal.fernHi = 0xFF54946C.toInt()
                aqPal.anubias = 0xFF285D42.toInt(); aqPal.anubiasHi = 0xFF4E8E67.toInt()
                aqPal.cryptBronze = 0xFF7E523B.toInt(); aqPal.cryptOlive = 0xFF486F48.toInt()
                aqPal.moss = 0xFF3A6C44.toInt(); aqPal.mossHi = 0xFF609662.toInt(); aqPal.catappa = 0xFF98653A.toInt()
                aqPal.stoneDark = 0xFF4B5D5C.toInt(); aqPal.stoneMid = 0xFF657976.toInt(); aqPal.stoneHi = 0xFF869B96.toInt()
                aqPal.catBody = 0xFF1F242C.toInt(); aqPal.catRim = 0x75FFF5DC; aqPal.catEye = 0xFFF3B43A.toInt()
                aqPal.moteColor = 0x55FFFCEB; aqPal.bubbleColor = 0xB0FFFFFF.toInt()
            }
        }

        if (!isAmoled) {
            when (config.paletteFamily) {
                PaletteFamily.EMBER -> {
                    aqPal.waterTop = TimeOfDayPalette.lerpColor(aqPal.waterTop, 0xFFD99A64.toInt(), 0.22f)
                    aqPal.waterMid = TimeOfDayPalette.lerpColor(aqPal.waterMid, 0xFF8C5336.toInt(), 0.24f)
                    aqPal.waterBot = TimeOfDayPalette.lerpColor(aqPal.waterBot, 0xFF4A281A.toInt(), 0.26f)
                    aqPal.fogColor = TimeOfDayPalette.lerpColor(aqPal.fogColor, 0xFF7A482E.toInt(), 0.24f)
                    aqPal.roomTop = TimeOfDayPalette.lerpColor(aqPal.roomTop, pal.skyBg, 0.28f)
                    aqPal.roomBot = TimeOfDayPalette.lerpColor(aqPal.roomBot, pal.skyHorizonBg, 0.24f)
                }
                PaletteFamily.MOSS -> {
                    aqPal.waterTop = TimeOfDayPalette.lerpColor(aqPal.waterTop, 0xFF8CC4A2.toInt(), 0.20f)
                    aqPal.waterMid = TimeOfDayPalette.lerpColor(aqPal.waterMid, 0xFF3E7858.toInt(), 0.22f)
                    aqPal.waterBot = TimeOfDayPalette.lerpColor(aqPal.waterBot, 0xFF1D4432.toInt(), 0.24f)
                    aqPal.fogColor = TimeOfDayPalette.lerpColor(aqPal.fogColor, 0xFF3A6E52.toInt(), 0.22f)
                    aqPal.roomTop = TimeOfDayPalette.lerpColor(aqPal.roomTop, pal.skyBg, 0.24f)
                }
                else -> Unit
            }
        }
    }

    // =========================================================================
    // ROOM, OVERHEAD LED LAMP & AMANO BIOTOPE LAYERS
    // =========================================================================

    private fun drawRoomAndLamp(canvas: Canvas, enableBatteryIndicator: Boolean, isCharging: Boolean) {
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()

        if (aqPal.isAmoled) {
            fillPaint.color = 0xFF000000.toInt()
            canvas.drawRect(0f, 0f, w, h, fillPaint)
        } else {
            if (roomGrad == null || abs(cachedRoomH - h) > 2f || cachedRoomTop != aqPal.roomTop || cachedRoomBot != aqPal.roomBot) {
                cachedRoomH = h; cachedRoomTop = aqPal.roomTop; cachedRoomBot = aqPal.roomBot
                roomGrad = LinearGradient(0f, 0f, 0f, h, aqPal.roomTop, aqPal.roomBot, Shader.TileMode.CLAMP)
            }
            gradPaint.shader = roomGrad
            canvas.drawRect(0f, 0f, w, h, gradPaint)

            // Soft Ambient LED Wall Halo glowing behind the lamp & upper rim (128x128 pre-baked bitmap: <0.2ms, zero tilt allocs!)
            val haloX = w * 0.5f
            val haloY = (lampY + tankY) * 0.52f
            val haloR = (tankW * 0.78f).coerceAtLeast(140f)
            val haloCol = withAlpha(aqPal.lampGlow, if (aqPal.isNight) 38 else if (aqPal.isDaylight) 44 else 52)
            var hBmp = wallHaloBitmap
            if (hBmp == null || hBmp.isRecycled || cachedHaloCol != haloCol) {
                hBmp?.let { if (!it.isRecycled) it.recycle() }
                cachedHaloCol = haloCol
                val sz = 128
                val newBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                val c = Canvas(newBmp)
                val half = sz * 0.5f
                gradPaint.shader = RadialGradient(half, half, half, haloCol, 0x00000000, Shader.TileMode.CLAMP)
                c.drawCircle(half, half, half, gradPaint)
                gradPaint.shader = null
                wallHaloBitmap = newBmp
                hBmp = newBmp
            }
            destRect.set(haloX - haloR, haloY - haloR, haloX + haloR, haloY + haloR)
            canvas.drawBitmap(hBmp, null, destRect, bitmapPaint)
        }

        // Minimalist warm wood tabletop shelf with subtle grain lines, contact shadow & glowing tank light bounce!
        val shelfTopY = tankY + tankH - 2f
        val shelfThick = (h * 0.019f).coerceIn(10f, 22f)
        fillPaint.color = aqPal.shelfTop
        canvas.drawRect(0f, shelfTopY, w, shelfTopY + shelfThick, fillPaint)
        fillPaint.color = aqPal.shelfFront
        canvas.drawRect(0f, shelfTopY + shelfThick, w, h, fillPaint)
        if (!aqPal.isAmoled) {
            strokePaint.color = aqPal.shelfGrain
            strokePaint.strokeWidth = 1.0f
            canvas.drawLine(0f, shelfTopY + shelfThick * 0.48f, w, shelfTopY + shelfThick * 0.48f, strokePaint)
            // Soft tabletop light bounce cast by the illuminated aquarium onto the polished wood shelf!
            fillPaint.color = withAlpha(aqPal.waterTop, if (aqPal.isNight) 44 else 34)
            canvas.drawOval(tankX + tankW * 0.04f, shelfTopY + 1f, tankX + tankW * 0.96f, shelfTopY + shelfThick * 1.15f, fillPaint)
            fillPaint.color = 0x36000000
            canvas.drawRect(tankX + 2f, shelfTopY, tankX + tankW - 2f, shelfTopY + 4.5f, fillPaint)
        }

        // Suspended Twin-Wire Architectural LED Bar + Volumetric Light Cone
        val lampX = (w - lampW) * 0.5f
        val lampThick = (tankH * 0.020f).coerceIn(7f, 14f)
        strokePaint.color = if (aqPal.isAmoled) 0x555E7A86 else aqPal.contour
        strokePaint.strokeWidth = (w * 0.0022f).coerceIn(1.1f, 2.2f)
        canvas.drawLine(lampX + lampW * 0.11f, 0f, lampX + lampW * 0.11f, lampY, strokePaint)
        canvas.drawLine(lampX + lampW * 0.89f, 0f, lampX + lampW * 0.89f, lampY, strokePaint)

        // Small cable mounts on top of LED fixture
        fillPaint.color = aqPal.lampBody
        canvas.drawRect(lampX + lampW * 0.11f - 3f, lampY - 4f, lampX + lampW * 0.11f + 3f, lampY, fillPaint)
        canvas.drawRect(lampX + lampW * 0.89f - 3f, lampY - 4f, lampX + lampW * 0.89f + 3f, lampY, fillPaint)

        val beamY0 = lampY + lampThick * 0.85f
        val beamY1 = tankY + tankH * 0.72f
        val beamSpan = (beamY1 - beamY0).coerceAtLeast(24f)
        if (beamGrad == null || abs(cachedBeamSpan - beamSpan) > 2f ||
            cachedBeamTop != aqPal.beamTop || cachedBeamBot != aqPal.beamBot
        ) {
            cachedBeamSpan = beamSpan
            cachedBeamTop = aqPal.beamTop; cachedBeamBot = aqPal.beamBot
            beamGrad = LinearGradient(0f, 0f, 0f, beamSpan, aqPal.beamTop, aqPal.beamBot, Shader.TileMode.CLAMP)
        }
        shaderMatrix.setTranslate(0f, beamY0)
        beamGrad?.setLocalMatrix(shaderMatrix)
        shapePath.rewind()
        shapePath.moveTo(lampX + 6f, beamY0)
        shapePath.lineTo(lampX + lampW - 6f, beamY0)
        shapePath.lineTo(tankX + tankW + tankW * 0.045f, beamY1)
        shapePath.lineTo(tankX - tankW * 0.045f, beamY1)
        shapePath.close()
        gradPaint.shader = beamGrad
        canvas.drawPath(shapePath, gradPaint)
        if (lampPulseTimer > 0f) {
            val pulseAlpha = (sin((lampPulseTimer / 1.8f) * PI.toFloat()).coerceAtLeast(0f) * 44f).toInt().coerceIn(0, 56)
            if (pulseAlpha > 0) {
                fillPaint.color = withAlpha(aqPal.lampGlow, pulseAlpha)
                canvas.drawPath(shapePath, fillPaint)
            }
        }

        fillPaint.color = aqPal.lampBody
        canvas.drawRoundRect(lampX, lampY, lampX + lampW, lampY + lampThick, 3f, 3f, fillPaint)
        fillPaint.color = aqPal.lampGlow
        canvas.drawRect(lampX + 6f, lampY + lampThick * 0.68f, lampX + lampW - 6f, lampY + lampThick, fillPaint)

        if (enableBatteryIndicator && isCharging) {
            val pulse = 0.5f + 0.5f * sin(simTime * 2.6f)
            fillPaint.color = (0x006CE8B8) or ((120 + (pulse * 125f).toInt()).coerceIn(90, 245) shl 24)
            canvas.drawCircle(lampX + lampW - 14f, lampY + lampThick * 0.36f, (lampThick * 0.24f).coerceAtLeast(2.2f), fillPaint)
        }
    }

    private fun drawBakedBackdropAndDynamicLamp(
        canvas: Canvas,
        wInt: Int,
        hInt: Int,
        waterClarity: Float,
        isBatterySaver: Boolean,
        enableBatteryIndicator: Boolean,
        isCharging: Boolean
    ) {
        var bBmp = fullBackdropBitmap
        if (bBmp == null || bBmp.isRecycled) {
            val bmp = Bitmap.createBitmap(wInt.coerceAtLeast(240), hInt.coerceAtLeast(320), Bitmap.Config.RGB_565)
            val c = Canvas(bmp)
            drawRoomAndLamp(c, enableBatteryIndicator = false, isCharging = false)
            c.save()
            c.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)
            drawStaticWaterAndSeams(c)
            drawStaticRaysAndShade(c, waterClarity, isBatterySaver)
            drawBackgroundFlora(c, isBatterySaver)
            drawStaticSubstrate(c)
            drawAdaGlassHardware(c)
            drawInteriorDepthVignette(c)
            c.restore()
            // Reclaim temporary bake-only radial bitmaps & gradients immediately (they live inside fullBackdropBitmap now!)
            gradPaint.shader = null
            roomGrad = null
            waterGrad = null
            beamGrad = null
            sandGrad = null
            cachedRoomH = -1f
            cachedWaterSpan = -1f
            cachedBeamSpan = -1f
            cachedSandSpan = -1f
            cachedHaloCol = 0
            wallHaloBitmap?.let { if (!it.isRecycled) it.recycle() }
            wallHaloBitmap = null
            interiorVignetteBitmap?.let { if (!it.isRecycled) it.recycle() }
            interiorVignetteBitmap = null
            fullBackdropBitmap = bmp
            bBmp = bmp
        }
        canvas.drawBitmap(bBmp, 0f, 0f, null)

        val w = wInt.toFloat()
        val lampX = (w - lampW) * 0.5f
        val lampThick = (tankH * 0.020f).coerceIn(7f, 14f)
        if (lampPulseTimer > 0f) {
            val pulseAlpha = (sin((lampPulseTimer / 1.8f) * PI.toFloat()).coerceAtLeast(0f) * 44f).toInt().coerceIn(0, 56)
            if (pulseAlpha > 0) {
                val beamY0 = lampY + lampThick * 0.85f
                val beamY1 = tankY + tankH * 0.72f
                shapePath.rewind()
                shapePath.moveTo(lampX + 6f, beamY0)
                shapePath.lineTo(lampX + lampW - 6f, beamY0)
                shapePath.lineTo(tankX + tankW + tankW * 0.045f, beamY1)
                shapePath.lineTo(tankX - tankW * 0.045f, beamY1)
                shapePath.close()
                fillPaint.color = withAlpha(aqPal.lampGlow, pulseAlpha)
                canvas.drawPath(shapePath, fillPaint)
            }
        }
        if (enableBatteryIndicator && isCharging) {
            val pulse = 0.5f + 0.5f * sin(simTime * 2.6f)
            fillPaint.color = (0x006CE8B8) or ((120 + (pulse * 125f).toInt()).coerceIn(90, 245) shl 24)
            canvas.drawCircle(lampX + lampW - 14f, lampY + lampThick * 0.36f, (lampThick * 0.24f).coerceAtLeast(2.2f), fillPaint)
        }
    }

    private fun drawStaticWaterAndSeams(canvas: Canvas) {
        val botY = tankY + tankH
        val waterSpan = (botY - waterY).coerceAtLeast(24f)
        if (waterGrad == null || abs(cachedWaterSpan - waterSpan) > 2f ||
            cachedWaterTop != aqPal.waterTop || cachedWaterMid != aqPal.waterMid || cachedWaterBot != aqPal.waterBot
        ) {
            cachedWaterSpan = waterSpan
            cachedWaterTop = aqPal.waterTop; cachedWaterMid = aqPal.waterMid; cachedWaterBot = aqPal.waterBot
            waterGrad = LinearGradient(
                0f, 0f, 0f, waterSpan,
                intArrayOf(aqPal.waterTop, aqPal.waterMid, aqPal.waterBot),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        shaderMatrix.setTranslate(0f, waterY)
        waterGrad?.setLocalMatrix(shaderMatrix)
        gradPaint.shader = waterGrad
        canvas.drawRect(tankX, waterY, tankX + tankW, botY, gradPaint)
        gradPaint.shader = null

        if (!aqPal.isAmoled && (aqPal.tanninColor ushr 24) > 0) {
            fillPaint.color = aqPal.tanninColor
            canvas.drawRect(tankX, waterY, tankX + tankW, botY, fillPaint)
        }

        // 3D Interior Back-Glass Perspective Lines (receding rimless silicone corner seams!)
        val backInsetX = tankW * 0.052f
        val backTopY = tankY + tankH * 0.020f
        val backBotY = sandY - tankH * 0.072f
        strokePaint.color = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 48 else 62)
        strokePaint.strokeWidth = 1.05f
        canvas.drawLine(tankX + backInsetX, backTopY, tankX + tankW - backInsetX, backTopY, strokePaint)
        canvas.drawLine(tankX, tankY, tankX + backInsetX, backTopY, strokePaint)
        canvas.drawLine(tankX + tankW, tankY, tankX + tankW - backInsetX, backTopY, strokePaint)
        strokePaint.color = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 32 else 42)
        canvas.drawLine(tankX + backInsetX, backTopY, tankX + backInsetX, backBotY, strokePaint)
        canvas.drawLine(tankX + tankW - backInsetX, backTopY, tankX + tankW - backInsetX, backBotY, strokePaint)
    }

    private fun drawStaticRaysAndShade(canvas: Canvas, waterClarity: Float, isBatterySaver: Boolean) {
        // Dappled Underwater Sun/Moon Shafts baked into backdrop (zero per-frame 500k px alpha overdraw!)
        if (!aqPal.isAmoled && waterClarity > 0.42f) {
            val shaftAlpha = if (aqPal.isNight) 16 else if (aqPal.isDaylight) 30 else 24
            fillPaint.color = (if (aqPal.isNight) 0x0082DAF0 else 0x00FFFAE0) or (shaftAlpha shl 24)
            val leftClusterEnd = floaterBaseFracs[2] + 0.032f
            val rightClusterStart = floaterBaseFracs[3] - 0.032f
            val rightClusterEnd = floaterBaseFracs[5] + 0.032f
            rayStartsBuf[0] = 0.06f
            rayStartsBuf[1] = leftClusterEnd
            rayStartsBuf[2] = (leftClusterEnd + rightClusterStart) * 0.5f
            rayStartsBuf[3] = rightClusterEnd
            rayWidthsBuf[0] = 0.075f
            rayWidthsBuf[1] = (rightClusterStart - leftClusterEnd) * 0.42f
            rayWidthsBuf[2] = (rightClusterStart - leftClusterEnd) * 0.36f
            rayWidthsBuf[3] = 0.085f
            val rayCount = if (isBatterySaver) 2 else rayStartsBuf.size
            for (r in 0 until rayCount) {
                val rx = tankX + tankW * rayStartsBuf[r]
                val topW = (tankW * rayWidthsBuf[r]).coerceIn(tankW * 0.04f, tankW * 0.14f)
                val slant = (rayStartsBuf[r] - 0.48f) * tankW * 0.22f
                shapePath.rewind()
                shapePath.moveTo(rx, waterY)
                shapePath.lineTo(rx + topW, waterY)
                shapePath.lineTo(rx + topW * 1.65f + slant, sandY)
                shapePath.lineTo(rx + slant * 0.65f, sandY)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
            }
            // Subtle shaded bands directly beneath the two dense floating Frogbit canopies!
            fillPaint.color = 0x16000000
            val sh1L = tankX + tankW * (floaterBaseFracs[0] - 0.02f)
            val sh1R = tankX + tankW * (floaterBaseFracs[2] + 0.02f)
            canvas.drawRect(sh1L, waterY, sh1R, sandY, fillPaint)
            val sh2L = tankX + tankW * (floaterBaseFracs[3] - 0.02f)
            val sh2R = tankX + tankW * (floaterBaseFracs[5] + 0.02f)
            canvas.drawRect(sh2L, waterY, sh2R, sandY, fillPaint)
        }
    }

    private fun drawWaterMotesOnly(canvas: Canvas, isBatterySaver: Boolean) {

        if (!isBatterySaver) {
            fillPaint.color = aqPal.moteColor
            val waterSpan = (sandY - waterY).coerceAtLeast(60f)
            for (m in motes) {
                canvas.drawCircle(tankX + m.nx * tankW, waterY + m.ny * waterSpan, m.r, fillPaint)
            }
        }
    }

    /**
     * Silvery Underside Meniscus Reflection (Total Internal Reflection!)
     * Shows the shimmering water-surface underside plane between rear meniscus & front meniscus,
     * softly mirroring upper-swimming Bettas & floating pads!
     */
    private fun drawUndersideMeniscusReflections(canvas: Canvas, activeBettaCount: Int) {
        if (aqPal.isAmoled) return
        val backInsetX = tankW * 0.052f
        val backWaterY = waterY - tankH * 0.017f
        shapePath.rewind()
        shapePath.moveTo(tankX + backInsetX, backWaterY)
        shapePath.lineTo(tankX + tankW - backInsetX, backWaterY)
        shapePath.lineTo(tankX + tankW, waterY)
        shapePath.lineTo(tankX, waterY)
        shapePath.close()
        fillPaint.color = withAlpha(aqPal.lampGlow, if (aqPal.isNight) 28 else 42)
        canvas.drawPath(shapePath, fillPaint)

        // Shimmering inverted reflections of Bettas gliding near the top surface!
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        for (i in 0 until activeBettaCount) {
            val b = bettas[i]
            val distSurf = (b.ny[0] - waterY) / waterSpan
            if (distSurf in 0.01f..0.30f) {
                val alpha = (((1f - distSurf / 0.30f) * 58f).toInt()).coerceIn(8, 62)
                val rx = tankW * 0.052f * perspScale(b.zDepth)
                val ry = (tankH * 0.008f).coerceIn(2f, 5.5f)
                val drift = sin(simTime * 2.6f + i * 1.5f) * (rx * 0.14f)
                val ryPos = waterY + distSurf * tankH * 0.032f
                fillPaint.color = withAlpha(b.finMid, alpha)
                canvas.drawOval(b.nx[2] + drift - rx, ryPos - ry, b.nx[2] + drift + rx, ryPos + ry, fillPaint)
            }
        }
    }

    /**
     * Soft Sculpted Sand Drop-Shadows beneath every swimming Betta & Corydoras!
     * Offset subtly away from the overhead LED center and softening with elevation above the sand.
     */
    private fun drawCreatureSandShadows(canvas: Canvas, activeBettaCount: Int, enableCleaners: Boolean) {
        if (aqPal.isAmoled) return
        val centerX = tankX + tankW * 0.5f
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)

        for (i in 0 until activeBettaCount) {
            val b = bettas[i]
            val floorY = sandFloorYAtZ(b.zDepth)
            val heightFrac = ((floorY - b.ny[2]) / waterSpan).coerceIn(0f, 1f)
            val shadowX = b.nx[2] + (b.nx[2] - centerX) * heightFrac * 0.16f
            val rx = tankW * 0.055f * perspScale(b.zDepth) * (1.0f + heightFrac * 0.32f)
            val ry = rx * 0.21f
            val alpha = ((1f - heightFrac * 0.68f) * (1f - b.zDepth * 0.35f) * 52f).toInt().coerceIn(8, 56)
            fillPaint.color = alpha shl 24
            canvas.drawOval(shadowX - rx, floorY - ry, shadowX + rx, floorY + ry, fillPaint)
        }

        // Soft cast shadows beneath the Rasbora school & Kuhli Loach
        for (r in rasboras) {
            val floorY = sandFloorYAtZ(r.z)
            val heightFrac = ((floorY - r.y) / waterSpan).coerceIn(0f, 1f)
            val shadowX = r.x + (r.x - centerX) * heightFrac * 0.14f
            val rx = tankW * 0.020f * perspScale(r.z) * (1f + heightFrac * 0.25f)
            val ry = rx * 0.24f
            val alpha = ((1f - heightFrac * 0.65f) * 32f).toInt().coerceIn(6, 36)
            fillPaint.color = alpha shl 24
            canvas.drawOval(shadowX - rx, floorY - ry, shadowX + rx, floorY + ry, fillPaint)
        }
        val kFloorY = sandFloorYAtZ(kuhli.zDepth)
        val kRx = tankW * 0.042f * perspScale(kuhli.zDepth)
        fillPaint.color = 0x2E000000
        canvas.drawOval(kuhli.kx[3] - kRx, kFloorY - kRx * 0.16f, kuhli.kx[3] + kRx, kFloorY + kRx * 0.16f, fillPaint)

        if (enableCleaners) {
            for (c in corys) {
                if (c.dashPhase > 0.15f && c.dashPhase < 0.85f) continue
                val cx = tankX + c.normX * tankW
                val floorY = sandFloorYAtZ(c.zDepth)
                val rx = tankW * 0.030f * perspScale(c.zDepth)
                val ry = rx * 0.24f
                fillPaint.color = 0x36000000
                canvas.drawOval(cx - rx, floorY - ry, cx + rx, floorY + ry, fillPaint)
            }
        }
    }

    /** Subtle Radial Depth Vignette & Shadowed Spiderwood Arch Hollow (128x128 pre-baked bitmap: <0.2ms, zero tilt allocs!) */
    private fun drawInteriorDepthVignette(canvas: Canvas) {
        if (aqPal.isAmoled) return
        var vBmp = interiorVignetteBitmap
        if (vBmp == null || vBmp.isRecycled) {
            val sz = 128
            val newBmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
            val c = Canvas(newBmp)
            gradPaint.shader = RadialGradient(
                sz * 0.50f, sz * 0.38f, sz * 0.78f,
                intArrayOf(0x00000000, 0x00000000, 0x3A040C12),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
            c.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), gradPaint)
            gradPaint.shader = null
            interiorVignetteBitmap = newBmp
            vBmp = newBmp
        }
        destRect.set(tankX, tankY, tankX + tankW, tankY + tankH)
        canvas.drawBitmap(vBmp, null, destRect, bitmapPaint)
    }

    /** Minimalist Authentic ADA Nature Aquarium Hardware: Glass Lily-Pipe Outflow & Slim Thermometer! */
    private fun drawAdaGlassHardware(canvas: Canvas) {
        // 1. Curved Glass Lily-Pipe Outflow over the upper-left rim (creates the gentle circular tank flow!)
        val pipeX = tankX + tankW * 0.048f
        val pipeDipY = waterY + tankH * 0.072f
        val glassStroke = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 110 else 135)
        strokePaint.color = glassStroke
        strokePaint.strokeWidth = (tankW * 0.008f).coerceIn(2.6f, 5.5f)
        detailPath.rewind()
        detailPath.moveTo(pipeX, tankY)
        detailPath.lineTo(pipeX, pipeDipY)
        detailPath.quadTo(pipeX, pipeDipY + tankH * 0.032f, pipeX + tankW * 0.042f, pipeDipY + tankH * 0.022f)
        canvas.drawPath(detailPath, strokePaint)

        // Flared translucent tulip lily-pipe mouth
        val mouthX = pipeX + tankW * 0.056f
        val mouthY = pipeDipY + tankH * 0.018f
        val mrX = tankW * 0.018f; val mrY = tankH * 0.015f
        fillPaint.color = withAlpha(aqPal.glassEdge, 48)
        canvas.drawOval(mouthX - mrX, mouthY - mrY, mouthX + mrX, mouthY + mrY, fillPaint)
        strokePaint.strokeWidth = 1.15f
        canvas.drawOval(mouthX - mrX, mouthY - mrY, mouthX + mrX, mouthY + mrY, strokePaint)

        // 2. Subtle Slim Glass Hang-On Thermometer on upper-right inner glass pane
        val thX = tankX + tankW * 0.948f
        val thTop = tankY + tankH * 0.05f
        val thBot = waterY + tankH * 0.16f
        val thHw = (tankW * 0.0055f).coerceIn(1.8f, 3.8f)
        fillPaint.color = withAlpha(aqPal.glassEdge, 58)
        canvas.drawRoundRect(thX - thHw, thTop, thX + thHw, thBot, thHw, thHw, fillPaint)
        strokePaint.color = withAlpha(aqPal.glassEdge, 125)
        strokePaint.strokeWidth = 0.9f
        canvas.drawRoundRect(thX - thHw, thTop, thX + thHw, thBot, thHw, thHw, strokePaint)
        // Tiny red alcohol bulb + thin column
        fillPaint.color = 0xCCD84C42.toInt()
        canvas.drawCircle(thX, thBot - thHw * 1.1f, thHw * 0.85f, fillPaint)
        strokePaint.color = 0xBBD84C42.toInt()
        strokePaint.strokeWidth = (thHw * 0.45f).coerceAtLeast(0.9f)
        canvas.drawLine(thX, thBot - thHw * 1.5f, thX, thTop + (thBot - thTop) * 0.45f, strokePaint)

        // 3. Minimalist Glass Corner Diffuser (100% static hardware — baked unclipped into fullBackdropBitmap!)
        val tubeX = tankX + tankW * 0.110f
        val cupX = tankX + tankW * 0.125f
        val cupBot = sandY - tankH * 0.016f
        val cupTop = sandY - tankH * 0.056f
        strokePaint.color = 0x72DCF2F6
        strokePaint.strokeWidth = (tankW * 0.0040f).coerceIn(1.4f, 3.0f)
        shapePath.rewind()
        shapePath.moveTo(tubeX, tankY + 4f)
        shapePath.lineTo(tubeX, cupBot - 6f)
        shapePath.quadTo(tubeX, cupBot, cupX, cupBot)
        shapePath.lineTo(cupX, cupTop + 6f)
        canvas.drawPath(shapePath, strokePaint)
        val cupHalf = tankW * 0.011f
        fillPaint.color = 0x52E2F4F8
        canvas.drawRoundRect(cupX - cupHalf, cupTop, cupX + cupHalf, cupTop + cupHalf * 1.6f, 2f, 2f, fillPaint)
    }

    /**
     * Background Flora (z = 0.88..0.92, softly blended into water haze):
     * - Red-tipped Rotala rotundifolia stem forest on the high right aquasoil slope
     * - Tall distant Vallisneria ribbons framing the rear corners
     */
    private fun drawBackgroundFlora(canvas: Canvas, isBatterySaver: Boolean) {
        val fog = depthFog(0.88f)
        val rotStemCol = TimeOfDayPalette.lerpColor(aqPal.rotalaStem, aqPal.fogColor, fog) or (0xFF shl 24)
        val rotTipCol = TimeOfDayPalette.lerpColor(aqPal.rotalaTip, aqPal.fogColor, fog * 0.7f) or (0xFF shl 24)
        val backValCol = TimeOfDayPalette.lerpColor(aqPal.plantBack, aqPal.fogColor, fog * 0.85f) or (0xFF shl 24)

        // 1. Tall distant Vallisneria framing left & rear-right
        drawVallisneriaGroup(canvas, tankX + tankW * 0.13f, tankH * 0.64f, 5, backValCol, 0.75f, 0.85f)
        drawVallisneriaGroup(canvas, tankX + tankW * 0.90f, tankH * 0.62f, 4, backValCol, 0.72f, 0.85f)

        // 2. Red-tipped Rotala rotundifolia stem cluster (classic Amano background forest!)
        val stemFracs = floatArrayOf(0.64f, 0.69f, 0.74f, 0.79f, 0.84f, 0.21f, 0.25f)
        val stemHeights = floatArrayOf(0.54f, 0.62f, 0.68f, 0.65f, 0.58f, 0.46f, 0.40f)
        val stemLimit = if (isBatterySaver) 4 else stemFracs.size
        val leafRx = (tankW * 0.015f).coerceIn(4f, 11f)
        val leafRy = leafRx * 0.44f

        for (s in 0 until stemLimit) {
            val baseX = tankX + tankW * stemFracs[s]
            val baseY = sandY - tankH * 0.055f
            val hPx = tankH * stemHeights[s]
            val sway = sin(simTime * 0.95f + s * 0.9f) * (tankW * 0.022f)

            strokePaint.color = rotStemCol
            strokePaint.strokeWidth = (tankW * 0.0028f).coerceIn(1.0f, 2.0f)
            detailPath.rewind()
            detailPath.moveTo(baseX, baseY)
            detailPath.quadTo(baseX + sway * 0.45f, baseY - hPx * 0.55f, baseX + sway, baseY - hPx)
            canvas.drawPath(detailPath, strokePaint)

            // Paired opposite oval Rotala leaves blushing warm rose-copper toward the LED light!
            val pairs = if (isBatterySaver) 6 else 9
            for (p in 1..pairs) {
                val u = p.toFloat() / pairs.toFloat()
                val sx = baseX + sway * (u * u * 0.55f + u * 0.45f)
                val sy = baseY - hPx * u
                val col = TimeOfDayPalette.lerpColor(rotStemCol, rotTipCol, ((u - 0.35f) / 0.65f).coerceIn(0f, 1f))
                fillPaint.color = col
                val lScale = 0.72f + (1f - abs(u - 0.65f)) * 0.38f
                val rx = leafRx * lScale
                val ry = leafRy * lScale
                canvas.save()
                canvas.translate(sx, sy)
                canvas.rotate(-22f)
                canvas.drawOval(-rx * 1.9f, -ry, -rx * 0.1f, ry, fillPaint)
                canvas.rotate(44f)
                canvas.drawOval(rx * 0.1f, -ry, rx * 1.9f, ry, fillPaint)
                canvas.restore()
            }
        }
    }

    /**
     * Sloped Takashi Amano Substrate Cross-Section:
     * - Dark nutrient aquasoil hill rising high on the right/back for optical depth
     * - Sweeping pale cosmetic river sand foreground path with stippled pebbles & dancing web caustics!
     */
    private fun drawStaticSubstrate(c: Canvas) {
        val botY = tankY + tankH
        // 1. Elevated Dark Aquasoil Back-Hill (sloping up toward back-right & back-left corners!)
        shapePath.rewind()
        shapePath.moveTo(tankX, sandY - tankH * 0.045f)
        shapePath.quadTo(tankX + tankW * 0.28f, sandY - tankH * 0.015f, tankX + tankW * 0.52f, sandY - tankH * 0.055f)
        shapePath.quadTo(tankX + tankW * 0.78f, sandY - tankH * 0.125f, tankX + tankW, sandY - tankH * 0.105f)
        shapePath.lineTo(tankX + tankW, botY)
        shapePath.lineTo(tankX, botY)
        shapePath.close()
        fillPaint.color = aqPal.soilBack
        c.drawPath(shapePath, fillPaint)

        // 2. Foreground Sweeping Cosmetic River Sand Valley
        val sY0 = sandY - tankH * 0.035f
        val sandSpan = (botY - sY0).coerceAtLeast(16f)
        if (sandGrad == null || abs(cachedSandSpan - sandSpan) > 2f ||
            cachedSandTop != aqPal.sandTop || cachedSandBot != aqPal.sandBot
        ) {
            cachedSandSpan = sandSpan
            cachedSandTop = aqPal.sandTop; cachedSandBot = aqPal.sandBot
            sandGrad = LinearGradient(0f, 0f, 0f, sandSpan, aqPal.sandTop, aqPal.sandBot, Shader.TileMode.CLAMP)
        }
        shaderMatrix.setTranslate(0f, sY0)
        sandGrad?.setLocalMatrix(shaderMatrix)
        shapePath.rewind()
        shapePath.moveTo(tankX, sandY + tankH * 0.008f)
        shapePath.quadTo(tankX + tankW * 0.30f, sandY - tankH * 0.032f, tankX + tankW * 0.62f, sandY + tankH * 0.002f)
        shapePath.quadTo(tankX + tankW * 0.84f, sandY - tankH * 0.018f, tankX + tankW, sandY + tankH * 0.010f)
        shapePath.lineTo(tankX + tankW, botY)
        shapePath.lineTo(tankX, botY)
        shapePath.close()
        gradPaint.shader = sandGrad
        c.drawPath(shapePath, gradPaint)
        gradPaint.shader = null

        // Subtle dark gravel grain along the sand-to-soil border
        if (!aqPal.isAmoled) {
            fillPaint.color = withAlpha(aqPal.stoneDark, 110)
            for (g in 0 until 14) {
                val gx = tankX + tankW * (0.06f + g * 0.068f)
                val gy = sandY + tankH * (0.005f + ((g * 29) % 5) * 0.007f)
                val gr = (tankW * (0.0032f + (g % 3) * 0.0014f)).coerceIn(1.2f, 3.2f)
                c.drawOval(gx - gr * 1.4f, gy - gr * 0.7f, gx + gr * 1.4f, gy + gr * 0.7f, fillPaint)
            }
        }
    }

    private fun drawSandCausticsOnly(canvas: Canvas, isBatterySaver: Boolean) {
        // Shimmering Web-like Caustic Light Rings dancing on the pale sand!
        if (!isBatterySaver) {
            strokePaint.color = aqPal.caustic
            strokePaint.strokeWidth = (tankW * 0.0032f).coerceIn(1.1f, 2.3f)
            for (c in 0 until 6) {
                val cx = tankX + tankW * (0.11f + c * 0.155f) + sin(simTime * 1.1f + c * 1.35f) * (tankW * 0.025f)
                val cy = sandY + tankH * (0.024f + (c % 2) * 0.018f)
                val rx = tankW * (0.044f + 0.010f * sin(simTime + c))
                val ry = rx * 0.22f
                canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, strokePaint)
            }
        }
    }

    /**
     * Midground Hardscape Island (z = 0.54):
     * - Static Stones, 3-branch Spiderwood & Java Moss baked into 1 offscreen bitmap (zero per-frame paths!)
     * - Dynamic waving Java Fern & Anubias fronds drawn lightly on top + Glass Diffuser
     */
    private fun drawMidgroundHardscape(canvas: Canvas, isBatterySaver: Boolean) {
        val midTopY = tankY + tankH * 0.25f
        val midH = (tankH * 0.75f).roundToInt().coerceAtLeast(64)
        val midW = tankW.roundToInt().coerceAtLeast(64)

        var mBmp = staticMidHardscapeBitmap
        if (mBmp == null || mBmp.isRecycled) {
            val bmp = Bitmap.createBitmap(midW, midH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.translate(-tankX, -midTopY)
            // 1. Midground Stone Anchor Cluster supporting the Spiderwood Base (Golden-Ratio ~68% right!)
            drawSculptedStone(c, tankX + tankW * 0.76f, sandY - tankH * 0.042f, tankW * 0.095f, tankH * 0.052f)
            drawSculptedStone(c, tankX + tankW * 0.62f, sandY - tankH * 0.018f, tankW * 0.074f, tankH * 0.038f)
            drawSculptedStone(c, tankX + tankW * 0.86f, sandY - tankH * 0.068f, tankW * 0.068f, tankH * 0.040f)

            // 2. Sculpted Multi-Branch Spiderwood Root Arch (forming a natural dark cave underneath!)
            drawTaperedWoodCurve(c, 2, tankW * 0.016f, tankW * 0.005f, aqPal.woodDark)
            drawTaperedWoodCurve(c, 0, tankW * 0.024f, tankW * 0.0055f, aqPal.woodMid)
            drawTaperedWoodCurve(c, 1, tankW * 0.015f, tankW * 0.0040f, aqPal.woodRim)

            // Epiphytic Velvety Java Moss Cushions draped right along the upper curves of the spiderwood!
            for (mt in mossTFracs) {
                val mx = evalWoodMainX(mt)
                val my = evalWoodMainY(mt) - tankH * 0.014f
                val mr = tankW * (0.024f + (1f - mt) * 0.012f)
                drawMossCushion(c, mx, my, mr)
            }
            drawMossCushion(c, tankX + tankW * 0.84f, sandY - tankH * 0.088f, tankW * 0.040f)

            // Broad-Leaf Anubias Hammocks (stiff leathery leaves where Bettas lounge — baked into midground island!)
            drawAnubiasCluster(c, tankX + tankW * 0.64f, sandY - tankH * 0.13f, tankW * 0.00205f)
            drawAnubiasCluster(c, tankX + tankW * 0.45f, sandY - tankH * 0.10f, tankW * 0.00175f)

            staticMidHardscapeBitmap = bmp
            mBmp = bmp
        }
        canvas.drawBitmap(mBmp, tankX, midTopY, null)

        // 3. Java Fern (Microsorum pteropus) wavy emerald lance fronds erupting from driftwood nexus!
        drawJavaFernCluster(canvas, tankX + tankW * 0.72f, sandY - tankH * 0.14f, tankH * 0.24f, isBatterySaver)
        drawJavaFernCluster(canvas, tankX + tankW * 0.54f, sandY - tankH * 0.18f, tankH * 0.17f, isBatterySaver)
    }

    /**
     * Foreground Botanicals (z = 0.25):
     * - Static stone, Marimo moss, Catappa leaves & Alder cones baked into 1 compact strip bitmap!
     * - Swaying Cryptocoryne rosettes & Dwarf Hairgrass tufts drawn lightly on top.
     */
    private fun drawForegroundBotanicals(canvas: Canvas) {
        val foreTopY = tankY + tankH * 0.76f
        val foreH = (tankH * 0.24f).roundToInt().coerceAtLeast(32)
        val foreW = tankW.roundToInt().coerceAtLeast(64)

        var fBmp = staticForeBotanicalsBitmap
        if (fBmp == null || fBmp.isRecycled) {
            val bmp = Bitmap.createBitmap(foreW, foreH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.translate(-tankX, -foreTopY)
            // Foreground left accent river stone + velvety Marimo moss cushion
            drawSculptedStone(c, tankX + tankW * 0.22f, sandY - tankH * 0.004f, tankW * 0.068f, tankH * 0.032f)
            drawMossCushion(c, tankX + tankW * 0.24f, sandY - tankH * 0.028f, tankW * 0.032f)
            // Fallen Indian Almond (Catappa) leaves + tiny dark Alder Cones on the sand
            drawCatappaLeaf(c, tankX + tankW * 0.38f, sandY + tankH * 0.024f, 9f)
            drawCatappaLeaf(c, tankX + tankW * 0.64f, sandY + tankH * 0.032f, -12f)
            drawAlderCone(c, tankX + tankW * 0.46f, sandY + tankH * 0.030f)
            drawAlderCone(c, tankX + tankW * 0.29f, sandY + tankH * 0.028f)
            staticForeBotanicalsBitmap = bmp
            fBmp = bmp
        }
        canvas.drawBitmap(fBmp, tankX, foreTopY, null)

        // Bronze/Olive Cryptocoryne wendtii rosettes (native Southeast Asian Betta biotope flora!)
        drawCryptocoryneRosette(canvas, tankX + tankW * 0.30f, sandY + tankH * 0.004f, tankW * 0.0018f)
        drawCryptocoryneRosette(canvas, tankX + tankW * 0.72f, sandY + tankH * 0.006f, tankW * 0.0019f)

        // Fine Dwarf Hairgrass (Eleocharis) tufts along stone borders
        drawHairgrassTuft(canvas, tankX + tankW * 0.16f, sandY + tankH * 0.010f, tankH * 0.072f)
        drawHairgrassTuft(canvas, tankX + tankW * 0.56f, sandY + tankH * 0.004f, tankH * 0.062f)
        drawHairgrassTuft(canvas, tankX + tankW * 0.80f, sandY + tankH * 0.010f, tankH * 0.068f)
    }

    /** Foreground Framing Plants (z = 0.11 — IN FRONT of hiding & midground Bettas, physically swaying when fish pass!) */
    private fun drawForegroundFramingPlants(canvas: Canvas) {
        drawVallisneriaGroup(canvas, tankX + tankW * 0.068f, tankH * 0.50f, 4, aqPal.plantFront, 1.0f, 1.0f, leftPlantBend * tankW * 0.045f)
        drawVallisneriaGroup(canvas, tankX + tankW * 0.932f, tankH * 0.47f, 4, aqPal.plantFront, 0.94f, 1.0f, rightPlantBend * tankW * 0.045f)
    }

    private fun drawVallisneriaGroup(
        canvas: Canvas,
        xBase: Float,
        heightPx: Float,
        blades: Int,
        fillCol: Int,
        swayAmp: Float,
        widthScale: Float,
        extraBendPx: Float = 0f
    ) {
        val spacing = tankW * 0.019f * widthScale
        val halfW = (tankW * 0.0085f * widthScale).coerceIn(2.4f, 6.2f)
        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = (tankW * 0.0019f).coerceIn(0.8f, 1.4f)
        fillPaint.color = fillCol

        for (i in 0 until blades) {
            val offset = (i - (blades - 1) * 0.5f) * spacing
            val bh = heightPx * (0.68f + ((i * 37) % 10) * 0.036f)
            val sway = sin(simTime * 1.02f + i * 0.85f + xBase * 0.02f) * (tankW * 0.028f) * swayAmp + extraBendPx
            val bx = xBase + offset
            val by = sandY + tankH * 0.012f
            shapePath.rewind()
            shapePath.moveTo(bx - halfW, by)
            shapePath.quadTo(bx + sway * 0.45f - halfW * 0.72f, by - bh * 0.55f, bx + sway, by - bh)
            shapePath.quadTo(bx + sway * 0.45f + halfW * 0.85f, by - bh * 0.52f, bx + halfW, by)
            shapePath.close()
            canvas.drawPath(shapePath, fillPaint)
            canvas.drawPath(shapePath, strokePaint)
        }
    }

    private fun drawJavaFernCluster(canvas: Canvas, cx: Float, cy: Float, maxLen: Float, isBatterySaver: Boolean) {
        val count = if (isBatterySaver) 3 else fernAngles.size
        for (i in 0 until count) {
            val len = maxLen * (0.76f + (if (i == 2) 0.24f else (i % 2) * 0.14f))
            val hw = len * 0.155f
            val sway = sin(simTime * 0.95f + i * 1.1f) * 3.5f
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(fernAngles[i] + sway)
            shapePath.rewind()
            shapePath.moveTo(0f, 0f)
            shapePath.cubicTo(-hw * 1.1f, -len * 0.30f, -hw * 0.95f, -len * 0.72f, 0f, -len)
            shapePath.cubicTo(hw * 0.95f, -len * 0.72f, hw * 1.1f, -len * 0.30f, 0f, 0f)
            shapePath.close()
            fillPaint.color = if (i % 2 == 0) aqPal.fernHi else aqPal.fernDark
            canvas.drawPath(shapePath, fillPaint)
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 0.9f
            canvas.drawPath(shapePath, strokePaint)
            strokePaint.color = 0x26FFFFFF
            canvas.drawLine(0f, -len * 0.08f, 0f, -len * 0.88f, strokePaint)
            canvas.restore()
        }
    }

    private fun drawAnubiasCluster(canvas: Canvas, cx: Float, cy: Float, scale: Float) {
        for (i in anubiasOffX.indices) {
            val sway = sin(simTime * 0.9f + i * 1.1f) * 1.6f
            canvas.save()
            canvas.translate(cx + anubiasOffX[i] * scale, cy + anubiasOffY[i] * scale + sway)
            canvas.rotate(anubiasAngles[i])
            shapePath.rewind()
            shapePath.moveTo(0f, 12f * scale)
            shapePath.cubicTo(-13f * scale, 4f * scale, -12f * scale, -14f * scale, 0f, -20f * scale)
            shapePath.cubicTo(12f * scale, -14f * scale, 13f * scale, 4f * scale, 0f, 12f * scale)
            shapePath.close()
            fillPaint.color = if (i == 1) aqPal.anubiasHi else aqPal.anubias
            canvas.drawPath(shapePath, fillPaint)
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 0.9f
            canvas.drawPath(shapePath, strokePaint)
            strokePaint.color = 0x26FFFFFF
            canvas.drawLine(0f, 9f * scale, 0f, -14f * scale, strokePaint)
            canvas.restore()
        }
    }

    private fun drawCryptocoryneRosette(canvas: Canvas, cx: Float, cy: Float, scale: Float) {
        for (i in cryptAngles.indices) {
            val sway = sin(simTime * 0.85f + i) * 1.8f
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(cryptAngles[i] + sway)
            val len = (24f + (i % 2) * 8f) * scale
            val hw = 6.2f * scale
            shapePath.rewind()
            shapePath.moveTo(0f, 0f)
            shapePath.quadTo(-hw * 1.2f, -len * 0.45f, 0f, -len)
            shapePath.quadTo(hw * 1.2f, -len * 0.45f, 0f, 0f)
            shapePath.close()
            fillPaint.color = if (i % 2 == 0) aqPal.cryptBronze else aqPal.cryptOlive
            canvas.drawPath(shapePath, fillPaint)
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 0.85f
            canvas.drawPath(shapePath, strokePaint)
            canvas.restore()
        }
    }

    private fun drawHairgrassTuft(canvas: Canvas, cx: Float, cy: Float, heightPx: Float) {
        strokePaint.color = aqPal.mossHi
        strokePaint.strokeWidth = (tankW * 0.0024f).coerceIn(0.9f, 1.8f)
        detailPath.rewind()
        for (i in -3..3) {
            val spread = i * (tankW * 0.009f)
            val sway = sin(simTime * 1.3f + i * 0.7f + cx * 0.03f) * (tankW * 0.010f)
            val bh = heightPx * (0.70f + (1f - abs(i) / 4f) * 0.35f)
            detailPath.moveTo(cx + i * 1.8f, cy)
            detailPath.quadTo(cx + spread * 0.5f, cy - bh * 0.55f, cx + spread + sway, cy - bh)
        }
        canvas.drawPath(detailPath, strokePaint)
    }

    private fun drawSculptedStone(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        // Subtle ambient occlusion contact shadow on sand
        if (!aqPal.isAmoled) {
            fillPaint.color = 0x36000000
            canvas.drawOval(cx - rx * 1.06f, cy + ry * 0.15f, cx + rx * 1.06f, cy + ry * 1.10f, fillPaint)
        }
        // Faceted angular Seiryu / river rock contour (looks organic, not a plain ellipse!)
        shapePath.rewind()
        shapePath.moveTo(cx - rx, cy + ry * 0.35f)
        shapePath.quadTo(cx - rx * 0.88f, cy - ry * 0.65f, cx - rx * 0.25f, cy - ry)
        shapePath.quadTo(cx + rx * 0.45f, cy - ry * 0.92f, cx + rx * 0.88f, cy - ry * 0.25f)
        shapePath.quadTo(cx + rx * 1.05f, cy + ry * 0.35f, cx + rx * 0.78f, cy + ry * 0.68f)
        shapePath.quadTo(cx, cy + ry * 0.88f, cx - rx, cy + ry * 0.35f)
        shapePath.close()
        fillPaint.color = aqPal.stoneDark
        canvas.drawPath(shapePath, fillPaint)

        // Midtone facet, sunlit top ridge highlight & delicate Seiryu quartz mineral vein!
        detailPath.rewind()
        detailPath.moveTo(cx - rx * 0.75f, cy + ry * 0.08f)
        detailPath.quadTo(cx - rx * 0.25f, cy - ry * 0.92f, cx + rx * 0.58f, cy - ry * 0.58f)
        detailPath.quadTo(cx + rx * 0.20f, cy - ry * 0.05f, cx - rx * 0.75f, cy + ry * 0.08f)
        detailPath.close()
        fillPaint.color = aqPal.stoneHi
        canvas.drawPath(detailPath, fillPaint)

        // Fine hand-inked quartz mineral vein & facet crack
        strokePaint.color = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 68 else 86)
        strokePaint.strokeWidth = 0.85f
        canvas.drawLine(cx - rx * 0.32f, cy - ry * 0.72f, cx + rx * 0.14f, cy + ry * 0.42f, strokePaint)
        canvas.drawLine(cx + rx * 0.04f, cy - ry * 0.42f, cx + rx * 0.54f, cy + ry * 0.18f, strokePaint)

        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 1.0f
        canvas.drawPath(shapePath, strokePaint)
    }

    private fun drawTaperedWoodCurve(canvas: Canvas, curveId: Int, rStart: Float, rEnd: Float, fillCol: Int) {
        for (i in 0..woodSteps) {
            val t = i.toFloat() / woodSteps.toFloat()
            val px = when (curveId) { 0 -> evalWoodMainX(t); 1 -> evalWoodUpperX(t); else -> evalWoodRootX(t) }
            val py = when (curveId) { 0 -> evalWoodMainY(t); 1 -> evalWoodUpperY(t); else -> evalWoodRootY(t) }
            val ang = when (curveId) { 0 -> evalWoodMainAng(t); 1 -> evalWoodUpperAng(t); else -> evalWoodRootAng(t) }
            val r = rStart + (rEnd - rStart) * t
            val nx = -sin(ang); val ny = cos(ang)
            woodLX[i] = px + nx * r; woodLY[i] = py + ny * r
            woodRX[i] = px - nx * r; woodRY[i] = py - ny * r
        }
        shapePath.rewind()
        shapePath.moveTo(woodLX[0], woodLY[0])
        for (i in 1..woodSteps) shapePath.lineTo(woodLX[i], woodLY[i])
        for (i in woodSteps downTo 0) shapePath.lineTo(woodRX[i], woodRY[i])
        shapePath.close()
        fillPaint.color = fillCol
        canvas.drawPath(shapePath, fillPaint)

        // Subtle sunlit upper bark highlight & hand-inked longitudinal bark grain + knot!
        detailPath.rewind()
        detailPath.moveTo(woodRX[1], woodRY[1])
        for (i in 2 until woodSteps) detailPath.lineTo(woodRX[i], woodRY[i])
        strokePaint.color = withAlpha(aqPal.woodRim, 155)
        strokePaint.strokeWidth = (rStart * 0.22f).coerceIn(1.0f, 2.6f)
        canvas.drawPath(detailPath, strokePaint)

        // Hand-inked center wood-grain striation line + subtle knot oval on main arch
        detailPath.rewind()
        for (i in 1 until woodSteps - 1) {
            val gx = (woodLX[i] * 0.62f + woodRX[i] * 0.38f)
            val gy = (woodLY[i] * 0.62f + woodRY[i] * 0.38f)
            if (i == 1) detailPath.moveTo(gx, gy) else detailPath.lineTo(gx, gy)
        }
        strokePaint.color = withAlpha(aqPal.woodDark, 145)
        strokePaint.strokeWidth = 0.9f
        canvas.drawPath(detailPath, strokePaint)
        if (curveId == 0) {
            val kx = (woodLX[5] + woodRX[5]) * 0.5f
            val ky = (woodLY[5] + woodRY[5]) * 0.5f
            val kr = (rStart * 0.28f).coerceAtLeast(2.2f)
            canvas.drawOval(kx - kr * 1.4f, ky - kr * 0.65f, kx + kr * 1.4f, ky + kr * 0.65f, strokePaint)
        }

        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 1.05f
        canvas.drawPath(shapePath, strokePaint)
    }

    private fun drawMossCushion(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        fillPaint.color = aqPal.moss
        canvas.drawOval(cx - r * 1.15f, cy - r * 0.72f, cx + r * 1.15f, cy + r * 0.72f, fillPaint)
        fillPaint.color = aqPal.mossHi
        canvas.drawOval(cx - r * 0.78f, cy - r * 0.64f, cx + r * 0.56f, cy + r * 0.08f, fillPaint)
        // Velvety hand-inked moss stipple highlights!
        fillPaint.color = withAlpha(aqPal.anubiasHi, 165)
        for (dot in -2..2) {
            val dx = cx + dot * r * 0.34f
            val dy = cy - r * (0.28f - (abs(dot) % 2) * 0.22f)
            canvas.drawCircle(dx, dy, (r * 0.075f).coerceIn(1.0f, 2.2f), fillPaint)
        }
        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 0.9f
        canvas.drawOval(cx - r * 1.15f, cy - r * 0.72f, cx + r * 1.15f, cy + r * 0.72f, strokePaint)
    }

    private fun drawCatappaLeaf(canvas: Canvas, cx: Float, cy: Float, deg: Float) {
        val rx = tankW * 0.048f
        val ry = rx * 0.44f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(deg)
        shapePath.rewind()
        shapePath.moveTo(-rx, 0f)
        shapePath.quadTo(0f, -ry, rx, 0f)
        shapePath.quadTo(0f, ry * 0.85f, -rx, 0f)
        shapePath.close()
        fillPaint.color = aqPal.catappa
        canvas.drawPath(shapePath, fillPaint)
        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 0.9f
        canvas.drawPath(shapePath, strokePaint)
        // Midrib + delicate lateral veins
        canvas.drawLine(-rx * 0.78f, 0f, rx * 0.78f, 0f, strokePaint)
        for (v in -1..1) {
            val vx = v * rx * 0.28f
            canvas.drawLine(vx, 0f, vx + rx * 0.16f, -ry * 0.42f, strokePaint)
            canvas.drawLine(vx, 0f, vx + rx * 0.16f, ry * 0.36f, strokePaint)
        }
        canvas.restore()
    }

    private fun drawAlderCone(canvas: Canvas, cx: Float, cy: Float) {
        val r = (tankW * 0.0085f).coerceIn(2.6f, 6.2f)
        fillPaint.color = aqPal.woodDark
        canvas.drawOval(cx - r * 1.25f, cy - r * 0.85f, cx + r * 1.25f, cy + r * 0.85f, fillPaint)
        strokePaint.color = aqPal.woodRim
        strokePaint.strokeWidth = 0.8f
        canvas.drawLine(cx - r * 0.5f, cy - r * 0.6f, cx - r * 0.5f, cy + r * 0.6f, strokePaint)
        canvas.drawLine(cx + r * 0.2f, cy - r * 0.65f, cx + r * 0.2f, cy + r * 0.65f, strokePaint)
    }

    // =========================================================================
    // 4 GENUINELY DISTINCT BETTA VARIETY RENDERERS (3D Articulated Spines!)
    // =========================================================================

    private fun drawArticulatedBetta(canvas: Canvas, b: BettaFish, isBatterySaver: Boolean) {
        val avgZ = b.nz[2]
        val fogAmt = depthFog(avgZ)
        val unitLen = (tankW * 0.074f).coerceIn(24f, 76f)

        val spdNormForWave = (b.speed / tankW.coerceAtLeast(1f)).coerceIn(0f, 0.35f)
        for (i in 0 until SPINE_N) {
            projX[i] = b.nx[i]
            projY[i] = b.ny[i]
            projS[i] = perspScale(b.nz[i]) // True 1.24x front -> 0.58x back perspective sizing!
        }

        for (i in 0 until SPINE_N) {
            val pIdx = if (i == 0) 0 else i - 1
            val nIdx = if (i == SPINE_N - 1) SPINE_N - 1 else i + 1
            var tx = projX[pIdx] - projX[nIdx]
            var ty = projY[pIdx] - projY[nIdx]
            val len = hypot(tx, ty)
            if (len < 0.01f) { tx = b.smoothFacing.coerceIn(-1f, 1f); ty = 0f } else { tx /= len; ty /= len }
            tangX[i] = tx; tangY[i] = ty

            // Continuous non-flipping dorsal-up normal (blends smoothly through vertical turns without snapping!)
            val sideSign = if (tx >= 0f) 1f else -1f
            val blendedSign = if (abs(tx) < 0.35f) b.smoothFacing else sideSign
            var ux = ty * blendedSign
            var uy = -abs(tx)
            val fore = (len / (bettaSegLen() * 0.72f)).coerceIn(0f, 1f)
            ux *= fore
            uy = uy * fore - (1f - fore * 0.65f)
            val uLen = hypot(ux, uy).coerceAtLeast(0.001f)
            upX[i] = ux / uLen; upY[i] = uy / uLen
        }

        // Apply buttery-smooth continuous traveling S-wave curvature perpendicular to the spine (head stays steady, tail flows!)
        for (i in 2 until SPINE_N) {
            val frac = (i - 1).toFloat() / (SPINE_N - 2).toFloat()
            val amp = unitLen * (0.045f + spdNormForWave * 0.16f) * frac * frac * projS[i]
            val wave = sin(b.swimPhase - i * 0.54f) * amp
            projX[i] += upX[i] * wave * 0.42f
            projY[i] += upY[i] * wave * 0.42f
        }

        val spdNorm = b.speed / tankW.coerceAtLeast(1f)
        val billow = (1.16f - (spdNorm * 0.9f).coerceAtMost(0.32f)) + b.flare * 0.28f
        val veilAlpha = if (aqPal.isAmoled) 186 else 192
        val inShaft = isInLightShaft(b.nx[2])
        val sunBoost = if (inShaft) (if (aqPal.isNight) 0.16f else 0.26f) else 0f
        val finBaseCol = withAlpha(TimeOfDayPalette.lerpColor(b.finBase, aqPal.fogColor, fogAmt), veilAlpha)
        val finMidCol = withAlpha(TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.finMid, aqPal.lampGlow, sunBoost * 0.55f), aqPal.fogColor, fogAmt), veilAlpha - 10)
        val finTipCol = withAlpha(TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.finTip, aqPal.lampGlow, sunBoost), aqPal.fogColor, fogAmt), veilAlpha + 14)
        val bodyCol = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.bodyCol, aqPal.lampGlow, sunBoost * 0.45f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val bodyHiCol = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.bodyHi, aqPal.lampGlow, sunBoost * 0.85f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val spotCol = TimeOfDayPalette.lerpColor(b.spotCol, aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val rimLineCol = withAlpha(TimeOfDayPalette.lerpColor(b.finTip, aqPal.fogColor, fogAmt * 0.5f), if (aqPal.isAmoled) 155 else if (inShaft) 142 else 102)

        // Variety-specific fin dimensions!
        val dorsalScale = when (b.variety) {
            BettaVariety.HALFMOON -> 1.18f
            BettaVariety.CROWNTAIL -> 1.05f
            BettaVariety.DUMBO_VEIL -> 0.96f
            BettaVariety.PLAKAT -> 0.56f
        }
        val analScale = when (b.variety) {
            BettaVariety.HALFMOON -> 1.15f
            BettaVariety.CROWNTAIL -> 1.06f
            BettaVariety.DUMBO_VEIL -> 1.10f
            BettaVariety.PLAKAT -> 0.52f
        }

        // 1. DORSAL FIN (Distinct per variety: rounded Halfmoon sail / spiky Crowntail comb / sleek Plakat!)
        for (i in 2..7) {
            val frac = (i - 2) / 5f
            val h = unitLen * (0.24f + sin(frac * PI.toFloat() * 0.88f) * 0.38f) * dorsalScale * billow * projS[i]
            val rip = sin(b.swimPhase * 0.85f - i * 0.68f) * (unitLen * 0.050f) * projS[i]
            outX[i] = projX[i] + upX[i] * (h + rip * 0.35f) - tangX[i] * (unitLen * 0.13f * frac * projS[i] - rip * 0.45f)
            outY[i] = projY[i] + upY[i] * (h + rip * 0.35f) - tangY[i] * (unitLen * 0.13f * frac * projS[i] - rip * 0.45f)
        }
        drawVarietyEdgeFin(canvas, 2, 7, isUpper = true, b.variety, unitLen, finMidCol, finTipCol, rimLineCol)

        // 2. ANAL FIN (Draped veil / Crowntail spikes / crisp pointed Plakat!)
        for (i in 2..7) {
            val frac = (i - 2) / 5f
            val h = unitLen * (0.26f + sin(frac * PI.toFloat() * 0.85f) * 0.40f) * analScale * billow * projS[i]
            val rip = cos(b.swimPhase * 0.82f - i * 0.64f) * (unitLen * 0.054f) * projS[i]
            outX[i] = projX[i] - upX[i] * (h + rip * 0.35f) - tangX[i] * (unitLen * 0.14f * frac * projS[i] - rip * 0.45f)
            outY[i] = projY[i] - upY[i] * (h + rip * 0.35f) - tangY[i] * (unitLen * 0.14f * frac * projS[i] - rip * 0.45f)
        }
        drawVarietyEdgeFin(canvas, 2, 7, isUpper = false, b.variety, unitLen, finMidCol, finTipCol, rimLineCol)

        // 3. CAUDAL TAIL FIN (DRAMATICALLY different per Betta variety!)
        drawVarietyCaudalTail(canvas, b, unitLen, billow, finBaseCol, finMidCol, finTipCol, isBatterySaver)

        // 4. SCULPTED CURVED TORSO around spine 0..7 (+ Koi Plakat calico blotches!)
        val bodyChub = if (b.variety == BettaVariety.PLAKAT) 1.14f else 1.0f
        for (i in 0..7) {
            val r = unitLen * bodyRadii[i] * bodyChub * projS[i]
            topEdgeX[i] = projX[i] + upX[i] * r
            topEdgeY[i] = projY[i] + upY[i] * r
            botEdgeX[i] = projX[i] - upX[i] * r
            botEdgeY[i] = projY[i] - upY[i] * r
        }
        bodyPath.rewind()
        bodyPath.moveTo(projX[0] + tangX[0] * unitLen * 0.075f * projS[0], projY[0] + tangY[0] * unitLen * 0.075f * projS[0])
        for (i in 0..7) bodyPath.lineTo(topEdgeX[i], topEdgeY[i])
        for (i in 7 downTo 0) bodyPath.lineTo(botEdgeX[i], botEdgeY[i])
        bodyPath.close()
        fillPaint.color = bodyCol
        canvas.drawPath(bodyPath, fillPaint)

        // Calico Koi patches for PLAKAT (or metallic scale shimmer for Halfmoon/Crowntail!)
        if (b.variety == BettaVariety.PLAKAT) {
            fillPaint.color = spotCol
            canvas.drawCircle(projX[2], projY[2] + upY[2] * unitLen * 0.03f * projS[2], unitLen * 0.075f * projS[2], fillPaint)
            canvas.drawCircle(projX[4], projY[4] - upY[4] * unitLen * 0.02f * projS[4], unitLen * 0.062f * projS[4], fillPaint)
        }
        detailPath.rewind()
        detailPath.moveTo(topEdgeX[1], topEdgeY[1])
        for (i in 2..6) detailPath.lineTo(topEdgeX[i], topEdgeY[i])
        // Subtle twilight/night moonlight LED iridescence shimmer along the Betta's metallic dorsal scales!
        val moonGlint = if (aqPal.isNight || aqPal.isAmoled) (0.5f + 0.5f * sin(simTime * 2.2f + b.swimPhase * 0.4f)) else 0f
        val hiColor = if (moonGlint > 0f) TimeOfDayPalette.lerpColor(bodyHiCol, aqPal.lampGlow, moonGlint * 0.42f) else bodyHiCol
        strokePaint.color = withAlpha(hiColor, if (moonGlint > 0f) 225 else 195)
        strokePaint.strokeWidth = (unitLen * 0.072f).coerceIn(1.5f, 4.0f)
        canvas.drawPath(detailPath, strokePaint)

        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 1.10f
        canvas.drawPath(bodyPath, strokePaint)

        // 5. VENTRAL RIBBONS & PECTORAL FINS (Undulating silk ribbons + luminous Dumbo butterfly wings!)
        val pecFlut = sin(b.pecPhase) * (unitLen * 0.095f) * projS[2]
        val ventLag = sin(b.swimPhase * 0.85f - 1.3f) * (unitLen * 0.065f) * projS[3]
        detailPath.rewind()
        detailPath.moveTo(projX[2] - upX[2] * unitLen * 0.11f * projS[2], projY[2] - upY[2] * unitLen * 0.11f * projS[2])
        val ventScale = if (b.variety == BettaVariety.PLAKAT) 0.58f else 1.0f
        detailPath.quadTo(
            projX[3] - upX[3] * unitLen * 0.28f * ventScale * projS[3] - tangX[3] * ventLag * 0.5f,
            projY[3] - upY[3] * unitLen * 0.28f * ventScale * projS[3] - tangY[3] * ventLag * 0.5f,
            projX[4] - upX[4] * unitLen * 0.36f * ventScale * projS[4] - tangX[4] * (unitLen * 0.06f + ventLag),
            projY[4] - upY[4] * unitLen * 0.36f * ventScale * projS[4] - tangY[4] * (unitLen * 0.06f + ventLag)
        )
        strokePaint.color = finTipCol
        strokePaint.strokeWidth = (unitLen * 0.048f * projS[2]).coerceIn(1.2f, 2.8f)
        canvas.drawPath(detailPath, strokePaint)

        if (b.variety == BettaVariety.DUMBO_VEIL) {
            // Iconic hyper-enlarged ruffled Dumbo "Elephant Ear" butterfly-wing pectorals
            // Built cleanly in orthonormal (tang, up) basis with smooth 2-stage traveling silk wave (zero stutter!)
            val earLen = unitLen * 0.38f * projS[2]
            val earW = unitLen * 0.25f * projS[2]
            val rootWave = sin(b.pecPhase) * earW * 0.42f
            val tipWave = sin(b.pecPhase - 0.88f) * earW * 0.56f
            val sweepBack = cos(b.pecPhase) * earLen * 0.12f
            val bx = projX[2]; val by = projY[2]
            val fx = tangX[2]; val fy = tangY[2]
            val ux = upX[2]; val uy = upY[2]

            veilPath.rewind()
            veilPath.moveTo(bx - ux * (unitLen * 0.02f * projS[2]), by - uy * (unitLen * 0.02f * projS[2]))
            veilPath.cubicTo(
                bx - fx * (earLen * 0.35f + sweepBack * 0.4f) + ux * (earW * 0.55f + rootWave),
                by - fy * (earLen * 0.35f + sweepBack * 0.4f) + uy * (earW * 0.55f + rootWave),
                bx - fx * (earLen * 1.05f + sweepBack) + ux * (earW * 0.15f + tipWave),
                by - fy * (earLen * 1.05f + sweepBack) + uy * (earW * 0.15f + tipWave),
                bx - fx * (earLen * 0.82f + sweepBack * 0.7f) - ux * (earW * 0.85f - tipWave * 0.65f),
                by - fy * (earLen * 0.82f + sweepBack * 0.7f) - uy * (earW * 0.85f - tipWave * 0.65f)
            )
            veilPath.quadTo(
                bx - fx * (earLen * 0.22f) - ux * (earW * 0.58f - rootWave * 0.3f),
                by - fy * (earLen * 0.22f) - uy * (earW * 0.58f - rootWave * 0.3f),
                bx - ux * (unitLen * 0.02f * projS[2]), by - uy * (unitLen * 0.02f * projS[2])
            )
            veilPath.close()
            fillPaint.color = withAlpha(spotCol, 175) // Luminous ivory-white ruffled Dumbo ear!
            canvas.drawPath(veilPath, fillPaint)
            strokePaint.color = withAlpha(finTipCol, 165)
            strokePaint.strokeWidth = 1.1f
            canvas.drawPath(veilPath, strokePaint)
        } else {
            val pecR = unitLen * (if (b.vz < -0.04f) 0.18f else 0.13f) * projS[2]
            fillPaint.color = 0x4EFFFFFF
            canvas.drawOval(
                projX[2] - pecR + pecFlut * 0.25f,
                projY[2] + pecFlut * 0.30f - pecR * 0.45f,
                projX[2] + pecR + pecFlut * 0.25f,
                projY[2] + pecFlut * 0.30f + pecR * 0.55f,
                fillPaint
            )
        }

        // 5B. Flaring Operculum Gill-Beard Collar when crossing paths with another Betta or escaping!
        if (b.flare > 0.22f) {
            val beardR = unitLen * (0.09f + b.flare * 0.06f) * projS[1]
            fillPaint.color = withAlpha(spotCol, (b.flare * 215f).toInt().coerceIn(45, 225))
            canvas.drawCircle(
                projX[1] - upX[1] * unitLen * 0.085f * projS[1],
                projY[1] - upY[1] * unitLen * 0.085f * projS[1],
                beardR,
                fillPaint
            )
        }

        // 6. Crisp Expressive Eye
        if (b.vz < 0.16f) {
            val ex = projX[1] + tangX[1] * unitLen * 0.036f * projS[1] + upX[1] * unitLen * 0.032f * projS[1]
            val ey = projY[1] + tangY[1] * unitLen * 0.036f * projS[1] + upY[1] * unitLen * 0.032f * projS[1]
            val er = (unitLen * 0.048f * projS[1]).coerceIn(1.6f, 4.2f)
            fillPaint.color = 0xFF0C1216.toInt()
            canvas.drawCircle(ex, ey, er, fillPaint)
            fillPaint.color = 0xE6FFFFFF.toInt()
            canvas.drawCircle(ex + er * 0.28f, ey - er * 0.28f, er * 0.34f, fillPaint)
        }
    }

    private fun drawVarietyEdgeFin(
        canvas: Canvas,
        startI: Int,
        endI: Int,
        isUpper: Boolean,
        variety: BettaVariety,
        unitLen: Float,
        fillCol: Int,
        tipCol: Int,
        rimCol: Int
    ) {
        val sign = if (isUpper) 1f else -1f
        veilPath.rewind()
        veilPath.moveTo(projX[startI] + sign * upX[startI] * unitLen * 0.09f * projS[startI], projY[startI] + sign * upY[startI] * unitLen * 0.09f * projS[startI])
        if (variety == BettaVariety.CROWNTAIL) {
            // Show-grade Lace Crowntail: graceful curved concave crescent scallops (NO jagged zig-zags!)
            for (i in startI..endI) {
                val baseX = projX[i] + sign * upX[i] * unitLen * 0.06f * projS[i]
                val baseY = projY[i] + sign * upY[i] * unitLen * 0.06f * projS[i]
                // Gently swept backward lace tip
                val tipX = baseX + (outX[i] - baseX) * 1.12f - tangX[i] * unitLen * 0.045f * projS[i]
                val tipY = baseY + (outY[i] - baseY) * 1.12f - tangY[i] * unitLen * 0.045f * projS[i]
                if (i == startI) {
                    veilPath.quadTo((baseX + tipX) * 0.5f, (baseY + tipY) * 0.5f, tipX, tipY)
                } else {
                    val prevBaseX = projX[i - 1] + sign * upX[i - 1] * unitLen * 0.06f * projS[i - 1]
                    val prevBaseY = projY[i - 1] + sign * upY[i - 1] * unitLen * 0.06f * projS[i - 1]
                    val midBaseX = (prevBaseX + baseX) * 0.5f
                    val midBaseY = (prevBaseY + baseY) * 0.5f
                    val midOutX = (outX[i - 1] + outX[i]) * 0.5f
                    val midOutY = (outY[i - 1] + outY[i]) * 0.5f
                    // Smooth concave Victorian-lace arch curving inward between crown rays!
                    val archCtrlX = midBaseX + (midOutX - midBaseX) * 0.44f
                    val archCtrlY = midBaseY + (midOutY - midBaseY) * 0.44f
                    veilPath.quadTo(archCtrlX, archCtrlY, tipX, tipY)
                }
            }
        } else {
            veilPath.lineTo(outX[startI], outY[startI])
            for (i in (startI + 1)..endI) {
                veilPath.quadTo(outX[i - 1], outY[i - 1], (outX[i - 1] + outX[i]) * 0.5f, (outY[i - 1] + outY[i]) * 0.5f)
            }
            veilPath.lineTo(outX[endI], outY[endI])
        }
        veilPath.lineTo(projX[endI] + sign * upX[endI] * unitLen * 0.035f * projS[endI], projY[endI] + sign * upY[endI] * unitLen * 0.035f * projS[endI])
        veilPath.close()
        fillPaint.color = fillCol
        canvas.drawPath(veilPath, fillPaint)
        // Luminous backlit inner silk highlight wash along fin core (all varieties, including Crowntail!)
        detailPath.rewind()
        for (i in startI..endI) {
            val mx = projX[i] + (outX[i] - projX[i]) * 0.58f
            val my = projY[i] + (outY[i] - projY[i]) * 0.58f
            if (i == startI) detailPath.moveTo(mx, my) else detailPath.lineTo(mx, my)
        }
        strokePaint.color = withAlpha(tipCol, if (variety == BettaVariety.CROWNTAIL) 82 else 95)
        strokePaint.strokeWidth = (unitLen * 0.085f).coerceIn(1.6f, 4.8f)
        canvas.drawPath(detailPath, strokePaint)

        strokePaint.color = if (variety == BettaVariety.CROWNTAIL) withAlpha(tipCol, 175) else rimCol
        strokePaint.strokeWidth = if (variety == BettaVariety.CROWNTAIL) 1.05f else 0.95f
        canvas.drawPath(veilPath, strokePaint)
    }

    private fun drawVarietyCaudalTail(
        canvas: Canvas,
        b: BettaFish,
        unitLen: Float,
        billow: Float,
        finBaseCol: Int,
        finMidCol: Int,
        finTipCol: Int,
        isBatterySaver: Boolean
    ) {
        val tbX = projX[6]; val tbY = projY[6]; val tbS = projS[6]
        val tmX = projX[9]; val tmY = projY[9]
        val ttX = projX[11]; val ttY = projY[11]
        val tdX = ttX - tbX; val tdY = ttY - tbY
        val tSpread = hypot(tdX, tdY)
        val dirX = if (tSpread > 0.5f) tdX / tSpread else -tangX[6]
        val dirY = if (tSpread > 0.5f) tdY / tSpread else -tangY[6]
        val nuX = upX[9]; val nuY = upY[9]
        // Secondary silk-tail phase lag so caudal veil trails torso swing organically like wet chiffon!
        val silkLag = sin(b.swimPhase * 0.92f - 2.35f) * unitLen * 0.075f * tbS
        val lagX = nuX * silkLag
        val lagY = nuY * silkLag

        when (b.variety) {
            BettaVariety.CROWNTAIL -> {
                // Show-Grade Double-Ray Lace Crowntail:
                // Smooth concave-scalloped translucent silk veil + curved flowing gossamer crown filaments (ZERO rigid spikes!)
                val ext = max(unitLen * 0.44f * tbS, tSpread * 1.42f)
                val fanSpan = unitLen * 0.52f * billow * tbS
                val rays = 8

                // 1. Flowing concave-scalloped silk webbing fan
                veilPath.rewind()
                veilPath.moveTo(tbX + upX[6] * unitLen * 0.055f * tbS, tbY + upY[6] * unitLen * 0.055f * tbS)
                var prevX = 0f; var prevY = 0f
                for (r in 0 until rays) {
                    val f = (r / (rays - 1f)) * 2f - 1f // -1..+1
                    val rayRipple = sin(b.swimPhase * 0.88f - 1.95f - r * 0.42f) * unitLen * 0.052f * tbS
                    val arcEnv = 1.06f - f * f * 0.20f
                    val rx = tbX + dirX * (ext * arcEnv) + nuX * (fanSpan * f + rayRipple) + lagX * 0.7f
                    val ry = tbY + dirY * (ext * arcEnv) + nuY * (fanSpan * f + rayRipple) + lagY * 0.7f
                    if (r == 0) {
                        veilPath.quadTo(tmX + nuX * fanSpan * (-0.82f), tmY + nuY * fanSpan * (-0.82f), rx, ry)
                    } else {
                        val fm = ((r - 0.5f) / (rays - 1f)) * 2f - 1f
                        // Graceful concave crescent scallop arch pulled softly inward between rays!
                        val scallopLen = ext * (0.66f - fm * fm * 0.14f)
                        val ctrlX = tbX + dirX * scallopLen + nuX * (fanSpan * fm * 0.80f) + lagX * 0.45f
                        val ctrlY = tbY + dirY * scallopLen + nuY * (fanSpan * fm * 0.80f) + lagY * 0.45f
                        veilPath.quadTo(ctrlX, ctrlY, rx, ry)
                    }
                    prevX = rx; prevY = ry
                }
                veilPath.quadTo(tmX + nuX * fanSpan * 0.82f, tmY + nuY * fanSpan * 0.82f, tbX - upX[6] * unitLen * 0.055f * tbS, tbY - upY[6] * unitLen * 0.055f * tbS)
                veilPath.close()

                fillPaint.color = finBaseCol
                canvas.drawPath(veilPath, fillPaint)

                // Soft glowing inner translucent rose/magenta silk wash
                detailPath.rewind()
                detailPath.moveTo(tbX + upX[6] * unitLen * 0.04f * tbS, tbY + upY[6] * unitLen * 0.04f * tbS)
                detailPath.cubicTo(
                    tmX + nuX * fanSpan * 0.82f, tmY + nuY * fanSpan * 0.82f,
                    tbX + dirX * ext * 0.72f + nuX * fanSpan * 0.62f + lagX * 0.5f,
                    tbY + dirY * ext * 0.72f + nuY * fanSpan * 0.62f + lagY * 0.5f,
                    tbX + dirX * ext * 0.78f + lagX * 0.6f, tbY + dirY * ext * 0.78f + lagY * 0.6f
                )
                detailPath.cubicTo(
                    tbX + dirX * ext * 0.72f - nuX * fanSpan * 0.62f + lagX * 0.5f,
                    tbY + dirY * ext * 0.72f - nuY * fanSpan * 0.62f + lagY * 0.5f,
                    tmX - nuX * fanSpan * 0.82f, tmY - nuY * fanSpan * 0.82f,
                    tbX - upX[6] * unitLen * 0.04f * tbS, tbY - upY[6] * unitLen * 0.04f * tbS
                )
                detailPath.close()
                fillPaint.color = withAlpha(finMidCol, 145)
                canvas.drawPath(detailPath, fillPaint)

                // Delicate luminous scalloped lace rim
                strokePaint.color = withAlpha(finTipCol, 165)
                strokePaint.strokeWidth = (unitLen * 0.030f).coerceIn(0.95f, 1.85f)
                canvas.drawPath(veilPath, strokePaint)

                // 2. Graceful Curved Flowing Crown-Ray Filaments (smooth quadTo arcs trailing with silk lag!)
                if (!isBatterySaver) {
                    strokePaint.color = withAlpha(finTipCol, 195)
                    strokePaint.strokeWidth = (unitLen * 0.026f).coerceIn(0.85f, 1.65f)
                    for (r in 0 until rays) {
                        val f = (r / (rays - 1f)) * 2f - 1f
                        val rayRipple = sin(b.swimPhase * 0.88f - 1.95f - r * 0.42f) * unitLen * 0.062f * tbS
                        val arcEnv = 1.15f - f * f * 0.20f
                        val midX = tmX + nuX * (fanSpan * f * 0.60f)
                        val midY = tmY + nuY * (fanSpan * f * 0.60f)
                        val tipX = tbX + dirX * (ext * arcEnv) + nuX * (fanSpan * f * 1.03f + rayRipple) + lagX * 0.85f
                        val tipY = tbY + dirY * (ext * arcEnv) + nuY * (fanSpan * f * 1.03f + rayRipple) + lagY * 0.85f
                        detailPath.rewind()
                        detailPath.moveTo(tbX, tbY)
                        detailPath.quadTo(midX, midY, tipX, tipY)
                        canvas.drawPath(detailPath, strokePaint)
                    }
                }
                if (prevX != prevY) Unit
            }
            BettaVariety.DUMBO_VEIL -> {
                // Long graceful asymmetric drooping pointed Veiltail!
                val ext = max(unitLen * 0.54f * tbS, tSpread * 1.62f)
                val fanSpan = unitLen * 0.34f * billow * tbS
                val endX = tbX + dirX * ext + lagX * 0.85f
                val endY = tbY + dirY * ext + unitLen * 0.16f * tbS + lagY * 0.85f // Natural graceful downward veil drape!
                veilPath.rewind()
                veilPath.moveTo(tbX + upX[6] * unitLen * 0.05f * tbS, tbY + upY[6] * unitLen * 0.05f * tbS)
                veilPath.cubicTo(
                    tmX + nuX * fanSpan * 1.10f, tmY + nuY * fanSpan * 1.10f,
                    endX + nuX * fanSpan * 0.55f, endY + nuY * fanSpan * 0.55f,
                    endX + dirX * unitLen * 0.14f * tbS, endY + unitLen * 0.08f * tbS
                )
                veilPath.cubicTo(
                    endX - nuX * fanSpan * 0.95f, endY - nuY * fanSpan * 0.95f,
                    tmX - nuX * fanSpan * 1.15f, tmY - nuY * fanSpan * 1.15f,
                    tbX - upX[6] * unitLen * 0.05f * tbS, tbY - upY[6] * unitLen * 0.05f * tbS
                )
                veilPath.close()
                fillPaint.color = finMidCol
                canvas.drawPath(veilPath, fillPaint)
                strokePaint.color = finTipCol
                strokePaint.strokeWidth = (unitLen * 0.044f).coerceIn(1.1f, 2.4f)
                canvas.drawPath(veilPath, strokePaint)
            }
            BettaVariety.PLAKAT -> {
                // Crisp, compact, rounded athletic wild-type fighter spade/D-fan!
                val ext = max(unitLen * 0.24f * tbS, tSpread * 0.85f)
                val fanSpan = unitLen * 0.28f * billow * tbS
                val endX = tbX + dirX * ext
                val endY = tbY + dirY * ext
                veilPath.rewind()
                veilPath.moveTo(tbX + upX[6] * unitLen * 0.055f * tbS, tbY + upY[6] * unitLen * 0.055f * tbS)
                veilPath.cubicTo(
                    tbX + dirX * ext * 0.55f + nuX * fanSpan * 1.15f, tbY + dirY * ext * 0.55f + nuY * fanSpan * 1.15f,
                    endX + nuX * fanSpan * 0.72f, endY + nuY * fanSpan * 0.72f,
                    endX + dirX * unitLen * 0.05f * tbS, endY + dirY * unitLen * 0.05f * tbS
                )
                veilPath.cubicTo(
                    endX - nuX * fanSpan * 0.72f, endY - nuY * fanSpan * 0.72f,
                    tbX + dirX * ext * 0.55f - nuX * fanSpan * 1.15f, tbY + dirY * ext * 0.55f - nuY * fanSpan * 1.15f,
                    tbX - upX[6] * unitLen * 0.055f * tbS, tbY - upY[6] * unitLen * 0.055f * tbS
                )
                veilPath.close()
                fillPaint.color = finBaseCol
                canvas.drawPath(veilPath, fillPaint)
                strokePaint.color = finTipCol
                strokePaint.strokeWidth = (unitLen * 0.045f).coerceIn(1.2f, 2.5f)
                canvas.drawPath(veilPath, strokePaint)
            }
            BettaVariety.HALFMOON -> {
                // Sweeping 180° Symmetrical D-Fan Halfmoon with delicate pleated rays!
                val ext = max(unitLen * 0.42f * tbS, tSpread * 1.40f)
                val fanSpan = unitLen * 0.56f * billow * tbS
                val endX = tbX + dirX * ext + lagX
                val endY = tbY + dirY * ext + lagY
                veilPath.rewind()
                veilPath.moveTo(tbX + upX[6] * unitLen * 0.06f * tbS, tbY + upY[6] * unitLen * 0.06f * tbS)
                veilPath.cubicTo(
                    tmX + nuX * fanSpan * 1.24f, tmY + nuY * fanSpan * 1.24f,
                    endX + nuX * fanSpan * 0.96f, endY + nuY * fanSpan * 0.96f,
                    endX + dirX * unitLen * 0.11f * tbS, endY + dirY * unitLen * 0.11f * tbS
                )
                veilPath.cubicTo(
                    endX - nuX * fanSpan * 0.96f, endY - nuY * fanSpan * 0.96f,
                    tmX - nuX * fanSpan * 1.24f, tmY - nuY * fanSpan * 1.24f,
                    tbX - upX[6] * unitLen * 0.06f * tbS, tbY - upY[6] * unitLen * 0.06f * tbS
                )
                veilPath.close()
                fillPaint.color = finBaseCol
                canvas.drawPath(veilPath, fillPaint)
                strokePaint.color = finTipCol
                strokePaint.strokeWidth = (unitLen * 0.052f).coerceIn(1.3f, 2.8f)
                canvas.drawPath(veilPath, strokePaint)
                if (!isBatterySaver) {
                    strokePaint.color = 0x3AFFFFFF
                    strokePaint.strokeWidth = 0.85f
                    for (r in -3..3) {
                        val f = r / 3f
                        detailPath.rewind()
                        detailPath.moveTo(tbX, tbY)
                        detailPath.quadTo(
                            tmX + nuX * fanSpan * 0.78f * f, tmY + nuY * fanSpan * 0.78f * f,
                            endX + nuX * fanSpan * 0.84f * f + dirX * (1f - abs(f)) * unitLen * 0.06f,
                            endY + nuY * fanSpan * 0.84f * f + dirY * (1f - abs(f)) * unitLen * 0.06f
                        )
                        canvas.drawPath(detailPath, strokePaint)
                    }
                }
            }
        }
    }

    // =========================================================================
    // UNIQUE SOUTHEAST ASIAN BIOTOPE COMPANION FISH RENDERERS (3D Depth-Sorted!)
    // =========================================================================

    /**
     * Rotating Nano Shoal Renderer (never crowds the tank — 4 sleek nano fish!):
     * - HARLEQUIN_RASBORA: Coppery-rose body + velvet-black rear triangular wedge
     * - CARDINAL_TETRA: Iridescent electric-cyan neon dorsal stripe + blazing ruby lower band
     * - CELESTIAL_PEARL_DANIO ("Galaxy Rasbora"): Sapphire-slate body with pearlescent gold stars & crimson striped fins!
     */
    private fun drawHarlequinRasbora(canvas: Canvas, r: HarlequinRasbora) {
        val sc = (tankW * 0.0022f).coerceIn(0.75f, 2.25f) * perspScale(r.z)
        val fog = depthFog(r.z)
        val sunBoost = if (isInLightShaft(r.x)) (if (aqPal.isNight) 0.14f else 0.28f) else 0f
        val wag = sin(r.phase) * 2.1f * sc
        val bodyFlex = sin(r.phase - 0.8f) * 0.75f * sc
        val facingRight = r.smoothFacing >= 0f

        canvas.save()
        canvas.translate(r.x, r.y)
        if (!facingRight) canvas.scale(-1f, 1f)
        canvas.rotate(r.smoothPitch)

        when (activeShoalSpecies) {
            ShoalSpecies.CARDINAL_TETRA -> {
                val neonCyan = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFF22EEFF.toInt(), aqPal.lampGlow, sunBoost * 0.5f), aqPal.fogColor, fog * 0.55f) or (0xFF shl 24)
                val cardinalRed = TimeOfDayPalette.lerpColor(0xFFEE2E3C.toInt(), aqPal.fogColor, fog * 0.75f) or (0xFF shl 24)
                val silverBack = TimeOfDayPalette.lerpColor(0xFF9AC4D0.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFDFF6FF.toInt(), aqPal.fogColor, fog), 148)

                fillPaint.color = finCol
                strokePaint.color = withAlpha(aqPal.contour, 120)
                strokePaint.strokeWidth = 0.68f
                shapePath.rewind()
                shapePath.moveTo(0.8f * sc, -3.2f * sc)
                shapePath.quadTo(-2.0f * sc, -8.2f * sc, -5.0f * sc, -2.6f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                shapePath.rewind()
                shapePath.moveTo(-9.2f * sc, bodyFlex)
                shapePath.lineTo(-15.8f * sc, -4.4f * sc + wag)
                shapePath.lineTo(-12.4f * sc, wag * 0.35f)
                shapePath.lineTo(-15.8f * sc, 4.4f * sc + wag)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                // Sleek Cardinal Tetra torpedo silhouette
                bodyPath.rewind()
                bodyPath.moveTo(10.8f * sc, 0f)
                bodyPath.quadTo(2.0f * sc, -4.4f * sc, -9.6f * sc, -1.0f * sc + bodyFlex)
                bodyPath.lineTo(-9.6f * sc, 1.2f * sc + bodyFlex)
                bodyPath.quadTo(2.0f * sc, 4.4f * sc, 10.8f * sc, 0f)
                bodyPath.close()
                fillPaint.color = silverBack
                canvas.drawPath(bodyPath, fillPaint)

                // Blazing full-length Ruby-Crimson lower half
                detailPath.rewind()
                detailPath.moveTo(6.5f * sc, 0.2f * sc)
                detailPath.lineTo(-9.4f * sc, 0.2f * sc + bodyFlex)
                detailPath.lineTo(-9.4f * sc, 1.2f * sc + bodyFlex)
                detailPath.quadTo(1.5f * sc, 4.2f * sc, 6.5f * sc, 0.2f * sc)
                detailPath.close()
                fillPaint.color = cardinalRed
                canvas.drawPath(detailPath, fillPaint)

                // Iconic glowing electric-cyan neon dorsal stripe (+ delicate moonlight iridescence glow at night!)
                if (aqPal.isNight || aqPal.isAmoled) {
                    strokePaint.color = withAlpha(neonCyan, 72)
                    strokePaint.strokeWidth = (5.0f * sc).coerceIn(3.0f, 8.0f)
                    canvas.drawLine(8.2f * sc, -0.6f * sc, -8.2f * sc, -0.4f * sc + bodyFlex, strokePaint)
                }
                strokePaint.color = neonCyan
                strokePaint.strokeWidth = (2.2f * sc).coerceIn(1.4f, 4.2f)
                canvas.drawLine(8.2f * sc, -0.6f * sc, -8.2f * sc, -0.4f * sc + bodyFlex, strokePaint)

                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.72f
                canvas.drawPath(bodyPath, strokePaint)

                fillPaint.color = neonCyan
                canvas.drawCircle(6.6f * sc, -0.8f * sc, 1.45f * sc, fillPaint)
                fillPaint.color = 0xFF0A1016.toInt()
                canvas.drawCircle(6.8f * sc, -0.8f * sc, 0.85f * sc, fillPaint)
            }
            ShoalSpecies.CELESTIAL_PEARL_DANIO -> {
                // "Galaxy Rasbora": Deep slate-sapphire body dusted with pearlescent gold stars + coral-striped fins!
                val navyBody = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFF2E4968.toInt(), aqPal.lampGlow, sunBoost * 0.4f), aqPal.fogColor, fog) or (0xFF shl 24)
                val pearlGold = TimeOfDayPalette.lerpColor(0xFFFFE6A0.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
                val coralFin = TimeOfDayPalette.lerpColor(0xFFEF5B44.toInt(), aqPal.fogColor, fog * 0.7f) or (0xFF shl 24)

                // Vivid coral-crimson dorsal, anal & forked caudal fins with dark racing bars!
                fillPaint.color = withAlpha(coralFin, 215)
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.72f
                shapePath.rewind()
                shapePath.moveTo(0.6f * sc, -3.6f * sc)
                shapePath.quadTo(-2.4f * sc, -9.2f * sc, -5.8f * sc, -2.8f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                shapePath.rewind()
                shapePath.moveTo(-8.8f * sc, bodyFlex)
                shapePath.lineTo(-15.2f * sc, -4.8f * sc + wag)
                shapePath.lineTo(-11.8f * sc, wag * 0.35f)
                shapePath.lineTo(-15.2f * sc, 4.8f * sc + wag)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                // Plump streamlined sapphire body
                bodyPath.rewind()
                bodyPath.moveTo(10.0f * sc, 0f)
                bodyPath.quadTo(2.0f * sc, -5.2f * sc, -9.0f * sc, -1.2f * sc + bodyFlex)
                bodyPath.lineTo(-9.0f * sc, 1.4f * sc + bodyFlex)
                bodyPath.quadTo(2.0f * sc, 5.0f * sc, 10.0f * sc, 0f)
                bodyPath.close()
                fillPaint.color = navyBody
                canvas.drawPath(bodyPath, fillPaint)

                // Warm rose-orange throat & belly blush
                fillPaint.color = withAlpha(coralFin, 165)
                canvas.drawOval(0.5f * sc, 1.0f * sc, 7.6f * sc, 4.0f * sc, fillPaint)

                // Shimmering Constellation of Pearlescent Gold Galaxy Dots!
                fillPaint.color = pearlGold
                canvas.drawCircle(2.2f * sc, -1.6f * sc, 0.85f * sc, fillPaint)
                canvas.drawCircle(-1.0f * sc, -0.4f * sc, 0.85f * sc, fillPaint)
                canvas.drawCircle(-4.2f * sc, -1.2f * sc + bodyFlex * 0.5f, 0.80f * sc, fillPaint)
                canvas.drawCircle(-2.6f * sc, 1.4f * sc, 0.78f * sc, fillPaint)
                canvas.drawCircle(-6.2f * sc, 0.4f * sc + bodyFlex * 0.7f, 0.75f * sc, fillPaint)

                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.78f
                canvas.drawPath(bodyPath, strokePaint)

                fillPaint.color = pearlGold
                canvas.drawCircle(6.2f * sc, -0.9f * sc, 1.55f * sc, fillPaint)
                fillPaint.color = 0xFF0E1014.toInt()
                canvas.drawCircle(6.4f * sc, -0.9f * sc, 0.90f * sc, fillPaint)
            }
            ShoalSpecies.RUMMY_NOSE_TETRA -> {
                // Iconic Rummy-Nose Tetra: translucent silver torpedo + glowing ruby-crimson nose + checkered black & white tail!
                val silverBody = withAlpha(TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFFDCEAEF.toInt(), aqPal.lampGlow, sunBoost * 0.45f), aqPal.fogColor, fog), 215)
                val rubyNose = TimeOfDayPalette.lerpColor(0xFFEE2C34.toInt(), aqPal.fogColor, fog * 0.55f) or (0xFF shl 24)
                val tailWhite = TimeOfDayPalette.lerpColor(0xFFF6F9FC.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
                val tailInk = TimeOfDayPalette.lerpColor(0xFF151820.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)

                // Translucent dorsal fin
                fillPaint.color = withAlpha(tailWhite, 145)
                strokePaint.color = withAlpha(aqPal.contour, 125)
                strokePaint.strokeWidth = 0.68f
                shapePath.rewind()
                shapePath.moveTo(0.8f * sc, -3.5f * sc)
                shapePath.quadTo(-2.0f * sc, -8.5f * sc, -5.0f * sc, -2.8f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                // Bold Black-and-White Checkered Zebra Forked Tail!
                shapePath.rewind()
                shapePath.moveTo(-9.0f * sc, bodyFlex)
                shapePath.lineTo(-16.2f * sc, -5.0f * sc + wag)
                shapePath.lineTo(-12.6f * sc, wag * 0.35f)
                shapePath.lineTo(-16.2f * sc, 5.0f * sc + wag)
                shapePath.close()
                fillPaint.color = tailWhite
                canvas.drawPath(shapePath, fillPaint)
                strokePaint.color = tailInk
                strokePaint.strokeWidth = (1.35f * sc).coerceIn(1.0f, 2.6f)
                // 3 crisp jet-black horizontal checkered stripes across tail lobes!
                canvas.drawLine(-9.8f * sc, bodyFlex, -13.2f * sc, wag * 0.35f, strokePaint)
                canvas.drawLine(-11.4f * sc, -1.9f * sc + bodyFlex * 0.5f, -15.6f * sc, -3.8f * sc + wag * 0.85f, strokePaint)
                canvas.drawLine(-11.4f * sc, 1.9f * sc + bodyFlex * 0.5f, -15.6f * sc, 3.8f * sc + wag * 0.85f, strokePaint)
                strokePaint.color = withAlpha(aqPal.contour, 140)
                strokePaint.strokeWidth = 0.7f
                canvas.drawPath(shapePath, strokePaint)

                // Sleek translucent pearl-silver body
                bodyPath.rewind()
                bodyPath.moveTo(10.6f * sc, 0f)
                bodyPath.quadTo(2.2f * sc, -4.6f * sc, -9.2f * sc, -1.1f * sc + bodyFlex)
                bodyPath.lineTo(-9.2f * sc, 1.3f * sc + bodyFlex)
                bodyPath.quadTo(2.2f * sc, 4.6f * sc, 10.6f * sc, 0f)
                bodyPath.close()
                fillPaint.color = silverBody
                canvas.drawPath(bodyPath, fillPaint)

                // Glowing Ruby-Red Nose & Head Mask!
                detailPath.rewind()
                detailPath.moveTo(10.6f * sc, 0f)
                detailPath.quadTo(7.4f * sc, -3.4f * sc, 4.6f * sc, -3.3f * sc)
                detailPath.lineTo(4.6f * sc, 3.2f * sc)
                detailPath.quadTo(7.4f * sc, 3.3f * sc, 10.6f * sc, 0f)
                detailPath.close()
                fillPaint.color = rubyNose
                canvas.drawPath(detailPath, fillPaint)

                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.72f
                canvas.drawPath(bodyPath, strokePaint)

                fillPaint.color = 0xFFFFD8D0.toInt()
                canvas.drawCircle(7.0f * sc, -0.8f * sc, 1.45f * sc, fillPaint)
                fillPaint.color = 0xFF0E1014.toInt()
                canvas.drawCircle(7.2f * sc, -0.8f * sc, 0.85f * sc, fillPaint)
            }
            ShoalSpecies.HARLEQUIN_RASBORA -> {
                val copperLit = TimeOfDayPalette.lerpColor(0xFFEA8A54.toInt(), aqPal.lampGlow, sunBoost)
                val copperCol = TimeOfDayPalette.lerpColor(copperLit, aqPal.fogColor, fog) or (0xFF shl 24)
                val silverBelly = TimeOfDayPalette.lerpColor(0xFFF6DEC8.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                val wedgeCol = TimeOfDayPalette.lerpColor(0xFF1D1D24.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFFFA86C.toInt(), aqPal.fogColor, fog), 178)

                fillPaint.color = finCol
                strokePaint.color = withAlpha(aqPal.contour, 150)
                strokePaint.strokeWidth = 0.72f
                shapePath.rewind()
                shapePath.moveTo(1.2f * sc, -4.0f * sc)
                shapePath.quadTo(-1.8f * sc, -9.8f * sc, -5.2f * sc, -3.2f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                shapePath.rewind()
                shapePath.moveTo(-8.8f * sc, bodyFlex)
                shapePath.lineTo(-15.5f * sc, -4.8f * sc + wag)
                shapePath.lineTo(-12.2f * sc, wag * 0.35f)
                shapePath.lineTo(-15.5f * sc, 4.8f * sc + wag)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                bodyPath.rewind()
                bodyPath.moveTo(10.5f * sc, 0f)
                bodyPath.quadTo(2.5f * sc, -5.6f * sc, -9.2f * sc, -1.2f * sc + bodyFlex)
                bodyPath.lineTo(-9.2f * sc, 1.4f * sc + bodyFlex)
                bodyPath.quadTo(2.0f * sc, 5.4f * sc, 10.5f * sc, 0f)
                bodyPath.close()
                fillPaint.color = copperCol
                canvas.drawPath(bodyPath, fillPaint)

                fillPaint.color = withAlpha(silverBelly, 185)
                canvas.drawOval(-2.0f * sc, 0.2f * sc, 7.2f * sc, 3.8f * sc, fillPaint)

                detailPath.rewind()
                detailPath.moveTo(0.8f * sc, -2.2f * sc)
                detailPath.lineTo(-9.0f * sc, -0.4f * sc + bodyFlex)
                detailPath.lineTo(-9.0f * sc, 0.8f * sc + bodyFlex)
                detailPath.lineTo(-0.8f * sc, 2.5f * sc)
                detailPath.quadTo(2.2f * sc, 0.4f * sc, 0.8f * sc, -2.2f * sc)
                detailPath.close()
                fillPaint.color = wedgeCol
                canvas.drawPath(detailPath, fillPaint)

                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.78f
                canvas.drawPath(bodyPath, strokePaint)

                fillPaint.color = 0xFFEAE2D4.toInt()
                canvas.drawCircle(6.2f * sc, -1.0f * sc, 1.6f * sc, fillPaint)
                fillPaint.color = 0xFF0E1014.toInt()
                canvas.drawCircle(6.4f * sc, -1.0f * sc, 0.95f * sc, fillPaint)
            }
        }
        canvas.restore()
    }

    /**
     * Free-Swimming Gliding Pair Renderer:
     * - GLASS_CATFISH: Translucent crystalline body, internal spine & ribs, rippling ventral ribbon fin, twin whiskers
     * - HONEY_GOURAMI: Warm golden-apricot labyrinth fish with turquoise dorsal sheen & graceful twin feeler-threads!
     */
    private fun drawGlassCatfish(canvas: Canvas, g: GlassCatfish) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val gx = tankX + g.normX * tankW
        val gy = waterY + g.normY * waterSpan
        val sc = (tankW * 0.0025f).coerceIn(0.85f, 2.5f) * perspScale(g.zDepth)
        val fog = depthFog(g.zDepth)
        val wag = sin(g.phase) * 2.0f * sc
        val facingRight = g.smoothFacing >= 0f

        canvas.save()
        canvas.translate(gx, gy)
        if (!facingRight) canvas.scale(-1f, 1f)
        canvas.rotate(g.smoothPitch + sin(g.phase * 0.35f) * 2.0f)

        if (activePairSpecies == PairSpecies.HONEY_GOURAMI) {
            // Golden Honey Gourami (Trichogaster chuna) with graceful trailing tactile ventral feelers!
            val sunBoost = if (isInLightShaft(gx)) (if (aqPal.isNight) 0.14f else 0.25f) else 0f
            val honeyCol = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFFF2AE3C.toInt(), aqPal.lampGlow, sunBoost), aqPal.fogColor, fog) or (0xFF shl 24)
            val apricotHi = TimeOfDayPalette.lerpColor(0xFFFFE08A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
            val finEdge = withAlpha(TimeOfDayPalette.lerpColor(0xFFFFC966.toInt(), aqPal.fogColor, fog), 192)
            val dorsalSheen = withAlpha(TimeOfDayPalette.lerpColor(0xFF7BE8E2.toInt(), aqPal.fogColor, fog), 175)

            // Long flowing Honey Gourami dorsal & rounded anal fins
            fillPaint.color = finEdge
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 0.82f
            shapePath.rewind()
            shapePath.moveTo(1.5f * sc, -6.2f * sc)
            shapePath.quadTo(-4.5f * sc, -13.2f * sc, -12.2f * sc, -5.5f * sc)
            shapePath.lineTo(-9.5f * sc, -3.2f * sc)
            shapePath.close()
            canvas.drawPath(shapePath, fillPaint)
            strokePaint.color = dorsalSheen
            canvas.drawPath(shapePath, strokePaint)

            shapePath.rewind()
            shapePath.moveTo(2.0f * sc, 5.4f * sc)
            shapePath.quadTo(-4.5f * sc, 11.8f * sc, -12.0f * sc, 4.8f * sc)
            shapePath.lineTo(-9.5f * sc, 2.5f * sc)
            shapePath.close()
            fillPaint.color = finEdge
            canvas.drawPath(shapePath, fillPaint)

            // Soft rounded caudal fan
            shapePath.rewind()
            shapePath.moveTo(-10.2f * sc, -2.0f * sc)
            shapePath.quadTo(-18.2f * sc, -5.8f * sc + wag, -18.6f * sc, wag * 0.5f)
            shapePath.quadTo(-18.2f * sc, 5.8f * sc + wag, -10.2f * sc, 2.0f * sc)
            shapePath.close()
            canvas.drawPath(shapePath, fillPaint)
            strokePaint.color = aqPal.contour
            canvas.drawPath(shapePath, strokePaint)

            // Plump oval golden-honey body
            bodyPath.rewind()
            bodyPath.moveTo(11.8f * sc, 0.2f * sc)
            bodyPath.cubicTo(7.5f * sc, -7.8f * sc, -3.5f * sc, -8.0f * sc, -10.8f * sc, -2.0f * sc)
            bodyPath.lineTo(-10.8f * sc, 2.2f * sc)
            bodyPath.cubicTo(-3.5f * sc, 7.8f * sc, 7.5f * sc, 7.6f * sc, 11.8f * sc, 0.2f * sc)
            bodyPath.close()
            fillPaint.color = honeyCol
            canvas.drawPath(bodyPath, fillPaint)
            fillPaint.color = withAlpha(apricotHi, 185)
            canvas.drawOval(-4.0f * sc, -5.4f * sc, 6.5f * sc, -1.2f * sc, fillPaint)
            canvas.drawPath(bodyPath, strokePaint)

            // Iconic sweeping twin Gourami tactile feeler threads sensing forward/down!
            val feelWave = sin(g.phase * 0.85f) * 2.6f * sc
            strokePaint.color = apricotHi
            strokePaint.strokeWidth = 0.95f
            detailPath.rewind()
            detailPath.moveTo(3.5f * sc, 5.0f * sc)
            detailPath.quadTo(8.5f * sc, 10.5f * sc, 12.2f * sc + feelWave * 0.5f, 13.8f * sc + feelWave)
            canvas.drawPath(detailPath, strokePaint)
            detailPath.rewind()
            detailPath.moveTo(2.2f * sc, 5.2f * sc)
            detailPath.quadTo(-2.5f * sc, 11.5f * sc, -7.5f * sc, 12.5f * sc - feelWave * 0.6f)
            canvas.drawPath(detailPath, strokePaint)

            // Bright dark eye with golden rim
            fillPaint.color = apricotHi
            canvas.drawCircle(7.0f * sc, -1.2f * sc, 1.85f * sc, fillPaint)
            fillPaint.color = 0xFF101216.toInt()
            canvas.drawCircle(7.2f * sc, -1.2f * sc, 1.15f * sc, fillPaint)
            fillPaint.color = 0xEEFFFFFF.toInt()
            canvas.drawCircle(7.5f * sc, -1.5f * sc, 0.38f * sc, fillPaint)
            canvas.restore()
            return
        }

        val glassFill = withAlpha(TimeOfDayPalette.lerpColor(0xFFD8F6FF.toInt(), aqPal.fogColor, fog * 0.4f), if (aqPal.isAmoled) 52 else 64)
        val glassRim = withAlpha(TimeOfDayPalette.lerpColor(0xFFE8FAFF.toInt(), aqPal.fogColor, fog * 0.3f), if (aqPal.isAmoled) 155 else 175)
        val pearlHead = withAlpha(TimeOfDayPalette.lerpColor(0xFFE6EDF2.toInt(), aqPal.fogColor, fog * 0.4f), 195)

        // Continuously Rippling Translucent Underside Anal-Fin Ribbon!
        veilPath.rewind()
        veilPath.moveTo(4.5f * sc, 2.6f * sc)
        val steps = 8
        for (s in 0..steps) {
            val u = s.toFloat() / steps.toFloat()
            val fx = (4.5f - u * 18.5f) * sc
            val wave = sin(g.phase * 1.45f - s * 1.05f) * 1.6f * sc
            val fy = (5.8f - u * 3.0f) * sc + wave
            veilPath.lineTo(fx, fy)
        }
        veilPath.lineTo(-14.2f * sc, 1.0f * sc)
        veilPath.close()
        fillPaint.color = withAlpha(glassRim, 68)
        canvas.drawPath(veilPath, fillPaint)
        strokePaint.color = withAlpha(glassRim, 125)
        strokePaint.strokeWidth = 0.72f
        canvas.drawPath(veilPath, strokePaint)

        // Forked crystalline glass tail
        shapePath.rewind()
        shapePath.moveTo(-14.0f * sc, 0f)
        shapePath.lineTo(-21.5f * sc, -4.8f * sc + wag)
        shapePath.lineTo(-17.8f * sc, wag * 0.4f)
        shapePath.lineTo(-21.5f * sc, 4.6f * sc + wag)
        shapePath.close()
        fillPaint.color = glassFill
        canvas.drawPath(shapePath, fillPaint)
        canvas.drawPath(shapePath, strokePaint)

        // Translucent Crystalline Glass Torso
        bodyPath.rewind()
        bodyPath.moveTo(13.5f * sc, 0.2f * sc)
        bodyPath.quadTo(5.0f * sc, -5.0f * sc, -14.2f * sc, -1.0f * sc)
        bodyPath.lineTo(-14.2f * sc, 1.2f * sc)
        bodyPath.quadTo(4.5f * sc, 4.4f * sc, 13.5f * sc, 0.2f * sc)
        bodyPath.close()
        fillPaint.color = glassFill
        canvas.drawPath(bodyPath, fillPaint)
        strokePaint.color = glassRim
        strokePaint.strokeWidth = 0.92f
        canvas.drawPath(bodyPath, strokePaint)

        // Visible Pearlescent-Silver Head Capsule & Delicate Shimmering Internal Backbone + Tiny Ribs!
        fillPaint.color = pearlHead
        canvas.drawOval(4.2f * sc, -2.8f * sc, 11.2f * sc, 2.8f * sc, fillPaint)
        strokePaint.color = withAlpha(0xFFFFFFFF.toInt(), if (aqPal.isAmoled) 185 else 210)
        strokePaint.strokeWidth = 0.85f
        canvas.drawLine(5.5f * sc, 0f, -13.6f * sc, 0.1f * sc, strokePaint)
        strokePaint.strokeWidth = 0.55f
        for (rib in 0..5) {
            val rx = (3.2f - rib * 2.6f) * sc
            val rh = (2.6f - rib * 0.30f) * sc
            canvas.drawLine(rx, -rh * 0.85f, rx - 0.8f * sc, rh, strokePaint)
        }

        // Twin Long Sweeping Forward Glass-Catfish Whiskers!
        val whiskWave = sin(g.phase * 0.7f) * 2.0f * sc
        strokePaint.color = glassRim
        strokePaint.strokeWidth = 0.82f
        detailPath.rewind()
        detailPath.moveTo(13.0f * sc, 0.0f)
        detailPath.quadTo(18.5f * sc, -3.5f * sc, 24.5f * sc, -1.5f * sc + whiskWave)
        canvas.drawPath(detailPath, strokePaint)
        detailPath.rewind()
        detailPath.moveTo(12.6f * sc, 0.8f * sc)
        detailPath.quadTo(17.5f * sc, 3.0f * sc, 22.8f * sc, 2.4f * sc - whiskWave * 0.7f)
        canvas.drawPath(detailPath, strokePaint)

        // Glossy dark eye
        fillPaint.color = 0xFF0F161C.toInt()
        canvas.drawCircle(9.8f * sc, -0.6f * sc, 1.25f * sc, fillPaint)
        fillPaint.color = 0xEEFFFFFF.toInt()
        canvas.drawCircle(10.1f * sc, -0.9f * sc, 0.42f * sc, fillPaint)
        canvas.restore()
    }

    /**
     * Banded Kuhli Loach (Pangio kuhlii):
     * 10-joint articulated undulating serpentine body with warm golden-amber skin & 7 chocolate zebra bands!
     */
    private fun drawKuhliLoach(canvas: Canvas) {
        val fog = depthFog(kuhli.zDepth)
        val goldCol = TimeOfDayPalette.lerpColor(0xFFE6AD5E.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val bandCol = TimeOfDayPalette.lerpColor(0xFF3E261A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFF0C684.toInt(), aqPal.fogColor, fog), 175)
        val baseThick = (tankW * 0.0115f).coerceIn(3.5f, 9.5f) * perspScale(kuhli.zDepth)

        // Smooth articulated eel body path along all 10 joints
        shapePath.rewind()
        shapePath.moveTo(kuhli.kx[0], kuhli.ky[0])
        for (i in 1 until KUHLI_N) {
            val mx = (kuhli.kx[i - 1] + kuhli.kx[i]) * 0.5f
            val my = (kuhli.ky[i - 1] + kuhli.ky[i]) * 0.5f
            shapePath.quadTo(kuhli.kx[i - 1], kuhli.ky[i - 1], mx, my)
        }
        shapePath.lineTo(kuhli.kx[KUHLI_N - 1], kuhli.ky[KUHLI_N - 1])

        // Contour shadow outline + golden-amber serpentine torso
        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = baseThick + 2.0f
        canvas.drawPath(shapePath, strokePaint)
        strokePaint.color = goldCol
        strokePaint.strokeWidth = baseThick
        canvas.drawPath(shapePath, strokePaint)

        // 7 Bold Chocolate-Brown Zebra Saddle Bands aligned perpendicularly to each spine segment!
        strokePaint.color = bandCol
        strokePaint.strokeWidth = (baseThick * 0.54f).coerceAtLeast(1.8f)
        for (i in 1..7) {
            val x0 = kuhli.kx[i - 1]; val y0 = kuhli.ky[i - 1]
            val x1 = kuhli.kx[i + 1]; val y1 = kuhli.ky[i + 1]
            val dx = x0 - x1; val dy = y0 - y1
            val len = hypot(dx, dy).coerceAtLeast(0.01f)
            val nx = -dy / len; val ny = dx / len
            val r = baseThick * (0.44f - i * 0.022f)
            canvas.drawLine(
                kuhli.kx[i] - nx * r, kuhli.ky[i] - ny * r,
                kuhli.kx[i] + nx * r, kuhli.ky[i] + ny * r,
                strokePaint
            )
        }

        // Translucent rounded dorsal fin near rear + rounded tail paddle
        val tailDx = kuhli.kx[KUHLI_N - 1] - kuhli.kx[KUHLI_N - 2]
        val tailDy = kuhli.ky[KUHLI_N - 1] - kuhli.ky[KUHLI_N - 2]
        val tailLen = hypot(tailDx, tailDy).coerceAtLeast(0.01f)
        fillPaint.color = finCol
        canvas.drawCircle(
            kuhli.kx[KUHLI_N - 1] + (tailDx / tailLen) * baseThick * 0.45f,
            kuhli.ky[KUHLI_N - 1] + (tailDy / tailLen) * baseThick * 0.45f,
            baseThick * 0.48f,
            fillPaint
        )

        // Head eye & tiny foraging snout barbels
        val hDx = kuhli.kx[0] - kuhli.kx[1]
        val hDy = kuhli.ky[0] - kuhli.ky[1]
        val hLen = hypot(hDx, hDy).coerceAtLeast(0.01f)
        val fX = hDx / hLen; val fY = hDy / hLen
        val hx = kuhli.kx[0]; val hy = kuhli.ky[0]
        strokePaint.color = goldCol
        strokePaint.strokeWidth = 0.9f
        canvas.drawLine(hx + fX * baseThick * 0.4f, hy + fY * baseThick * 0.4f, hx + fX * baseThick * 0.95f, hy + fY * baseThick * 0.7f + baseThick * 0.45f, strokePaint)
        canvas.drawLine(hx + fX * baseThick * 0.35f, hy + fY * baseThick * 0.35f, hx + fX * baseThick * 0.85f, hy + fY * baseThick * 0.8f + baseThick * 0.55f, strokePaint)
        fillPaint.color = 0xFF100E0C.toInt()
        canvas.drawCircle(hx + fX * baseThick * 0.10f, hy - baseThick * 0.16f, (baseThick * 0.16f).coerceIn(1.0f, 2.4f), fillPaint)
    }

    // =========================================================================
    // ANATOMICALLY DETAILED 3D CLEANERS & CRITTERS (FRONT GLASS / BACK GLASS / 3D DEPTH!)
    // =========================================================================

    private fun drawOtocinclus(canvas: Canvas, o: OtoCleaner) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val ox = tankX + o.normX * tankW
        val oy = waterY + o.normY * waterSpan
        val sc = (tankW * 0.0024f).coerceIn(0.82f, 2.4f) * perspScale(o.zDepth)
        val fog = depthFog(o.zDepth)
        val wag = sin(o.phase) * 2.2f * sc

        val oliveCol = TimeOfDayPalette.lerpColor(0xFFA8A382.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val bellyCol = TimeOfDayPalette.lerpColor(0xFFEDE6D4.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val stripeCol = TimeOfDayPalette.lerpColor(0xFF282622.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFD6D0BE.toInt(), aqPal.fogColor, fog), 168)

        canvas.save()
        canvas.translate(ox, oy)
        when (o.plane) {
            SurfacePlane.FRONT_GLASS -> {
                // VENTRAL VIEW PRESSED AGAINST FRONT GLASS: Pale belly, pulsing oral sucker disc, splayed anchor fins!
                canvas.rotate(o.angleRad * (180f / PI.toFloat()) + 90f)
                // Splayed translucent pectoral & pelvic anchor fins pressed flat against the glass!
                fillPaint.color = finCol
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.85f
                for (side in -1..1 step 2) {
                    shapePath.rewind()
                    shapePath.moveTo(side * 3.5f * sc, -3.5f * sc)
                    shapePath.quadTo(side * 12.5f * sc, -1.5f * sc, side * 9.5f * sc, 5.2f * sc)
                    shapePath.quadTo(side * 5.0f * sc, 4.0f * sc, side * 3.2f * sc, 1.5f * sc)
                    shapePath.close()
                    canvas.drawPath(shapePath, fillPaint)
                    canvas.drawPath(shapePath, strokePaint)
                    // Pelvic anchor fins
                    canvas.drawOval(side * 2.2f * sc - 2.6f * sc, 4.5f * sc, side * 2.2f * sc + 2.6f * sc, 9.2f * sc, fillPaint)
                }

                // Forked undulating tail with iconic caudal-base diamond spot
                shapePath.rewind()
                shapePath.moveTo(0f, 11.5f * sc)
                shapePath.lineTo(-4.8f * sc + wag, 19.5f * sc)
                shapePath.lineTo(0f + wag * 0.5f, 16.2f * sc)
                shapePath.lineTo(4.8f * sc + wag, 19.5f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                // Dark flank rim + pearly ivory flattened ventral belly
                bodyPath.rewind()
                bodyPath.moveTo(0f, -13.5f * sc)
                bodyPath.cubicTo(-6.2f * sc, -11.5f * sc, -5.8f * sc, 3.5f * sc, -1.8f * sc, 12.5f * sc)
                bodyPath.lineTo(1.8f * sc, 12.5f * sc)
                bodyPath.cubicTo(5.8f * sc, 3.5f * sc, 6.2f * sc, -11.5f * sc, 0f, -13.5f * sc)
                bodyPath.close()
                fillPaint.color = stripeCol
                canvas.drawPath(bodyPath, fillPaint)
                fillPaint.color = bellyCol
                canvas.drawOval(-4.2f * sc, -11.5f * sc, 4.2f * sc, 10.2f * sc, fillPaint)

                // Animated Pulsing Round Oral Sucker Disc rasping algae off the front glass!!
                val pulse = 1.0f + sin(o.phase * 2.4f) * 0.14f
                fillPaint.color = 0xFFD9ABA0.toInt()
                canvas.drawOval(-3.1f * sc * pulse, -11.6f * sc, 3.1f * sc * pulse, -7.2f * sc, fillPaint)
                strokePaint.color = 0x998C5E54.toInt()
                strokePaint.strokeWidth = 0.9f
                canvas.drawOval(-1.8f * sc * pulse, -10.6f * sc, 1.8f * sc * pulse, -8.2f * sc, strokePaint)

                // Caudal diamond spot + subtle gill slits
                fillPaint.color = stripeCol
                canvas.drawCircle(0f, 11.8f * sc, 1.8f * sc, fillPaint)
            }
            SurfacePlane.BACK_GLASS -> {
                // DORSAL TOP-DOWN VIEW ON BACK GLASS (smaller & gently depth-hazed!)
                canvas.rotate(o.angleRad * (180f / PI.toFloat()) + 90f)
                fillPaint.color = finCol
                for (side in -1..1 step 2) {
                    shapePath.rewind()
                    shapePath.moveTo(side * 3.2f * sc, -3.5f * sc)
                    shapePath.quadTo(side * 11.5f * sc, -1.0f * sc, side * 8.5f * sc, 5.0f * sc)
                    shapePath.lineTo(side * 3.0f * sc, 1.5f * sc)
                    shapePath.close()
                    canvas.drawPath(shapePath, fillPaint)
                }
                shapePath.rewind()
                shapePath.moveTo(0f, 11.5f * sc)
                shapePath.lineTo(-4.5f * sc + wag, 19.0f * sc)
                shapePath.lineTo(0f + wag * 0.5f, 16.0f * sc)
                shapePath.lineTo(4.5f * sc + wag, 19.0f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                bodyPath.rewind()
                bodyPath.moveTo(0f, -13.2f * sc)
                bodyPath.cubicTo(-5.8f * sc, -10.5f * sc, -5.2f * sc, 3.0f * sc, -1.6f * sc, 12.2f * sc)
                bodyPath.lineTo(1.6f * sc, 12.2f * sc)
                bodyPath.cubicTo(5.2f * sc, 3.0f * sc, 5.8f * sc, -10.5f * sc, 0f, -13.2f * sc)
                bodyPath.close()
                fillPaint.color = oliveCol
                canvas.drawPath(bodyPath, fillPaint)
                // Dark mottled dorsal saddles & tiny dorsal eyes
                fillPaint.color = withAlpha(stripeCol, 155)
                canvas.drawOval(-3.2f * sc, -4.0f * sc, 3.2f * sc, 1.2f * sc, fillPaint)
                canvas.drawOval(-2.2f * sc, 4.0f * sc, 2.2f * sc, 7.5f * sc, fillPaint)
                fillPaint.color = 0xFF101214.toInt()
                canvas.drawCircle(-2.8f * sc, -8.5f * sc, 1.0f * sc, fillPaint)
                canvas.drawCircle(2.8f * sc, -8.5f * sc, 1.0f * sc, fillPaint)
            }
            else -> {
                // SIDE-GLASS OR TRANSIT PROFILE VIEW
                if (o.plane == SurfacePlane.TRANSIT) {
                    val ang = atan2(o.endY - o.startY, o.endX - o.startX)
                    canvas.rotate(ang * (180f / PI.toFloat()))
                    if (o.endX < o.startX) canvas.scale(1f, -1f)
                } else {
                    canvas.rotate(if (sin(o.angleRad) >= 0f) 90f else -90f)
                    if (o.plane == SurfacePlane.RIGHT_GLASS) canvas.scale(1f, -1f)
                }
                // Dorsal & forked caudal fin
                fillPaint.color = finCol
                shapePath.rewind()
                shapePath.moveTo(1.5f * sc, -4.0f * sc)
                shapePath.quadTo(-2.5f * sc, -10.5f * sc, -6.0f * sc, -3.2f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                shapePath.rewind()
                shapePath.moveTo(-11f * sc, 0f)
                shapePath.lineTo(-18.5f * sc, -4.5f * sc + wag)
                shapePath.lineTo(-15.5f * sc, wag * 0.4f)
                shapePath.lineTo(-18.5f * sc, 4.5f * sc + wag)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                // Sleek torpedo body (olive dorsum + pearly belly + crisp black lateral stripe!)
                bodyPath.rewind()
                bodyPath.moveTo(12.5f * sc, 0.8f * sc)
                bodyPath.quadTo(3.0f * sc, -6.2f * sc, -11.5f * sc, -1.6f * sc)
                bodyPath.lineTo(-11.5f * sc, 1.8f * sc)
                bodyPath.quadTo(2.5f * sc, 4.8f * sc, 12.5f * sc, 0.8f * sc)
                bodyPath.close()
                fillPaint.color = bellyCol
                canvas.drawPath(bodyPath, fillPaint)
                fillPaint.color = oliveCol
                canvas.drawOval(-8f * sc, -4.8f * sc, 10f * sc, 0.4f * sc, fillPaint)
                strokePaint.color = stripeCol
                strokePaint.strokeWidth = 2.4f * sc
                canvas.drawLine(9.5f * sc, 0.2f * sc, -11.2f * sc, 0.2f * sc, strokePaint)
                fillPaint.color = stripeCol
                canvas.drawCircle(-11.5f * sc, 0.2f * sc, 1.8f * sc, fillPaint)
                fillPaint.color = 0xFF101214.toInt()
                canvas.drawCircle(7.5f * sc, -1.4f * sc, 1.2f * sc, fillPaint)
            }
        }
        canvas.restore()
    }

    private fun drawBristlenosePleco(canvas: Canvas) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val px: Float
        val py: Float
        if (pleco.plane == SurfacePlane.WOOD) {
            px = evalWoodMainX(pleco.woodT)
            py = evalWoodMainY(pleco.woodT) - tankH * 0.015f
        } else {
            px = tankX + pleco.normX * tankW
            py = waterY + pleco.normY * waterSpan
        }
        val sc = (tankW * 0.0028f).coerceIn(0.95f, 2.8f) * perspScale(pleco.zDepth)
        val fog = depthFog(pleco.zDepth) + if (pleco.plane == SurfacePlane.WOOD && pleco.woodT < 0.34f) 0.14f else 0f

        if (activeCleanerStar == CleanerStarSpecies.HILLSTREAM_LOACH) {
            drawHillstreamButterflyLoach(canvas, px, py, sc, fog.coerceAtMost(0.55f))
            return
        }
        val armorCol = TimeOfDayPalette.lerpColor(0xFF4F463C.toInt(), aqPal.fogColor, fog.coerceAtMost(0.55f)) or (0xFF shl 24)
        val bellyCol = TimeOfDayPalette.lerpColor(0xFFD2C4A8.toInt(), aqPal.fogColor, fog.coerceAtMost(0.55f)) or (0xFF shl 24)
        val spotCol = TimeOfDayPalette.lerpColor(0xFFC8B894.toInt(), aqPal.fogColor, fog.coerceAtMost(0.55f)) or (0xFF shl 24)
        val wag = sin(pleco.phase) * 2.4f * sc

        canvas.save()
        canvas.translate(px, py)

        when (pleco.plane) {
            SurfacePlane.FRONT_GLASS -> {
                // SPECTACULAR FRONT-GLASS VENTRAL VIEW: Wide armored head, bushy snout bristles, pulsing suction-cup mouth, spiny spotted anchor wings!
                canvas.rotate(pleco.angleRad * (180f / PI.toFloat()) + 90f)
                // Broad spiny spotted pectoral & pelvic fins pressed flat to glass
                fillPaint.color = armorCol
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 1.0f
                for (side in -1..1 step 2) {
                    shapePath.rewind()
                    shapePath.moveTo(side * 6.5f * sc, -4.5f * sc)
                    shapePath.cubicTo(side * 19.5f * sc, -5.0f * sc, side * 19.0f * sc, 5.5f * sc, side * 11.5f * sc, 9.0f * sc)
                    shapePath.quadTo(side * 7.5f * sc, 6.0f * sc, side * 5.2f * sc, 2.5f * sc)
                    shapePath.close()
                    canvas.drawPath(shapePath, fillPaint)
                    canvas.drawPath(shapePath, strokePaint)
                    // Pelvic fins
                    shapePath.rewind()
                    shapePath.moveTo(side * 4.2f * sc, 6.5f * sc)
                    shapePath.quadTo(side * 11.5f * sc, 9.0f * sc, side * 7.8f * sc, 14.5f * sc)
                    shapePath.lineTo(side * 3.0f * sc, 11.5f * sc)
                    shapePath.close()
                    canvas.drawPath(shapePath, fillPaint)
                    canvas.drawPath(shapePath, strokePaint)
                }

                // Sweeping armored caudal fin
                shapePath.rewind()
                shapePath.moveTo(-2.2f * sc, 18.0f * sc)
                shapePath.lineTo(-6.8f * sc + wag, 27.5f * sc)
                shapePath.quadTo(wag * 0.6f, 24.5f * sc, 6.8f * sc + wag, 27.5f * sc)
                shapePath.lineTo(2.2f * sc, 18.0f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                // Broad spade-shaped armored head + tapering body + pale ventral belly
                bodyPath.rewind()
                bodyPath.moveTo(0f, -17.5f * sc)
                bodyPath.cubicTo(-10.5f * sc, -16.5f * sc, -10.5f * sc, 2.0f * sc, -2.5f * sc, 18.5f * sc)
                bodyPath.lineTo(2.5f * sc, 18.5f * sc)
                bodyPath.cubicTo(10.5f * sc, 2.0f * sc, 10.5f * sc, -16.5f * sc, 0f, -17.5f * sc)
                bodyPath.close()
                fillPaint.color = armorCol
                canvas.drawPath(bodyPath, fillPaint)
                canvas.drawPath(bodyPath, strokePaint)

                fillPaint.color = bellyCol
                canvas.drawOval(-6.8f * sc, -13.5f * sc, 6.8f * sc, 12.0f * sc, fillPaint)

                // Prominent Pulsing Fleshy Suction-Cup Oral Disc!!
                val pulse = 1.0f + sin(pleco.phase * 2.2f) * 0.12f
                fillPaint.color = 0xFFD9A696.toInt()
                canvas.drawOval(-5.4f * sc * pulse, -14.2f * sc, 5.4f * sc * pulse, -7.8f * sc, fillPaint)
                strokePaint.color = 0xAA7A4C40.toInt()
                strokePaint.strokeWidth = 1.1f
                canvas.drawOval(-3.4f * sc * pulse, -12.6f * sc, 3.4f * sc * pulse, -9.2f * sc, strokePaint)

                // Iconic Bristlenose Snout Tentacles fanning around the nose!
                strokePaint.color = spotCol
                strokePaint.strokeWidth = 1.15f
                for (b in -3..3) {
                    val bx = b * 2.2f * sc
                    canvas.drawLine(bx, -16.0f * sc, bx * 1.45f, -19.8f * sc - (3 - abs(b)) * 0.7f * sc, strokePaint)
                }
            }
            SurfacePlane.BACK_GLASS -> {
                // DORSAL ARMORED VIEW ON BACK GLASS (smaller & misted!)
                canvas.rotate(pleco.angleRad * (180f / PI.toFloat()) + 90f)
                fillPaint.color = armorCol
                for (side in -1..1 step 2) {
                    shapePath.rewind()
                    shapePath.moveTo(side * 6.0f * sc, -4.0f * sc)
                    shapePath.quadTo(side * 18.0f * sc, -2.5f * sc, side * 11.0f * sc, 8.5f * sc)
                    shapePath.lineTo(side * 5.0f * sc, 2.5f * sc)
                    shapePath.close()
                    canvas.drawPath(shapePath, fillPaint)
                }
                shapePath.rewind()
                shapePath.moveTo(-2.0f * sc, 17.5f * sc)
                shapePath.lineTo(-6.2f * sc + wag, 26.5f * sc)
                shapePath.lineTo(6.2f * sc + wag, 26.5f * sc)
                shapePath.lineTo(2.0f * sc, 17.5f * sc)
                shapePath.close()
                canvas.drawPath(shapePath, fillPaint)

                bodyPath.rewind()
                bodyPath.moveTo(0f, -16.5f * sc)
                bodyPath.cubicTo(-9.8f * sc, -15.0f * sc, -9.2f * sc, 2.0f * sc, -2.2f * sc, 18.0f * sc)
                bodyPath.lineTo(2.2f * sc, 18.0f * sc)
                bodyPath.cubicTo(9.2f * sc, 2.0f * sc, 9.8f * sc, -15.0f * sc, 0f, -16.5f * sc)
                bodyPath.close()
                canvas.drawPath(bodyPath, fillPaint)
                // Pale spotted armored carapace pattern
                fillPaint.color = withAlpha(spotCol, 175)
                for (r in -2..3) {
                    canvas.drawCircle(-3.0f * sc, r * 4.2f * sc, 1.1f * sc, fillPaint)
                    canvas.drawCircle(3.0f * sc, r * 4.2f * sc + 1.5f * sc, 1.1f * sc, fillPaint)
                }
            }
            else -> {
                // SPIDERWOOD OR TRANSIT PROFILE VIEW (tall ribbed dorsal sail + spotted scutes + snout bristles!)
                val angDeg = if (pleco.plane == SurfacePlane.WOOD) {
                    evalWoodMainAng(pleco.woodT) * (180f / PI.toFloat())
                } else {
                    atan2(pleco.endY - pleco.startY, pleco.endX - pleco.startX) * (180f / PI.toFloat())
                }
                canvas.rotate(angDeg)
                if (pleco.plane == SurfacePlane.WOOD) canvas.scale(pleco.woodDir, 1f)
                else if (pleco.endX < pleco.startX) canvas.scale(1f, -1f)

                // Tall ribbed triangular Bristlenose dorsal sail fin
                shapePath.rewind()
                shapePath.moveTo(1.5f * sc, -4.5f * sc)
                shapePath.quadTo(-6.5f * sc, -17.5f * sc, -15.5f * sc, -4.0f * sc)
                shapePath.close()
                fillPaint.color = armorCol
                canvas.drawPath(shapePath, fillPaint)
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 1.0f
                canvas.drawPath(shapePath, strokePaint)
                // Dorsal fin rays
                strokePaint.color = withAlpha(spotCol, 140)
                for (r in 0..3) {
                    canvas.drawLine((-1f - r * 3.5f) * sc, -4.2f * sc, (-4.5f - r * 3.2f) * sc, (-12.5f + r * 1.4f) * sc, strokePaint)
                }

                // Armored teardrop torso + crescent tail
                bodyPath.rewind()
                bodyPath.moveTo(17.5f * sc, 1.5f * sc)
                bodyPath.quadTo(4.0f * sc, -8.5f * sc, -17.5f * sc, -1.5f * sc)
                bodyPath.lineTo(-26.5f * sc, -6.5f * sc + wag)
                bodyPath.quadTo(-23.5f * sc, wag * 0.5f, -25.5f * sc, 5.5f * sc + wag)
                bodyPath.lineTo(-17.0f * sc, 3.0f * sc)
                bodyPath.quadTo(3.5f * sc, 5.8f * sc, 17.5f * sc, 1.5f * sc)
                bodyPath.close()
                fillPaint.color = armorCol
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = aqPal.contour
                canvas.drawPath(bodyPath, strokePaint)

                // Flared spotted pectoral fin
                shapePath.rewind()
                shapePath.moveTo(5.5f * sc, 3.0f * sc)
                shapePath.quadTo(0f, 11.5f * sc, -6.5f * sc, 7.5f * sc)
                shapePath.lineTo(-1.0f * sc, 3.2f * sc)
                shapePath.close()
                fillPaint.color = armorCol
                canvas.drawPath(shapePath, fillPaint)
                canvas.drawPath(shapePath, strokePaint)

                // Pale cream carapace spots + bushy snout bristles
                fillPaint.color = withAlpha(spotCol, 200)
                val sx = floatArrayOf(-12f, -6f, 0f, 6f, 11f, -9f, 3f)
                val sy = floatArrayOf(-1.2f, 1.0f, -2.2f, 0.5f, -1.0f, 1.6f, -0.5f)
                for (k in sx.indices) canvas.drawCircle(sx[k] * sc, sy[k] * sc, 1.15f * sc, fillPaint)
                strokePaint.color = spotCol
                strokePaint.strokeWidth = 1.05f
                canvas.drawLine(15.5f * sc, -0.5f * sc, 20.5f * sc, -3.5f * sc, strokePaint)
                canvas.drawLine(16.2f * sc, 0.8f * sc, 21.2f * sc, -0.5f * sc, strokePaint)
                canvas.drawLine(15.8f * sc, 2.0f * sc, 19.8f * sc, 3.8f * sc, strokePaint)
            }
        }
        canvas.restore()
    }

    /**
     * Reticulated Hillstream "Butterfly" Loach (Sewellia lineolata):
     * Miniature freshwater stingray with golden-ochre honeycomb/tiger reticulations!
     * Clings flat to front glass (ventral butterfly disc!), back glass (dorsal patterned disc), or driftwood!
     */
    private fun drawHillstreamButterflyLoach(canvas: Canvas, px: Float, py: Float, sc: Float, fog: Float) {
        val goldDisc = TimeOfDayPalette.lerpColor(0xFFD8AE5A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val honeyDark = TimeOfDayPalette.lerpColor(0xFF42301C.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val ivoryBelly = TimeOfDayPalette.lerpColor(0xFFF2E8D2.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val rimFin = withAlpha(TimeOfDayPalette.lerpColor(0xFFE8C87A.toInt(), aqPal.fogColor, fog), 195)
        val wag = sin(pleco.phase * 1.15f) * 2.1f * sc
        val finRipple = sin(pleco.phase * 1.4f) * 1.3f * sc

        canvas.save()
        canvas.translate(px, py)

        when (pleco.plane) {
            SurfacePlane.FRONT_GLASS -> {
                // FRONT-GLASS VENTRAL BUTTERFLY DISC: Wide rippling rounded stingray suction wings + pale belly + pulsing mouth!
                canvas.rotate(pleco.angleRad * (180f / PI.toFloat()) + 90f)
                // Broad rounded fused butterfly pectoral & pelvic suction wings pressed flat to glass!
                shapePath.rewind()
                shapePath.moveTo(0f, -15.2f * sc)
                shapePath.cubicTo(-14.5f * sc, -13.5f * sc, -16.8f * sc - finRipple, 0.5f * sc, -11.5f * sc, 7.2f * sc)
                shapePath.cubicTo(-13.8f * sc + finRipple, 11.5f * sc, -9.2f * sc, 16.0f * sc, -2.4f * sc, 15.2f * sc)
                shapePath.lineTo(2.4f * sc, 15.2f * sc)
                shapePath.cubicTo(9.2f * sc, 16.0f * sc, 13.8f * sc - finRipple, 11.5f * sc, 11.5f * sc, 7.2f * sc)
                shapePath.cubicTo(16.8f * sc + finRipple, 0.5f * sc, 14.5f * sc, -13.5f * sc, 0f, -15.2f * sc)
                shapePath.close()
                fillPaint.color = rimFin
                canvas.drawPath(shapePath, fillPaint)
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.95f
                canvas.drawPath(shapePath, strokePaint)

                // Striped wagging tail fin
                detailPath.rewind()
                detailPath.moveTo(-2.2f * sc, 14.8f * sc)
                detailPath.lineTo(-5.2f * sc + wag, 24.5f * sc)
                detailPath.quadTo(wag * 0.6f, 22.0f * sc, 5.2f * sc + wag, 24.5f * sc)
                detailPath.lineTo(2.2f * sc, 14.8f * sc)
                detailPath.close()
                fillPaint.color = goldDisc
                canvas.drawPath(detailPath, fillPaint)
                canvas.drawPath(detailPath, strokePaint)

                // Pearly-ivory flattened ventral heart-shaped body + tiny pulsing suction mouth + beating gill slits!
                fillPaint.color = ivoryBelly
                canvas.drawOval(-7.6f * sc, -12.8f * sc, 7.6f * sc, 12.2f * sc, fillPaint)
                val pulse = 1.0f + sin(pleco.phase * 2.4f) * 0.13f
                fillPaint.color = 0xFFDCA898.toInt()
                canvas.drawOval(-3.6f * sc * pulse, -12.0f * sc, 3.6f * sc * pulse, -8.2f * sc, fillPaint)
                // Delicate ventral gill slits
                strokePaint.color = 0x88A07668.toInt()
                strokePaint.strokeWidth = 0.85f
                canvas.drawLine(-5.2f * sc, -6.2f * sc, -2.8f * sc, -5.6f * sc, strokePaint)
                canvas.drawLine(5.2f * sc, -6.2f * sc, 2.8f * sc, -5.6f * sc, strokePaint)
            }
            SurfacePlane.BACK_GLASS -> {
                // DORSAL MINI-STINGRAY VIEW ON BACK GLASS: Golden butterfly disc + dark espresso honeycomb/tiger markings!
                canvas.rotate(pleco.angleRad * (180f / PI.toFloat()) + 90f)
                shapePath.rewind()
                shapePath.moveTo(0f, -15.2f * sc)
                shapePath.cubicTo(-14.5f * sc, -13.5f * sc, -16.8f * sc - finRipple, 0.5f * sc, -11.5f * sc, 7.2f * sc)
                shapePath.cubicTo(-13.8f * sc + finRipple, 11.5f * sc, -9.2f * sc, 16.0f * sc, -2.4f * sc, 15.2f * sc)
                shapePath.lineTo(2.4f * sc, 15.2f * sc)
                shapePath.cubicTo(9.2f * sc, 16.0f * sc, 13.8f * sc - finRipple, 11.5f * sc, 11.5f * sc, 7.2f * sc)
                shapePath.cubicTo(16.8f * sc + finRipple, 0.5f * sc, 14.5f * sc, -13.5f * sc, 0f, -15.2f * sc)
                shapePath.close()
                fillPaint.color = goldDisc
                canvas.drawPath(shapePath, fillPaint)

                // Tail
                detailPath.rewind()
                detailPath.moveTo(-2.0f * sc, 14.8f * sc)
                detailPath.lineTo(-4.8f * sc + wag, 24.0f * sc)
                detailPath.lineTo(4.8f * sc + wag, 24.0f * sc)
                detailPath.lineTo(2.0f * sc, 14.8f * sc)
                detailPath.close()
                canvas.drawPath(detailPath, fillPaint)

                // Iconic dark espresso honeycomb / tiger-stripe reticulations across the butterfly disc!
                strokePaint.color = withAlpha(honeyDark, 210)
                strokePaint.strokeWidth = (1.35f * sc).coerceIn(1.0f, 2.8f)
                for (row in -2..2) {
                    val ry = row * 4.4f * sc
                    val span = (10.5f - abs(row) * 2.2f) * sc
                    canvas.drawLine(-span, ry, -span * 0.35f, ry + 1.4f * sc, strokePaint)
                    canvas.drawLine(span * 0.35f, ry + 1.4f * sc, span, ry, strokePaint)
                }
                fillPaint.color = honeyDark
                canvas.drawCircle(-3.4f * sc, -9.5f * sc, 1.15f * sc, fillPaint)
                canvas.drawCircle(3.4f * sc, -9.5f * sc, 1.15f * sc, fillPaint)
            }
            else -> {
                // DRIFTWOOD OR TRANSIT PROFILE: Low domed golden stingray gliding tightly along spiderwood!
                val angDeg = if (pleco.plane == SurfacePlane.WOOD) {
                    evalWoodMainAng(pleco.woodT) * (180f / PI.toFloat())
                } else {
                    atan2(pleco.endY - pleco.startY, pleco.endX - pleco.startX) * (180f / PI.toFloat())
                }
                canvas.rotate(angDeg)
                if (pleco.plane == SurfacePlane.WOOD) canvas.scale(pleco.woodDir, 1f)
                else if (pleco.endX < pleco.startX) canvas.scale(1f, -1f)

                // Low arched golden-spotted butterfly dome + flat hugging pectoral skirt
                bodyPath.rewind()
                bodyPath.moveTo(15.5f * sc, 2.4f * sc)
                bodyPath.quadTo(3.5f * sc, -7.8f * sc, -13.5f * sc, -0.5f * sc)
                bodyPath.lineTo(-22.5f * sc, -4.5f * sc + wag)
                bodyPath.quadTo(-20.0f * sc, wag * 0.5f, -21.8f * sc, 4.2f * sc + wag)
                bodyPath.lineTo(-13.2f * sc, 2.8f * sc)
                bodyPath.quadTo(2.5f * sc, 4.2f * sc, 15.5f * sc, 2.4f * sc)
                bodyPath.close()
                fillPaint.color = goldDisc
                canvas.drawPath(bodyPath, fillPaint)
                strokePaint.color = aqPal.contour
                strokePaint.strokeWidth = 0.95f
                canvas.drawPath(bodyPath, strokePaint)

                // Dark reticulated dorsal bars & eye
                strokePaint.color = honeyDark
                strokePaint.strokeWidth = (1.3f * sc).coerceIn(1.0f, 2.4f)
                for (b in -2..2) {
                    val bx = b * 4.8f * sc
                    canvas.drawLine(bx, -3.5f * sc, bx - 1.5f * sc, 2.0f * sc, strokePaint)
                }
                fillPaint.color = 0xFF100E0C.toInt()
                canvas.drawCircle(9.2f * sc, -1.2f * sc, 1.15f * sc, fillPaint)
            }
        }
        canvas.restore()
    }

    private fun drawCorydoras(canvas: Canvas, c: CoryCatfish) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val cx = tankX + c.normX * tankW
        val cy = if (c.dashPhase > 0f) {
            waterY + c.normY * waterSpan
        } else {
            sandFloorYAtZ(c.zDepth) - tankH * 0.012f
        }
        val sc = (tankW * 0.0025f).coerceIn(0.85f, 2.6f) * perspScale(c.zDepth)
        val fog = depthFog(c.zDepth)
        val bodyCol = TimeOfDayPalette.lerpColor(0xFFD8CCB4.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val cheekHi = TimeOfDayPalette.lerpColor(0xFFF2E2BC.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val maskCol = TimeOfDayPalette.lerpColor(0xFF28231E.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFE6DCC8.toInt(), aqPal.fogColor, fog), 178)
        val wag = sin(c.phase) * 2.2f * sc
        val pitch = if (c.dashPhase > 0f) (if (c.dashPhase < 0.5f) -38f else 38f) else (sin(c.phase * 0.65f) * 4.5f)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(c.dir, 1f)
        canvas.rotate(pitch)

        // Tall multi-rayed Panda Corydoras dorsal fin with bold black patch!
        shapePath.rewind()
        shapePath.moveTo(2.5f * sc, -5.2f * sc)
        shapePath.quadTo(-2.5f * sc, -14.2f * sc, -7.8f * sc, -4.2f * sc)
        shapePath.close()
        fillPaint.color = maskCol
        canvas.drawPath(shapePath, fillPaint)
        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 0.9f
        canvas.drawPath(shapePath, strokePaint)

        // Forked translucent tail fin
        shapePath.rewind()
        shapePath.moveTo(-10.0f * sc, 0f)
        shapePath.lineTo(-17.5f * sc, -5.8f * sc + wag)
        shapePath.lineTo(-14.2f * sc, wag * 0.45f)
        shapePath.lineTo(-17.5f * sc, 4.8f * sc + wag)
        shapePath.close()
        fillPaint.color = finCol
        canvas.drawPath(shapePath, fillPaint)
        canvas.drawPath(shapePath, strokePaint)

        // Arched armored Panda Cory body + flat bottom-skimming belly
        bodyPath.rewind()
        bodyPath.moveTo(13.2f * sc, 2.2f * sc)
        bodyPath.cubicTo(9.5f * sc, -6.5f * sc, 0.5f * sc, -8.5f * sc, -10.5f * sc, -1.6f * sc)
        bodyPath.lineTo(-10.5f * sc, 2.4f * sc)
        bodyPath.quadTo(2.5f * sc, 4.8f * sc, 13.2f * sc, 2.2f * sc)
        bodyPath.close()
        fillPaint.color = bodyCol
        canvas.drawPath(bodyPath, fillPaint)
        canvas.drawPath(bodyPath, strokePaint)

        // Shimmering metallic bronze-cream gill cheek + armor scute chevron lines
        fillPaint.color = cheekHi
        canvas.drawOval(1.5f * sc, -3.2f * sc, 7.2f * sc, 2.6f * sc, fillPaint)
        strokePaint.color = withAlpha(aqPal.contour, 75)
        strokePaint.strokeWidth = 0.75f
        for (k in 0..3) {
            val sx = (-1f - k * 2.4f) * sc
            canvas.drawLine(sx, -3.0f * sc, sx - 1.2f * sc, 2.0f * sc, strokePaint)
        }

        // Signature Velvet-Black Panda Eye-Band & Tail-Peduncle Blotch!
        fillPaint.color = maskCol
        canvas.drawOval(4.8f * sc, -5.8f * sc, 8.6f * sc, 1.8f * sc, fillPaint)
        canvas.drawOval(-10.8f * sc, -2.5f * sc, -7.2f * sc, 2.5f * sc, fillPaint)

        // Eye glint + translucent pectoral fin + 3 pairs of twitching sand-foraging barbels!
        fillPaint.color = 0xE6FFFFFF.toInt()
        canvas.drawCircle(7.0f * sc, -2.8f * sc, 0.9f * sc, fillPaint)
        fillPaint.color = finCol
        canvas.drawOval(0f, 1.5f * sc, 6.2f * sc, 5.2f * sc, fillPaint)

        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 0.9f
        canvas.drawLine(12.2f * sc, 2.0f * sc, 16.8f * sc, 4.8f * sc + wag * 0.25f, strokePaint)
        canvas.drawLine(11.6f * sc, 2.6f * sc, 15.6f * sc, 6.2f * sc - wag * 0.25f, strokePaint)
        canvas.drawLine(10.8f * sc, 2.8f * sc, 14.0f * sc, 6.6f * sc + wag * 0.2f, strokePaint)
        canvas.restore()
    }

    private fun drawCherryShrimp(canvas: Canvas, s: CherryShrimp) {
        val sx: Float
        val sy: Float
        val angDeg: Float
        if (s.hopProgress > 0f) {
            val u = s.hopProgress.coerceIn(0f, 1f)
            sx = s.hopStartX + (s.hopEndX - s.hopStartX) * u
            sy = s.hopStartY + (s.hopEndY - s.hopStartY) * u - sin(u * PI.toFloat()) * (tankH * 0.046f)
            angDeg = -20f * cos(u * PI.toFloat()) * s.dir
        } else {
            sx = evalShrimpHomeX(s.homeKind, s.t) + if (s.homeKind >= 2) sin(simTime * 0.45f + s.phase) * tankW * 0.010f else 0f
            sy = evalShrimpHomeY(s.homeKind, s.t)
            angDeg = when (s.homeKind) {
                0 -> evalWoodMainAng(s.t) * (180f / PI.toFloat()) * 0.45f
                1 -> evalWoodUpperAng(s.t) * (180f / PI.toFloat()) * 0.45f
                else -> 0f
            }
        }

        val sc = (tankW * 0.0023f).coerceIn(0.80f, 2.4f) * perspScale(s.zDepth)
        val fog = depthFog(s.zDepth)
        val baseHex = when (activeShrimpMorph) {
            ShrimpMorph.RED_CHERRY -> 0xFFE83E2E.toInt()
            ShrimpMorph.BLUE_DREAM -> 0xFF1E64D8.toInt()
            ShrimpMorph.CRYSTAL_RED_BEE -> 0xFFF7F2EC.toInt()
        }
        val hiHex = when (activeShrimpMorph) {
            ShrimpMorph.RED_CHERRY -> 0xFFFF8C76.toInt()
            ShrimpMorph.BLUE_DREAM -> 0xFF72C6FF.toInt()
            ShrimpMorph.CRYSTAL_RED_BEE -> 0xFFE6322A.toInt()
        }
        val rubyCol = withAlpha(TimeOfDayPalette.lerpColor(baseHex, aqPal.fogColor, fog), 235)
        val rubyHi = withAlpha(TimeOfDayPalette.lerpColor(hiHex, aqPal.fogColor, fog), 220)

        canvas.save()
        canvas.translate(sx, sy)
        canvas.rotate(angDeg)
        canvas.scale(s.dir, 1f)

        // Fanned Uropod Tail
        shapePath.rewind()
        shapePath.moveTo(-6.2f * sc, 0.2f * sc)
        shapePath.lineTo(-10.5f * sc, 1.5f * sc)
        shapePath.lineTo(-9.2f * sc, 3.8f * sc)
        shapePath.lineTo(-5.5f * sc, 1.8f * sc)
        shapePath.close()
        fillPaint.color = rubyHi
        canvas.drawPath(shapePath, fillPaint)

        // Multi-Segment Arched Translucent Ruby Carapace (Head + 4 Abdomen Plates!)
        bodyPath.rewind()
        bodyPath.moveTo(7.8f * sc, -0.2f * sc)
        bodyPath.cubicTo(4.2f * sc, -4.6f * sc, -1.8f * sc, -4.4f * sc, -6.8f * sc, 0.4f * sc)
        bodyPath.quadTo(-1.2f * sc, 2.2f * sc, 7.8f * sc, -0.2f * sc)
        bodyPath.close()
        fillPaint.color = rubyCol
        canvas.drawPath(bodyPath, fillPaint)

        // Pale dorsal highlight stripe (or bold candy-cane crimson bands on Crystal Red Bee Shrimps!)
        if (activeShrimpMorph == ShrimpMorph.CRYSTAL_RED_BEE) {
            strokePaint.color = rubyHi
            strokePaint.strokeWidth = (2.1f * sc).coerceIn(1.3f, 4.0f)
            canvas.drawLine(3.8f * sc, -3.2f * sc, 2.6f * sc, 1.2f * sc, strokePaint)
            canvas.drawLine(-1.2f * sc, -3.4f * sc, -2.0f * sc, 1.2f * sc, strokePaint)
            canvas.drawLine(-5.2f * sc, -1.4f * sc, -5.8f * sc, 1.0f * sc, strokePaint)
        } else {
            strokePaint.color = rubyHi
            strokePaint.strokeWidth = 1.0f * sc
            detailPath.rewind()
            detailPath.moveTo(5.2f * sc, -1.8f * sc)
            detailPath.quadTo(0.8f * sc, -3.5f * sc, -4.5f * sc, -0.8f * sc)
            canvas.drawPath(detailPath, strokePaint)
        }

        strokePaint.color = aqPal.contour
        strokePaint.strokeWidth = 0.72f
        canvas.drawPath(bodyPath, strokePaint)
        for (seg in 0..2) {
            val segX = (2.4f - seg * 2.5f) * sc
            canvas.drawLine(segX, -3.0f * sc, segX - 0.8f * sc, 1.2f * sc, strokePaint)
        }

        // Articulated bent walking legs & fluttering abdominal swimmerets
        val legWig = sin(s.phase * 2.4f) * 1.1f * sc
        strokePaint.color = rubyHi
        strokePaint.strokeWidth = 0.75f * sc
        for (l in 0..3) {
            val lx = (5.0f - l * 2.4f) * sc
            val tipX = lx + (if (l % 2 == 0) legWig else -legWig)
            canvas.drawLine(lx, 1.0f * sc, lx + 0.8f * sc, 2.8f * sc, strokePaint)
            canvas.drawLine(lx + 0.8f * sc, 2.8f * sc, tipX, 4.4f * sc, strokePaint)
        }

        // Twin long sweeping translucent whip antennae!
        val antWave = sin(s.phase) * 1.8f * sc
        strokePaint.color = withAlpha(0xFFFFE4D8.toInt(), if (fog > 0.3f) 140 else 205)
        strokePaint.strokeWidth = 0.78f
        detailPath.rewind()
        detailPath.moveTo(7.4f * sc, -0.6f * sc)
        detailPath.quadTo(12.2f * sc, -4.8f * sc, 16.5f * sc, -3.4f * sc + antWave)
        canvas.drawPath(detailPath, strokePaint)
        detailPath.rewind()
        detailPath.moveTo(7.0f * sc, 0.2f * sc)
        detailPath.quadTo(11.5f * sc, -2.2f * sc, 14.8f * sc, -0.2f * sc - antWave * 0.7f)
        canvas.drawPath(detailPath, strokePaint)

        // Bright dark stalked eye dot
        fillPaint.color = 0xFF100E0E.toInt()
        canvas.drawCircle(6.2f * sc, -1.2f * sc, 0.88f * sc, fillPaint)
        canvas.restore()
    }

    private fun drawMysterySnail(canvas: Canvas) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val sx = tankX + snail.normX * tankW
        val sy = if (snail.plane == SurfacePlane.FRONT_GLASS || snail.plane == SurfacePlane.BACK_GLASS) {
            waterY + snail.normY * waterSpan
        } else {
            sandFloorYAtZ(snail.zDepth) + tankH * 0.008f
        }
        val sc = (tankW * 0.0024f).coerceIn(0.85f, 2.4f) * perspScale(snail.zDepth)
        val fog = depthFog(snail.zDepth)
        val shellCol = TimeOfDayPalette.lerpColor(0xFFDDA846.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val shellDark = TimeOfDayPalette.lerpColor(0xFFA67426.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val footCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFE6D8BC.toInt(), aqPal.fogColor, fog), 222)

        canvas.save()
        canvas.translate(sx, sy)

        if (snail.plane == SurfacePlane.FRONT_GLASS) {
            // FRONT-GLASS VENTRAL VIEW: Translucent rippling muscular foot + tiny pulsing radula mouth + golden shell behind!
            canvas.rotate(snail.angleRad * (180f / PI.toFloat()) + 90f)
            // Golden spiral shell peeking behind the gliding foot
            fillPaint.color = shellCol
            canvas.drawCircle(1.8f * sc, 1.2f * sc, 6.4f * sc, fillPaint)
            strokePaint.color = aqPal.contour; strokePaint.strokeWidth = 0.9f
            canvas.drawCircle(1.8f * sc, 1.2f * sc, 6.4f * sc, strokePaint)

            // Rippling pale translucent muscular foot pressed flat to the front glass!
            fillPaint.color = footCol
            canvas.drawOval(-4.4f * sc, -9.2f * sc, 4.4f * sc, 8.6f * sc, fillPaint)
            strokePaint.color = withAlpha(shellDark, 120)
            canvas.drawOval(-4.4f * sc, -9.2f * sc, 4.4f * sc, 8.6f * sc, strokePaint)

            if (snail.retractTimer <= 0f) {
                // Tiny pulsing rasping radula mouth + long sweeping sensory tentacles!
                val mPulse = 1f + sin(snail.phase * 2.6f) * 0.2f
                fillPaint.color = 0xFFD49A8E.toInt()
                canvas.drawOval(-1.6f * sc * mPulse, -8.2f * sc, 1.6f * sc * mPulse, -6.0f * sc, fillPaint)
                strokePaint.color = footCol
                strokePaint.strokeWidth = 0.95f
                val sway = sin(snail.phase) * 2.0f * sc
                detailPath.rewind()
                detailPath.moveTo(-2.2f * sc, -8.8f * sc); detailPath.quadTo(-5.5f * sc, -13.5f * sc, -7.2f * sc + sway, -16.2f * sc)
                canvas.drawPath(detailPath, strokePaint)
                detailPath.rewind()
                detailPath.moveTo(2.2f * sc, -8.8f * sc); detailPath.quadTo(5.5f * sc, -13.5f * sc, 7.2f * sc - sway, -16.2f * sc)
                canvas.drawPath(detailPath, strokePaint)
            }
        } else {
            // PROFILE / BACK-GLASS VIEW: Multi-whorl golden-amber logarithmic spiral shell + sweeping tentacles!
            if (snail.plane == SurfacePlane.BACK_GLASS) {
                canvas.rotate(snail.angleRad * (180f / PI.toFloat()) + 90f)
            } else {
                canvas.scale(snail.dir, 1f)
            }
            if (snail.retractTimer <= 0f) {
                fillPaint.color = footCol
                canvas.drawOval(-8.2f * sc, -1.0f * sc, 9.2f * sc, 3.8f * sc, fillPaint)
                strokePaint.color = footCol
                strokePaint.strokeWidth = 0.95f
                val sway = sin(snail.phase) * 1.6f * sc
                detailPath.rewind()
                detailPath.moveTo(7.4f * sc, 0f); detailPath.quadTo(11.5f * sc, -2.5f * sc, 14.2f * sc, -4.5f * sc + sway)
                canvas.drawPath(detailPath, strokePaint)
                detailPath.rewind()
                detailPath.moveTo(7.8f * sc, 1.0f * sc); detailPath.quadTo(11.2f * sc, -0.5f * sc, 13.0f * sc, -1.8f * sc - sway)
                canvas.drawPath(detailPath, strokePaint)
            }
            // Sculpted multi-whorl golden spiral shell with sepia banding & top highlight
            fillPaint.color = shellCol
            canvas.drawOval(-6.8f * sc, -9.2f * sc, 5.2f * sc, 2.2f * sc, fillPaint)
            fillPaint.color = 0x45FFF8DC
            canvas.drawOval(-4.8f * sc, -8.2f * sc, 2.2f * sc, -3.5f * sc, fillPaint)
            strokePaint.color = shellDark
            strokePaint.strokeWidth = 1.05f
            canvas.drawOval(-6.8f * sc, -9.2f * sc, 5.2f * sc, 2.2f * sc, strokePaint)
            canvas.drawCircle(-2.2f * sc, -3.5f * sc, 3.0f * sc, strokePaint)
            canvas.drawCircle(-3.0f * sc, -3.5f * sc, 1.2f * sc, strokePaint)
        }
        canvas.restore()
    }

    private fun drawSandPuffs(canvas: Canvas) {
        for (sp in sandPuffs) {
            if (!sp.active) continue
            val life = 1f - (sp.age / sp.maxAge).coerceIn(0f, 1f)
            fillPaint.color = (aqPal.sandTop and 0x00FFFFFF) or ((life * 125f).toInt().coerceIn(0, 140) shl 24)
            canvas.drawCircle(sp.x, sp.y, (tankW * 0.0045f * (1.2f - life * 0.4f)).coerceAtLeast(1.4f), fillPaint)
        }
    }

    // =========================================================================
    // FLOATING CANOPY, BUBBLE NEST, BUBBLES, GLASS FRAME & RARE CAT
    // =========================================================================

    private fun drawFloatingCanopyAndBubbleNest(canvas: Canvas) {
        val padRx = tankW * 0.025f
        val padRy = padRx * 0.28f

        for (i in floaterLiveFracs.indices) {
            val frac = floaterLiveFracs[i]
            val fx = tankX + frac * tankW
            val wIdx = (frac * (waveN - 1)).roundToInt().coerceIn(0, waveN - 1)
            val fy = waterY + waveH[wIdx]

            strokePaint.color = 0x7284B494
            strokePaint.strokeWidth = 0.9f
            for (r in -1..1) {
                val sway = sin(simTime * 1.0f + i + r * 0.8f) * (tankW * 0.012f)
                val rootLen = tankH * (0.092f + (i % 2) * 0.036f)
                detailPath.rewind()
                detailPath.moveTo(fx + r * padRx * 0.36f, fy + padRy)
                detailPath.quadTo(fx + r * padRx * 0.45f + sway * 0.5f, fy + rootLen * 0.55f, fx + r * padRx * 0.55f + sway, fy + rootLen)
                canvas.drawPath(detailPath, strokePaint)
            }

            val rx = padRx * (0.95f + (i % 2) * 0.28f)
            fillPaint.color = if (i % 2 == 0) aqPal.anubiasHi else aqPal.plantFront
            canvas.drawOval(fx - rx, fy - padRy, fx + rx, fy + padRy, fillPaint)
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 0.85f
            canvas.drawOval(fx - rx, fy - padRy, fx + rx, fy + padRy, strokePaint)

            // Dainty daytime white micro-blossoms perched on top of select floating Frogbit pads!
            if (aqPal.isDaylight && (i == 1 || i == 4)) {
                val br = (padRx * 0.22f).coerceIn(2.0f, 5.2f)
                val by = fy - padRy * 1.15f
                fillPaint.color = 0xF2FFFDF6.toInt()
                canvas.drawCircle(fx - br * 0.85f, by, br * 0.62f, fillPaint)
                canvas.drawCircle(fx + br * 0.85f, by, br * 0.62f, fillPaint)
                canvas.drawCircle(fx, by - br * 0.72f, br * 0.62f, fillPaint)
                canvas.drawCircle(fx, by + br * 0.35f, br * 0.56f, fillPaint)
                fillPaint.color = 0xFFF4C844.toInt()
                canvas.drawCircle(fx, by - br * 0.12f, br * 0.38f, fillPaint)
            }
        }

        // Dynamic Living Betta Surface Bubble Nest tucked right under the drifting right Frogbit canopy!
        strokePaint.color = aqPal.bubbleColor
        strokePaint.strokeWidth = 0.88f
        val nestBaseX = tankX + (floaterLiveFracs[3] + 0.025f) * tankW
        val nestR = (tankW * 0.0044f).coerceIn(1.5f, 3.1f)
        val count = bubbleNestCount.coerceIn(6, 16)
        for (bn in 0 until count) {
            val colIdx = bn % 8
            val rowIdx = bn / 8
            val bx = nestBaseX + colIdx * nestR * 1.90f + rowIdx * nestR * 0.9f
            val by = waterY + nestR * (1.2f + (colIdx % 2) * 0.75f + rowIdx * 1.45f)
            canvas.drawCircle(bx, by, nestR * (0.92f + (bn % 3) * 0.12f), strokePaint)
        }
    }

    private fun drawBubblesAndPellets(canvas: Canvas) {
        strokePaint.color = aqPal.bubbleColor
        strokePaint.strokeWidth = 1.0f
        for (b in bubbles) {
            if (b.active) canvas.drawCircle(b.x, b.y, b.r, strokePaint)
        }
        for (p in pellets) {
            if (!p.active) continue
            val ps = perspScale(p.z)
            if (p.isWafer) {
                val rx = (tankW * 0.012f * ps).coerceIn(3.8f, 10f)
                val ry = rx * 0.48f
                fillPaint.color = 0xFF5A8A4E.toInt()
                canvas.drawOval(p.x - rx, p.y - ry, p.x + rx, p.y + ry, fillPaint)
                strokePaint.color = aqPal.contour
                canvas.drawOval(p.x - rx, p.y - ry, p.x + rx, p.y + ry, strokePaint)
            } else {
                fillPaint.color = 0xFFD99642.toInt()
                canvas.drawCircle(p.x, p.y, (tankW * 0.0056f * ps).coerceIn(2.0f, 4.8f), fillPaint)
            }
        }
    }

    private fun drawMeniscusHighlight(canvas: Canvas) {
        shapePath.rewind()
        for (i in 0 until waveN) {
            val wx = tankX + (i.toFloat() / (waveN - 1).toFloat()) * tankW
            val wy = waterY + waveH[i] + sin(simTime * 1.35f + i * 0.24f) * (tankH * 0.0018f)
            if (i == 0) shapePath.moveTo(wx, wy) else shapePath.lineTo(wx, wy)
        }
        strokePaint.color = aqPal.glassEdge
        strokePaint.strokeWidth = (tankW * 0.0038f).coerceIn(1.4f, 2.8f)
        canvas.drawPath(shapePath, strokePaint)
    }

    private fun drawGlassFrame(canvas: Canvas) {
        val wallThick = (tankW * 0.014f).coerceIn(4f, 10f)
        fillPaint.color = aqPal.glassTint
        canvas.drawRect(tankX, tankY, tankX + wallThick, tankY + tankH, fillPaint)
        canvas.drawRect(tankX + tankW - wallThick, tankY, tankX + tankW, tankY + tankH, fillPaint)
        canvas.drawRect(tankX, tankY + tankH - wallThick, tankX + tankW, tankY + tankH, fillPaint)

        // Subtle diagonal low-iron glass reflection sheen
        if (!aqPal.isAmoled) {
            fillPaint.color = 0x0CFFFFFF
            shapePath.rewind()
            shapePath.moveTo(tankX + tankW * 0.08f, tankY + 2f)
            shapePath.lineTo(tankX + tankW * 0.17f, tankY + 2f)
            shapePath.lineTo(tankX + 2f, tankY + tankH * 0.34f)
            shapePath.lineTo(tankX + 2f, tankY + tankH * 0.18f)
            shapePath.close()
            canvas.drawPath(shapePath, fillPaint)
        }

        strokePaint.color = aqPal.glassEdge
        strokePaint.strokeWidth = (tankW * 0.0046f).coerceIn(1.8f, 3.6f)
        canvas.drawRect(tankX, tankY, tankX + tankW, tankY + tankH, strokePaint)
    }

    private fun drawCatBehindGlass(canvas: Canvas) {
        if (catRise <= 0.01f) return
        val easeRise = easeInOutCubic(catRise)
        val rimX = if (catSide > 0f) tankX + tankW * 0.76f else tankX + tankW * 0.24f
        val catUnit = (tankW * 0.072f).coerceIn(22f, 68f)
        val headY = tankY - catUnit * 0.10f + (1f - easeRise) * (catUnit * 2.1f)

        // Compact, cozy refracted shoulders peeking right behind the upper glass rim (no elongated torso!)
        if (easeRise > 0.22f) {
            canvas.save()
            canvas.clipRect(tankX + 2f, tankY + 2f, tankX + tankW - 2f, tankY + tankH - 2f)
            fillPaint.color = (aqPal.catBody and 0x00FFFFFF) or ((easeRise * 44f).toInt().coerceIn(0, 50) shl 24)
            canvas.drawOval(
                rimX + catSide * catUnit * 0.18f - catUnit * 1.08f,
                tankY - catUnit * 0.32f,
                rimX + catSide * catUnit * 0.18f + catUnit * 1.08f,
                tankY + catUnit * 1.85f,
                fillPaint
            )
            canvas.restore()
        }

        canvas.save()
        canvas.clipRect(0f, 0f, lastWidth, tankY + 2f)
        canvas.translate(rimX, headY)
        canvas.scale(catSide, 1f)
        canvas.rotate(catHeadTiltDeg)

        val twitch = sin(simTime * 28f) * catEarTwitch * (catUnit * 0.08f)
        shapePath.rewind()
        shapePath.moveTo(-catUnit * 0.85f, -catUnit * 0.44f)
        shapePath.quadTo(-catUnit * 1.04f, -catUnit * 1.12f, -catUnit * 0.88f + twitch, -catUnit * 1.44f)
        shapePath.quadTo(-catUnit * 0.54f, -catUnit * 1.18f, -catUnit * 0.34f, -catUnit * 0.90f)
        shapePath.quadTo(0f, -catUnit * 1.02f, catUnit * 0.34f, -catUnit * 0.90f)
        shapePath.quadTo(catUnit * 0.56f, -catUnit * 1.22f, catUnit * 0.90f - twitch, -catUnit * 1.46f)
        shapePath.quadTo(catUnit * 1.04f, -catUnit * 1.06f, catUnit * 0.85f, -catUnit * 0.40f)
        shapePath.quadTo(catUnit * 0.98f, catUnit * 0.18f, catUnit * 0.70f, catUnit * 0.50f)
        shapePath.lineTo(-catUnit * 0.70f, catUnit * 0.50f)
        shapePath.quadTo(-catUnit * 0.98f, catUnit * 0.18f, -catUnit * 0.85f, -catUnit * 0.44f)
        shapePath.close()

        fillPaint.color = aqPal.catBody
        canvas.drawPath(shapePath, fillPaint)
        strokePaint.color = aqPal.catRim
        strokePaint.strokeWidth = (catUnit * 0.045f).coerceIn(1.2f, 2.8f)
        canvas.drawPath(shapePath, strokePaint)

        val lx = catEyeLookX * catSide * (catUnit * 0.095f)
        val ly = catEyeLookY * (catUnit * 0.070f)
        val isBlinking = catBlinkDur > 0f
        for (side in -1..1 step 2) {
            val ex = side * catUnit * 0.34f
            val ey = -catUnit * 0.32f
            val erx = catUnit * 0.185f; val ery = catUnit * 0.145f
            if (isBlinking) {
                // Slow feline amber eye blink!
                strokePaint.color = aqPal.catEye
                strokePaint.strokeWidth = (catUnit * 0.042f).coerceIn(1.2f, 2.5f)
                canvas.drawLine(ex - erx * 0.9f, ey, ex + erx * 0.9f, ey, strokePaint)
            } else {
                fillPaint.color = aqPal.catEye
                canvas.drawOval(ex - erx, ey - ery, ex + erx, ey + ery, fillPaint)
                fillPaint.color = 0xFF090C10.toInt()
                canvas.drawOval(ex + lx - erx * 0.32f, ey + ly - ery * 0.78f, ex + lx + erx * 0.32f, ey + ly + ery * 0.78f, fillPaint)
                fillPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(ex + lx + erx * 0.18f, ey + ly - ery * 0.28f, erx * 0.16f, fillPaint)
            }
        }

        strokePaint.color = aqPal.catRim
        strokePaint.strokeWidth = (catUnit * 0.024f).coerceIn(0.8f, 1.6f)
        for (side in -1..1 step 2) {
            canvas.drawLine(side * catUnit * 0.54f, -catUnit * 0.04f, side * catUnit * 1.15f, -catUnit * 0.14f, strokePaint)
            canvas.drawLine(side * catUnit * 0.54f, catUnit * 0.06f, side * catUnit * 1.18f, catUnit * 0.12f, strokePaint)
        }
        canvas.restore()
    }

    /** Short, cute gently-curled tail tip peeking beside the lower corner while the cat watches! */
    private fun drawCatTailPeek(canvas: Canvas) {
        if (catRise < 0.32f) return
        val easeRise = easeInOutCubic(((catRise - 0.32f) / 0.68f).coerceIn(0f, 1f))
        val edgeX = if (catSide > 0f) tankX + tankW else tankX
        val baseY = tankY + tankH - tankH * 0.055f
        val tailLen = (tankW * 0.028f) * easeRise
        val swish = sin(simTime * 1.9f) * (tailLen * 0.38f)

        detailPath.rewind()
        detailPath.moveTo(edgeX - catSide * 1.5f, baseY)
        detailPath.cubicTo(
            edgeX + catSide * tailLen * 0.75f, baseY - tailLen * 0.18f,
            edgeX + catSide * (tailLen * 0.85f + swish * 0.30f), baseY - tailLen * 0.68f,
            edgeX + catSide * (tailLen * 0.38f + swish), baseY - tailLen * 1.02f
        )
        strokePaint.color = aqPal.catBody
        strokePaint.strokeWidth = (tankW * 0.019f).coerceIn(5.5f, 13f)
        canvas.drawPath(detailPath, strokePaint)
        strokePaint.color = withAlpha(aqPal.catRim, 105)
        strokePaint.strokeWidth = 0.95f
        canvas.drawPath(detailPath, strokePaint)
    }

    private fun drawCatPawOverlay(canvas: Canvas) {
        if (catRise < 0.45f) return
        val rimX = if (catSide > 0f) tankX + tankW * 0.76f else tankX + tankW * 0.24f
        val catUnit = (tankW * 0.072f).coerceIn(22f, 68f)
        val reach = easeInOutCubic(catPawDip)

        if (catActionIsGlassPat) {
            // MODE B: Compact Front-Glass Curiosity Paw-Pat (short cute paw with 4 pink toe-beans near upper rim!)
            if (reach <= 0.04f) return
            val patX = rimX - catSide * (catUnit * (0.38f + reach * 0.22f))
            val maxPatDrop = (catUnit * 0.76f).coerceAtMost(tankH * 0.135f)
            val targetPatY = waterY + maxPatDrop * (0.35f + (catGlassPatYFrac * 1.4f).coerceIn(0f, 0.65f))
            val patY = tankY + (targetPatY - tankY) * reach

            detailPath.rewind()
            detailPath.moveTo(rimX - catSide * catUnit * 0.24f, tankY - catUnit * 0.04f)
            detailPath.quadTo(rimX - catSide * catUnit * 0.48f, (tankY + patY) * 0.5f, patX, patY)
            strokePaint.color = aqPal.catBody
            strokePaint.strokeWidth = (catUnit * 0.36f).coerceIn(8.5f, 23f)
            canvas.drawPath(detailPath, strokePaint)

            val pr = catUnit * 0.28f
            fillPaint.color = aqPal.catBody
            canvas.drawCircle(patX, patY, pr, fillPaint)
            strokePaint.color = aqPal.catRim
            strokePaint.strokeWidth = (catUnit * 0.036f).coerceIn(1.0f, 2.2f)
            canvas.drawCircle(patX, patY, pr, strokePaint)

            // Cute soft pink/blush toe-beans & main paw pad pressed against the front glass!
            if (reach > 0.58f) {
                val beanAlpha = (((reach - 0.58f) * 2.4f).coerceIn(0f, 0.88f) * 255f).toInt()
                fillPaint.color = (0x00E8A4A8) or (beanAlpha shl 24)
                canvas.drawOval(patX - pr * 0.42f, patY + pr * 0.02f, patX + pr * 0.42f, patY + pr * 0.56f, fillPaint)
                for (toe in -1..2) {
                    val tx = patX + (toe - 0.5f) * pr * 0.42f
                    val ty = patY - pr * (0.34f - abs(toe - 0.5f) * 0.08f)
                    canvas.drawCircle(tx, ty, pr * 0.16f, fillPaint)
                }
                val tapA = (((reach - 0.66f) * 2.1f).coerceIn(0f, 0.55f) * 255f).toInt()
                if (tapA > 8) {
                    strokePaint.color = (0x00FFFFFF) or (tapA shl 24)
                    strokePaint.strokeWidth = 1.15f
                    canvas.drawCircle(patX, patY, pr * (1.22f + (reach - 0.66f) * 1.25f), strokePaint)
                }
            }
        } else {
            // MODE A: Short Natural Top-Rim Water Paw-Dip (tucked close under cheek, dips just into surface!)
            val pawX = rimX - catSide * (catUnit * (0.42f + reach * 0.22f))
            val pawY = tankY + catUnit * 0.04f + reach * (waterY - tankY + catUnit * 0.04f)

            detailPath.rewind()
            detailPath.moveTo(rimX - catSide * catUnit * 0.24f, tankY - catUnit * 0.05f)
            detailPath.quadTo(rimX - catSide * catUnit * 0.56f, tankY - catUnit * 0.16f + reach * catUnit * 0.16f, pawX, pawY)
            strokePaint.color = aqPal.catBody
            strokePaint.strokeWidth = (catUnit * 0.37f).coerceIn(9f, 24f)
            canvas.drawPath(detailPath, strokePaint)

            val prx = catUnit * 0.26f; val pry = catUnit * 0.19f
            fillPaint.color = aqPal.catBody
            canvas.drawOval(pawX - prx, pawY - pry + 2f, pawX + prx, pawY + pry + 2f, fillPaint)
            strokePaint.color = aqPal.catRim
            strokePaint.strokeWidth = (catUnit * 0.036f).coerceIn(1.0f, 2.2f)
            canvas.drawOval(pawX - prx, pawY - pry + 2f, pawX + prx, pawY + pry + 2f, strokePaint)

            if (reach > 0.62f) {
                val rAlpha = (((reach - 0.62f) * 2.0f).coerceIn(0f, 0.72f) * 255f).toInt()
                strokePaint.color = (0x00FFFFFF) or (rAlpha shl 24)
                strokePaint.strokeWidth = 1.3f
                val r1 = catUnit * (0.45f + reach * 0.42f)
                val r2 = catUnit * (0.76f + reach * 0.60f)
                canvas.drawOval(pawX - r1, waterY - r1 * 0.18f, pawX + r1, waterY + r1 * 0.18f, strokePaint)
                canvas.drawOval(pawX - r2, waterY - r2 * 0.18f, pawX + r2, waterY + r2 * 0.18f, strokePaint)
            }
        }
    }

    private fun easeInOutCubic(t: Float): Float {
        val u = t.coerceIn(0f, 1f)
        return if (u < 0.5f) {
            4f * u * u * u
        } else {
            val k = -2f * u + 2f
            1f - (k * k * k) * 0.5f
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun sqrtSafe(v: Float): Float = if (v <= 0f) 0f else sqrt(v)

    // =========================================================================
    // OPENGL ES 2.0 GPU BRIDGE (Native Resolution Baking + Zero-Alloc State)
    // =========================================================================

    internal fun stepSimulationForGpu(
        w: Float,
        h: Float,
        dt: Float,
        config: WallpaperConfig,
        snapshot: TimeOfDayPalette.TimeSnapshot,
        parallaxX: Float,
        parallaxY: Float,
        isBatterySaver: Boolean,
        isWallpaperMode: Boolean
    ) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        simTime += clampedDt
        if (simTime >= 86400f) simTime -= 86400f

        updateGeometry(w.coerceAtLeast(240f), h.coerceAtLeast(320f), config.waterlinePercent, isWallpaperMode, parallaxX, parallaxY)
        if (!initialized) {
            initializeEntities()
            initialized = true
        }
        val activeBettaCount = if (config.heroFishCount <= 4) 2 else 3
        resolveAquariumPalette(config, snapshot)
        updateSimulation(clampedDt, activeBettaCount, config.enableBottomFeeders, config.enableCatVisitor, isBatterySaver)

        // Build unified depth-sorted draw queue (identical to Canvas path, zero allocations!)
        var qCount = 0
        fun enqueue(kind: Int, idx: Int, z: Float) {
            if (qCount < maxEntities) {
                drawKind[qCount] = kind
                drawIdx[qCount] = idx
                drawZ[qCount] = z
                qCount++
            }
        }
        enqueue(6, 0, 0.54f)
        enqueue(7, 0, 0.25f)
        enqueue(8, 0, 0.11f)
        for (i in 0 until activeBettaCount) enqueue(0, i, bettas[i].sortZ)
        for (i in rasboras.indices) enqueue(9, i, rasboras[i].sortZ)
        for (i in glassCats.indices) enqueue(10, i, glassCats[i].sortZ)
        enqueue(11, 0, kuhli.sortZ)
        if (config.enableBottomFeeders) {
            for (i in otos.indices) enqueue(1, i, otos[i].zDepth)
            enqueue(2, 0, pleco.zDepth)
            for (i in corys.indices) enqueue(3, i, corys[i].sortZ)
            for (i in shrimps.indices) enqueue(4, i, shrimps[i].zDepth)
            enqueue(5, 0, snail.zDepth)
        }
        for (i in 1 until qCount) {
            val kK = drawKind[i]; val kI = drawIdx[i]; val kZ = drawZ[i]
            var j = i - 1
            while (j >= 0 && drawZ[j] < kZ) {
                drawKind[j + 1] = drawKind[j]; drawIdx[j + 1] = drawIdx[j]; drawZ[j + 1] = drawZ[j]
                j--
            }
            drawKind[j + 1] = kK; drawIdx[j + 1] = kI; drawZ[j + 1] = kZ
        }
        gpuQueueCount = qCount
    }

    internal fun getGpuStaticKey(w: Int, h: Int, waterClarity: Float): Int {
        var k = w
        k = k * 31 + h
        k = k * 31 + tankY.roundToInt()
        k = k * 31 + tankW.roundToInt()
        k = k * 31 + tankH.roundToInt()
        k = k * 31 + (waterClarity * 20f).roundToInt()
        k = k * 31 + computeStaticPalHash()
        return k
    }

    internal fun getGpuAtlasKey(): Int {
        var k = morphVersion
        k = k * 31 + aqPal.contour
        k = k * 31 + aqPal.fernHi
        k = k * 31 + aqPal.fernDark
        k = k * 31 + aqPal.plantFront
        k = k * 31 + aqPal.cryptBronze
        k = k * 31 + aqPal.mossHi
        k = k * 31 + (if (aqPal.isAmoled) 1 else 0)
        return k
    }

    internal fun bakeGpuBackdropBitmap(w: Int, h: Int, waterClarity: Float, isBatterySaver: Boolean): Bitmap {
        // Exact Mali power-of-two 1024x2048 dithered RGB_565 (4.0 MB GPU vs ~30 MB NPOT RGBA_8888 — crisp & zero banding!)
        val texW = 1024
        val texH = 2048
        val bmp = Bitmap.createBitmap(texW, texH, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        c.scale(texW.toFloat() / w.coerceAtLeast(240).toFloat(), texH.toFloat() / h.coerceAtLeast(320).toFloat())
        val prevDitherFill = fillPaint.isDither
        val prevDitherGrad = gradPaint.isDither
        fillPaint.isDither = true
        gradPaint.isDither = true
        // Soften overhead beam slightly on pure-black AMOLED so there is no stark teal box behind top widgets
        val savedBeamTop = aqPal.beamTop
        val savedBeamBot = aqPal.beamBot
        if (aqPal.isAmoled) {
            aqPal.beamTop = withAlpha(savedBeamTop, ((savedBeamTop ushr 24) * 0.45f).toInt().coerceIn(8, 28))
            aqPal.beamBot = withAlpha(savedBeamBot, 0)
        }
        try {
            drawRoomAndLamp(c, enableBatteryIndicator = false, isCharging = false)
            c.save()
            c.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)
            drawStaticWaterAndSeams(c)
            drawStaticRaysAndShade(c, waterClarity, isBatterySaver)
            drawBackgroundFlora(c, isBatterySaver)
            drawStaticSubstrate(c)
            drawAdaGlassHardware(c)
            drawInteriorDepthVignette(c)
            c.restore()
        } finally {
            aqPal.beamTop = savedBeamTop
            aqPal.beamBot = savedBeamBot
            fillPaint.isDither = prevDitherFill
            gradPaint.isDither = prevDitherGrad
        }
        // Immediately free temporary bake-only radial bitmaps & gradients
        gradPaint.shader = null
        roomGrad = null; waterGrad = null; beamGrad = null; sandGrad = null
        cachedRoomH = -1f; cachedWaterSpan = -1f; cachedBeamSpan = -1f; cachedSandSpan = -1f; cachedHaloCol = 0
        wallHaloBitmap?.let { if (!it.isRecycled) it.recycle() }; wallHaloBitmap = null
        interiorVignetteBitmap?.let { if (!it.isRecycled) it.recycle() }; interiorVignetteBitmap = null
        return bmp
    }

    internal fun bakeGpuMidHardscapeBitmap(): Bitmap {
        val midTopY = tankY + tankH * 0.25f
        val midH = (tankH * 0.75f).coerceAtLeast(64f)
        val midW = tankW.coerceAtLeast(64f)
        // Exact Mali power-of-two 1024x512 RGBA_8888 (2.0 MB GPU vs 8.0 MB NPOT!)
        val texW = 1024
        val texH = 512
        val bmp = Bitmap.createBitmap(texW, texH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(texW.toFloat() / midW, texH.toFloat() / midH)
        c.translate(-tankX, -midTopY)
        drawSculptedStone(c, tankX + tankW * 0.76f, sandY - tankH * 0.042f, tankW * 0.095f, tankH * 0.052f)
        drawSculptedStone(c, tankX + tankW * 0.62f, sandY - tankH * 0.018f, tankW * 0.074f, tankH * 0.038f)
        drawSculptedStone(c, tankX + tankW * 0.86f, sandY - tankH * 0.068f, tankW * 0.068f, tankH * 0.040f)
        drawTaperedWoodCurve(c, 2, tankW * 0.016f, tankW * 0.005f, aqPal.woodDark)
        drawTaperedWoodCurve(c, 0, tankW * 0.024f, tankW * 0.0055f, aqPal.woodMid)
        drawTaperedWoodCurve(c, 1, tankW * 0.015f, tankW * 0.0040f, aqPal.woodRim)
        for (mt in mossTFracs) {
            val mx = evalWoodMainX(mt)
            val my = evalWoodMainY(mt) - tankH * 0.014f
            val mr = tankW * (0.024f + (1f - mt) * 0.012f)
            drawMossCushion(c, mx, my, mr)
        }
        drawMossCushion(c, tankX + tankW * 0.84f, sandY - tankH * 0.088f, tankW * 0.040f)
        drawAnubiasCluster(c, tankX + tankW * 0.64f, sandY - tankH * 0.13f, tankW * 0.00205f)
        drawAnubiasCluster(c, tankX + tankW * 0.45f, sandY - tankH * 0.10f, tankW * 0.00175f)
        return bmp
    }

    internal fun bakeGpuForeBotanicalsBitmap(): Bitmap {
        val foreTopY = tankY + tankH * 0.76f
        val foreH = (tankH * 0.24f).coerceAtLeast(32f)
        val foreW = tankW.coerceAtLeast(64f)
        // Exact Mali power-of-two 1024x256 RGBA_8888 (1.0 MB GPU vs 4.0 MB NPOT!)
        val texW = 1024
        val texH = 256
        val bmp = Bitmap.createBitmap(texW, texH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(texW.toFloat() / foreW, texH.toFloat() / foreH)
        c.translate(-tankX, -foreTopY)
        drawSculptedStone(c, tankX + tankW * 0.22f, sandY - tankH * 0.004f, tankW * 0.068f, tankH * 0.032f)
        drawMossCushion(c, tankX + tankW * 0.24f, sandY - tankH * 0.028f, tankW * 0.032f)
        drawCatappaLeaf(c, tankX + tankW * 0.38f, sandY + tankH * 0.024f, 9f)
        drawCatappaLeaf(c, tankX + tankW * 0.64f, sandY + tankH * 0.032f, -12f)
        drawAlderCone(c, tankX + tankW * 0.46f, sandY + tankH * 0.030f)
        drawAlderCone(c, tankX + tankW * 0.29f, sandY + tankH * 0.028f)
        return bmp
    }

    /**
     * Bakes EVERY Betta morph, community tankmate, front/back-glass cleaner view, swaying plant,
     * floating canopy pad, and particle stamp at crisp native resolution into one 2048x1024 RGBA_8888 atlas.
     * Reuses 100% of the hand-crafted Bezier Canvas painters with zero fogging so GLES shaders handle fog/sway!
     */
    internal fun bakeGpuSpriteAtlasBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val savedTankX = tankX; val savedTankY = tankY; val savedTankW = tankW
        val savedTankH = tankH; val savedWaterY = waterY; val savedSandY = sandY
        val savedSimTime = simTime

        isBakingAtlas = true
        try {
            tankX = 0f; tankY = 0f; tankW = 1100f; tankH = 1100f; waterY = 0f; sandY = 1100f; simTime = 0f

            // --- ROW 0: 3 Hero Bettas (512x256 each) + Floating Pad (256x256) + 4 Particle Stamps (128x128 each) ---
            val seg = bettaSegLen()
            for (bi in 0 until 3) {
                val src = bettas[bi]
                val tmp = BettaFish(
                    variety = src.variety, bodyCol = src.bodyCol, bodyHi = src.bodyHi,
                    finBase = src.finBase, finMid = src.finMid, finTip = src.finTip,
                    spotCol = src.spotCol, restAnchorIdx = 0, hideAnchorIdx = 0
                )
                val ox = bi * 512f
                val headX = ox + 340f
                val cy = 128f
                for (j in 0 until SPINE_N) {
                    tmp.nx[j] = headX - j * seg
                    tmp.ny[j] = cy
                    tmp.nz[j] = 0f
                }
                tmp.smoothFacing = 1f
                tmp.speed = 12f
                tmp.swimPhase = 0f
                tmp.pecPhase = 0f
                tmp.flare = 0.22f
                c.save()
                c.clipRect(ox + 2f, 2f, ox + 510f, 254f)
                drawArticulatedBetta(c, tmp, isBatterySaver = false)
                c.restore()
            }

            // Floating Frogbit/Salvinia pad + delicate wispy organic roots at [1536..1792, 0..256]
            c.save()
            c.clipRect(1538f, 2f, 1790f, 254f)
            val fcx = 1664f; val fcy = 44f
            val padRx = 48f; val padRy = 14f
            strokePaint.color = 0x7284B494
            strokePaint.strokeWidth = 1.35f
            for (r in -1..1) {
                val rootLen = 84f + (if (r == 0) 28f else 6f)
                val curveX = r * 14f
                detailPath.rewind()
                detailPath.moveTo(fcx + r * padRx * 0.34f, fcy + padRy * 0.7f)
                detailPath.quadTo(fcx + r * padRx * 0.48f + curveX * 0.6f, fcy + rootLen * 0.52f, fcx + r * padRx * 0.22f - curveX * 0.3f, fcy + rootLen)
                c.drawPath(detailPath, strokePaint)
            }
            fillPaint.color = aqPal.plantFront
            c.drawOval(fcx - padRx, fcy - padRy, fcx + padRx, fcy + padRy, fillPaint)
            fillPaint.color = aqPal.mossHi
            c.drawOval(fcx - padRx * 0.64f, fcy - padRy * 0.72f, fcx + padRx * 0.34f, fcy + padRy * 0.12f, fillPaint)
            strokePaint.color = aqPal.contour
            strokePaint.strokeWidth = 1.3f
            c.drawOval(fcx - padRx, fcy - padRy, fcx + padRx, fcy + padRy, strokePaint)
            fillPaint.color = 0xE8F6F2DF.toInt()
            c.drawCircle(fcx + padRx * 0.14f, fcy - padRy * 0.55f, 5.0f, fillPaint)
            fillPaint.color = 0xFFF2C94C.toInt()
            c.drawCircle(fcx + padRx * 0.14f, fcy - padRy * 0.55f, 2.2f, fillPaint)
            c.restore()

            // Particle 1: Soft radial disc [1792..1920, 0..128]
            gradPaint.shader = RadialGradient(1856f, 64f, 60f, 0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(1856f, 64f, 60f, gradPaint)
            gradPaint.shader = null

            // Particle 2: Crisp translucent glass bubble ring [1920..2048, 0..128]
            fillPaint.color = 0x22FFFFFF
            c.drawCircle(1984f, 64f, 50f, fillPaint)
            strokePaint.color = 0xE8FFFFFF.toInt()
            strokePaint.strokeWidth = 5.5f
            c.drawCircle(1984f, 64f, 48f, strokePaint)
            fillPaint.color = 0xF0FFFFFF.toInt()
            c.drawOval(1956f, 34f, 1978f, 50f, fillPaint)

            // Particle 3: Organic shimmering caustic patch [1792..1920, 128..256]
            gradPaint.shader = RadialGradient(1856f, 192f, 56f, 0xAAFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawOval(1802f, 152f, 1910f, 232f, gradPaint)
            gradPaint.shader = null
            strokePaint.color = 0x99FFFFFF.toInt()
            strokePaint.strokeWidth = 3.5f
            c.drawOval(1814f, 166f, 1898f, 218f, strokePaint)

            // Particle 4: Outlined pellet/wafer disc [1920..2048, 128..256]
            fillPaint.color = 0xFFFFFFFF.toInt()
            c.drawCircle(1984f, 192f, 44f, fillPaint)
            strokePaint.color = 0x8814201C.toInt()
            strokePaint.strokeWidth = 5f
            c.drawCircle(1984f, 192f, 44f, strokePaint)

            // --- ROW 1: 8 Community Tankmates (256x256 each) ---
            // [0..256, 256..512]: Active Shoal Fish
            c.save()
            c.clipRect(2f, 258f, 254f, 510f)
            val tmpRas = HarlequinRasbora(x = 128f, y = 384f, z = 0f, phase = 0f, smoothFacing = 1f, smoothPitch = 0f)
            drawHarlequinRasbora(c, tmpRas)
            c.restore()

            // [256..512, 256..512]: Active Pair Fish (Glass Catfish / Honey Gourami)
            c.save()
            c.clipRect(258f, 258f, 510f, 510f)
            c.translate(384f - 550f, 384f - 550f)
            val tmpPair = GlassCatfish(normX = 0.5f, normY = 0.5f, zDepth = 0f, phase = 0f, smoothFacing = 1f, smoothPitch = 0f)
            drawGlassCatfish(c, tmpPair)
            c.restore()

            // [512..768, 256..512]: Banded Kuhli Loach (baked straight horizontal for live GPU 10-joint bending!)
            val savedKx = kuhli.kx.copyOf(); val savedKy = kuhli.ky.copyOf(); val savedKz = kuhli.zDepth
            try {
                kuhli.zDepth = 0f
                for (i in 0 until KUHLI_N) {
                    kuhli.kx[i] = 732f - i * 21.0f
                    kuhli.ky[i] = 384f
                }
                c.save()
                c.clipRect(514f, 258f, 766f, 510f)
                drawKuhliLoach(c)
                c.restore()
            } finally {
                savedKx.copyInto(kuhli.kx); savedKy.copyInto(kuhli.ky); kuhli.zDepth = savedKz
            }

            // [768..1024, 256..512]: Otocinclus dead-level 0-deg Side/Transit View
            c.save()
            c.clipRect(770f, 258f, 1022f, 510f)
            c.translate(896f - 550f, 384f - 550f)
            val tmpOtoSide = OtoCleaner(
                SurfacePlane.TRANSIT, 0.5f, 0.5f, 0f, 0f, 0f,
                startX = 0f, startY = 0.5f, endX = 1f, endY = 0.5f, phase = 0f
            )
            drawOtocinclus(c, tmpOtoSide)
            c.restore()

            // [1024..1280, 256..512]: Star Cleaner (Pleco / Hillstream Loach) dead-level 0-deg Side/Wood + Row 3 Front/Back views
            val savedPlPlane = pleco.plane; val savedPlNx = pleco.normX; val savedPlNy = pleco.normY
            val savedPlZ = pleco.zDepth; val savedPlAng = pleco.angleRad; val savedPlPh = pleco.phase
            val savedPlSx = pleco.startX; val savedPlSy = pleco.startY; val savedPlEx = pleco.endX; val savedPlEy = pleco.endY
            try {
                pleco.normX = 0.5f; pleco.normY = 0.5f; pleco.zDepth = 0f; pleco.phase = 0f
                // Strictly horizontal 0-deg facing right (startX=0 -> endX=1, startY == endY!)
                pleco.startX = 0f; pleco.startY = 0.5f; pleco.endX = 1f; pleco.endY = 0.5f
                pleco.plane = SurfacePlane.TRANSIT; pleco.angleRad = 0f
                c.save(); c.clipRect(1026f, 258f, 1278f, 510f); c.translate(1152f - 550f, 384f - 550f)
                drawBristlenosePleco(c); c.restore()

                pleco.plane = SurfacePlane.FRONT_GLASS; pleco.angleRad = -PI.toFloat() * 0.5f
                c.save(); c.clipRect(514f, 770f, 766f, 1022f); c.translate(640f - 550f, 896f - 550f)
                drawBristlenosePleco(c); c.restore()

                pleco.plane = SurfacePlane.BACK_GLASS; pleco.angleRad = -PI.toFloat() * 0.5f
                c.save(); c.clipRect(770f, 770f, 1022f, 1022f); c.translate(896f - 550f, 896f - 550f)
                drawBristlenosePleco(c); c.restore()
            } finally {
                pleco.plane = savedPlPlane; pleco.normX = savedPlNx; pleco.normY = savedPlNy
                pleco.zDepth = savedPlZ; pleco.angleRad = savedPlAng; pleco.phase = savedPlPh
                pleco.startX = savedPlSx; pleco.startY = savedPlSy; pleco.endX = savedPlEx; pleco.endY = savedPlEy
            }

            // [1280..1536, 256..512]: Panda Corydoras
            c.save()
            c.clipRect(1282f, 258f, 1534f, 510f)
            val coryY0 = sandFloorYAtZ(0f) - tankH * 0.006f
            c.translate(1408f - 550f, 384f - coryY0)
            val tmpCory = CoryCatfish(0.5f, 0.95f, 0f, 0.5f, 0f, 1f, 0f, phase = 0f)
            drawCorydoras(c, tmpCory)
            c.restore()

            // [1536..1792, 256..512]: Active Designer Shrimp Morph
            c.save()
            c.clipRect(1538f, 258f, 1790f, 510f)
            val tmpShrimp = CherryShrimp(
                homeKind = 0, t = 0.5f, zDepth = 0f, dir = 1f,
                hopProgress = 0.5f, hopStartX = 1664f, hopEndX = 1664f,
                hopStartY = 384f + tankH * 0.046f, hopEndY = 384f + tankH * 0.046f, phase = 0f
            )
            drawCherryShrimp(c, tmpShrimp)
            c.restore()

            // [1792..2048, 256..512] & [1024..1280, 768..1024]: Mystery Snail Side + Front-Glass Ventral views
            val savedSnPlane = snail.plane; val savedSnNx = snail.normX; val savedSnNy = snail.normY
            val savedSnZ = snail.zDepth; val savedSnAng = snail.angleRad; val savedSnDir = snail.dir; val savedSnRet = snail.retractTimer
            try {
                snail.normX = 0.5f; snail.normY = 0.5f; snail.zDepth = 0f; snail.dir = 1f; snail.retractTimer = 0f
                snail.plane = SurfacePlane.STONE
                val snY0 = sandFloorYAtZ(0f) + tankH * 0.008f
                c.save(); c.clipRect(1794f, 258f, 2046f, 510f); c.translate(1920f - 550f, 384f - snY0)
                drawMysterySnail(c); c.restore()

                snail.plane = SurfacePlane.FRONT_GLASS; snail.angleRad = -PI.toFloat() * 0.5f
                c.save(); c.clipRect(1026f, 770f, 1278f, 1022f); c.translate(1152f - 550f, 896f - 550f)
                drawMysterySnail(c); c.restore()
            } finally {
                snail.plane = savedSnPlane; snail.normX = savedSnNx; snail.normY = savedSnNy
                snail.zDepth = savedSnZ; snail.angleRad = savedSnAng; snail.dir = savedSnDir; snail.retractTimer = savedSnRet
            }

            // --- ROW 2: Swaying Botanicals (512x256 each, root anchored at bottom y = 758) ---
            c.save(); c.clipRect(2f, 514f, 510f, 766f)
            drawJavaFernCluster(c, 256f, 756f, 218f, isBatterySaver = false)
            c.restore()

            c.save(); c.clipRect(514f, 514f, 1022f, 766f)
            drawCryptocoryneRosette(c, 768f, 754f, 4.6f)
            c.restore()

            c.save(); c.clipRect(1026f, 514f, 1534f, 766f)
            drawHairgrassTuft(c, 1280f, 758f, 210f)
            c.restore()

            c.save(); c.clipRect(1538f, 514f, 2046f, 766f)
            sandY = 760f
            drawVallisneriaGroup(c, 1792f, 224f, 4, aqPal.plantFront, 0f, 2.55f, 16f)
            sandY = 1100f
            c.restore()

            // --- ROW 3: Front/Back Glass Oto views + Solid White Utility Tile ---
            c.save(); c.clipRect(2f, 770f, 254f, 1022f); c.translate(128f - 550f, 896f - 550f)
            drawOtocinclus(c, OtoCleaner(SurfacePlane.FRONT_GLASS, 0.5f, 0.5f, 0f, -PI.toFloat() * 0.5f, 0f, phase = 0f))
            c.restore()

            c.save(); c.clipRect(258f, 770f, 510f, 1022f); c.translate(384f - 550f, 896f - 550f)
            drawOtocinclus(c, OtoCleaner(SurfacePlane.BACK_GLASS, 0.5f, 0.5f, 0f, -PI.toFloat() * 0.5f, 0f, phase = 0f))
            c.restore()

            fillPaint.color = 0xFFFFFFFF.toInt()
            c.drawRect(1288f, 776f, 1528f, 1016f, fillPaint)
        } finally {
            isBakingAtlas = false
            tankX = savedTankX; tankY = savedTankY; tankW = savedTankW
            tankH = savedTankH; waterY = savedWaterY; sandY = savedSandY
            simTime = savedSimTime
        }
        return bmp
    }

    internal fun renderLiveBettaTile(
        idx: Int,
        targetBmp: Bitmap,
        targetCanvas: Canvas,
        outBounds: FloatArray,
        isBatterySaver: Boolean
    ) {
        val b = bettas[idx]
        var minX = b.nx[0]; var maxX = b.nx[0]
        var minY = b.ny[0]; var maxY = b.ny[0]
        for (i in 1 until SPINE_N) {
            val x = b.nx[i]; val y = b.ny[i]
            if (x < minX) minX = x else if (x > maxX) maxX = x
            if (y < minY) minY = y else if (y > maxY) maxY = y
        }
        // Bias center slightly toward tail so sweeping Halfmoon/Crowntail/Dumbo veils stay 100% inside tile!
        val cx = (minX + maxX) * 0.5f + (b.nx[SPINE_N - 1] - b.nx[0]) * 0.24f
        val cy = (minY + maxY) * 0.5f + (b.ny[SPINE_N - 1] - b.ny[0]) * 0.14f
        val unitLen = (tankW * 0.074f).coerceIn(24f, 76f)
        val sc = perspScale(b.nz[2])
        val worldSpan = (unitLen * 3.85f * sc).coerceIn(130f, 340f)
        val half = worldSpan * 0.5f

        targetBmp.eraseColor(0)
        val bmpScale = targetBmp.width.toFloat() / worldSpan
        targetCanvas.save()
        targetCanvas.scale(bmpScale, bmpScale)
        targetCanvas.translate(half - cx, half - cy)
        drawArticulatedBetta(targetCanvas, b, isBatterySaver)
        targetCanvas.restore()

        outBounds[0] = cx - half
        outBounds[1] = cy - half
        outBounds[2] = cx + half
        outBounds[3] = cy + half
    }

    internal fun renderLiveKuhliTile(
        targetBmp: Bitmap,
        targetCanvas: Canvas,
        outBounds: FloatArray
    ) {
        var minX = kuhli.kx[0]; var maxX = kuhli.kx[0]
        var minY = kuhli.ky[0]; var maxY = kuhli.ky[0]
        for (i in 1 until KUHLI_N) {
            val x = kuhli.kx[i]; val y = kuhli.ky[i]
            if (x < minX) minX = x else if (x > maxX) maxX = x
            if (y < minY) minY = y else if (y > maxY) maxY = y
        }
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val span = maxOf(maxX - minX, maxY - minY) + (tankW * 0.06f).coerceIn(28f, 64f)
        val worldSpan = span.coerceIn(100f, 300f)
        val half = worldSpan * 0.5f

        targetBmp.eraseColor(0)
        val bmpScale = targetBmp.width.toFloat() / worldSpan
        targetCanvas.save()
        targetCanvas.scale(bmpScale, bmpScale)
        targetCanvas.translate(half - cx, half - cy)
        drawKuhliLoach(targetCanvas)
        targetCanvas.restore()

        outBounds[0] = cx - half
        outBounds[1] = cy - half
        outBounds[2] = cx + half
        outBounds[3] = cy + half
    }

    internal fun renderGpuCatOverlay(target: Bitmap, fullW: Float, fullH: Float) {
        target.eraseColor(0)
        if (catState == CatState.HIDDEN) return
        val c = Canvas(target)
        val sx = target.width.toFloat() / fullW.coerceAtLeast(1f)
        val sy = target.height.toFloat() / fullH.coerceAtLeast(1f)
        c.scale(sx, sy)
        c.save()
        c.clipRect(0f, 0f, fullW, tankY + 2f)
        drawCatBehindGlass(c)
        c.restore()
        drawCatTailPeek(c)
        drawCatPawOverlay(c)
    }

    // Zero-allocation read-only accessors for AquariumGlesRenderer
    internal val gpuTankX: Float get() = tankX
    internal val gpuTankY: Float get() = tankY
    internal val gpuTankW: Float get() = tankW
    internal val gpuTankH: Float get() = tankH
    internal val gpuWaterY: Float get() = waterY
    internal val gpuSandY: Float get() = sandY
    internal val gpuLampY: Float get() = lampY
    internal val gpuLampW: Float get() = lampW
    internal val gpuLampPulseTimer: Float get() = lampPulseTimer
    internal val gpuSimTime: Float get() = simTime
    internal val gpuLeftPlantBend: Float get() = leftPlantBend
    internal val gpuRightPlantBend: Float get() = rightPlantBend
    internal val gpuFogColor: Int get() = aqPal.fogColor
    internal val gpuCausticColor: Int get() = aqPal.caustic
    internal val gpuGlassEdgeColor: Int get() = aqPal.glassEdge
    internal val gpuGlassTintColor: Int get() = aqPal.glassTint
    internal val gpuLampGlowColor: Int get() = aqPal.lampGlow
    internal val gpuBubbleColor: Int get() = aqPal.bubbleColor
    internal val gpuMoteColor: Int get() = aqPal.moteColor
    internal val gpuIsAmoled: Boolean get() = aqPal.isAmoled
    internal val gpuIsNight: Boolean get() = aqPal.isNight
    internal val gpuCatActive: Boolean get() = catState != CatState.HIDDEN
    internal val gpuBubbleNestCount: Int get() = bubbleNestCount
    internal val gpuQCount: Int get() = gpuQueueCount
    internal fun gpuDrawKindAt(q: Int): Int = drawKind[q]
    internal fun gpuDrawIdxAt(q: Int): Int = drawIdx[q]
    internal fun gpuBettaSpineX(idx: Int): FloatArray = bettas[idx].nx
    internal fun gpuBettaSpineY(idx: Int): FloatArray = bettas[idx].ny
    internal fun gpuBettaSpineZ(idx: Int): FloatArray = bettas[idx].nz
    internal fun gpuBettaSmoothFacing(idx: Int): Float = bettas[idx].smoothFacing
    internal fun gpuBettaSwimPhase(idx: Int): Float = bettas[idx].swimPhase
    internal fun gpuBettaSpeed(idx: Int): Float = bettas[idx].speed
    internal fun gpuBettaFlare(idx: Int): Float = bettas[idx].flare
    internal fun gpuBettaBodyCol(idx: Int): Int = bettas[idx].bodyCol
    internal fun gpuBettaSegLen(): Float = bettaSegLen()
    internal fun gpuRasboraX(idx: Int): Float = rasboras[idx].x
    internal fun gpuRasboraY(idx: Int): Float = rasboras[idx].y
    internal fun gpuRasboraZ(idx: Int): Float = rasboras[idx].z
    internal fun gpuRasboraFacing(idx: Int): Float = rasboras[idx].smoothFacing
    internal fun gpuRasboraPitch(idx: Int): Float = rasboras[idx].smoothPitch
    internal fun gpuRasboraPhase(idx: Int): Float = rasboras[idx].phase
    internal fun gpuGlassCatX(idx: Int): Float = tankX + glassCats[idx].normX * tankW
    internal fun gpuGlassCatY(idx: Int): Float = waterY + glassCats[idx].normY * (sandY - waterY).coerceAtLeast(60f)
    internal fun gpuGlassCatZ(idx: Int): Float = glassCats[idx].zDepth
    internal fun gpuGlassCatFacing(idx: Int): Float = glassCats[idx].smoothFacing
    internal fun gpuGlassCatPitch(idx: Int): Float = glassCats[idx].smoothPitch + sin(glassCats[idx].phase * 0.35f) * 2.0f
    internal fun gpuGlassCatPhase(idx: Int): Float = glassCats[idx].phase
    internal val gpuKuhliX: FloatArray get() = kuhli.kx
    internal val gpuKuhliY: FloatArray get() = kuhli.ky
    internal val gpuKuhliZ: Float get() = kuhli.zDepth
    internal fun gpuOtoX(idx: Int): Float = tankX + otos[idx].normX * tankW
    internal fun gpuOtoY(idx: Int): Float = waterY + otos[idx].normY * (sandY - waterY).coerceAtLeast(60f)
    internal fun gpuOtoZ(idx: Int): Float = otos[idx].zDepth
    internal fun gpuOtoAngleRad(idx: Int): Float = otos[idx].angleRad
    internal fun gpuOtoPhase(idx: Int): Float = otos[idx].phase
    internal fun gpuOtoPlaneKind(idx: Int): Int = when (otos[idx].plane) {
        SurfacePlane.FRONT_GLASS -> 0
        SurfacePlane.BACK_GLASS -> 1
        SurfacePlane.LEFT_GLASS -> 2
        SurfacePlane.RIGHT_GLASS -> 3
        else -> 4 // TRANSIT
    }
    internal fun gpuOtoTransitAngleRad(idx: Int): Float = atan2(otos[idx].endY - otos[idx].startY, otos[idx].endX - otos[idx].startX)
    internal fun gpuOtoTransitFacingRight(idx: Int): Boolean = otos[idx].endX >= otos[idx].startX
    internal fun gpuPlecoX(): Float = if (pleco.plane == SurfacePlane.WOOD) {
        // evalWoodMainAng points UP-LEFT (~-140 deg); +PI points DOWN-RIGHT (~+40 deg) so (sin, -cos) is strictly UPWARD onto top bark!
        val rightAng = evalWoodMainAng(pleco.woodT) + PI.toFloat()
        val off = (tankW * 0.015f).coerceIn(7f, 18f)
        evalWoodMainX(pleco.woodT) + sin(rightAng) * off
    } else tankX + pleco.normX * tankW
    internal fun gpuPlecoY(): Float = if (pleco.plane == SurfacePlane.WOOD) {
        val rightAng = evalWoodMainAng(pleco.woodT) + PI.toFloat()
        val off = (tankW * 0.015f).coerceIn(7f, 18f)
        evalWoodMainY(pleco.woodT) - cos(rightAng) * off
    } else waterY + pleco.normY * (sandY - waterY).coerceAtLeast(60f)
    internal fun gpuPlecoZ(): Float = pleco.zDepth
    internal fun gpuPlecoAngleRad(): Float = when (pleco.plane) {
        SurfacePlane.WOOD -> evalWoodMainAng(pleco.woodT) + PI.toFloat()
        SurfacePlane.TRANSIT -> atan2(pleco.endY - pleco.startY, pleco.endX - pleco.startX)
        else -> pleco.angleRad
    }
    internal fun gpuPlecoDir(): Float = when (pleco.plane) {
        // Increasing woodT climbs UP-LEFT -> flipX = true (dir = -1); decreasing woodT creeps DOWN-RIGHT -> flipX = false (dir = +1)
        SurfacePlane.WOOD -> -pleco.woodDir
        SurfacePlane.TRANSIT -> if (pleco.endX >= pleco.startX) 1f else -1f
        else -> 1f
    }
    internal fun gpuPlecoPhase(): Float = pleco.phase
    internal fun gpuPlecoPlaneKind(): Int = when (pleco.plane) {
        SurfacePlane.FRONT_GLASS -> 0
        SurfacePlane.BACK_GLASS -> 1
        SurfacePlane.WOOD -> 2
        else -> 3 // TRANSIT
    }
    internal fun gpuCoryX(idx: Int): Float = tankX + corys[idx].normX * tankW
    internal fun gpuCoryY(idx: Int): Float = if (corys[idx].dashPhase > 0f) {
        val arch = sin(corys[idx].dashPhase * PI.toFloat())
        sandFloorYAtZ(corys[idx].zDepth) - arch * (sandY - waterY) * 0.88f
    } else {
        sandFloorYAtZ(corys[idx].zDepth) - tankH * 0.006f
    }
    internal fun gpuCoryZ(idx: Int): Float = corys[idx].zDepth
    internal fun gpuCoryDir(idx: Int): Float = corys[idx].dir
    internal fun gpuCoryPitch(idx: Int): Float = if (corys[idx].dashPhase > 0f) (if (corys[idx].dashPhase < 0.5f) -38f else 38f) else (sin(corys[idx].phase * 0.65f) * 4.5f)
    internal fun gpuCoryPhase(idx: Int): Float = corys[idx].phase
    internal fun gpuShrimpX(idx: Int): Float {
        val s = shrimps[idx]
        return if (s.hopProgress > 0f) s.hopStartX + (s.hopEndX - s.hopStartX) * s.hopProgress.coerceIn(0f, 1f)
        else evalShrimpHomeX(s.homeKind, s.t) + if (s.homeKind >= 2) sin(simTime * 0.45f + s.phase) * tankW * 0.010f else 0f
    }
    internal fun gpuShrimpY(idx: Int): Float {
        val s = shrimps[idx]
        return if (s.hopProgress > 0f) {
            val u = s.hopProgress.coerceIn(0f, 1f)
            s.hopStartY + (s.hopEndY - s.hopStartY) * u - sin(u * PI.toFloat()) * (tankH * 0.046f)
        } else evalShrimpHomeY(s.homeKind, s.t)
    }
    internal fun gpuShrimpZ(idx: Int): Float = shrimps[idx].zDepth
    internal fun gpuShrimpDir(idx: Int): Float = shrimps[idx].dir
    internal fun gpuShrimpAngleDeg(idx: Int): Float {
        val s = shrimps[idx]
        return if (s.hopProgress > 0f) -20f * cos(s.hopProgress.coerceIn(0f, 1f) * PI.toFloat()) * s.dir
        else when (s.homeKind) {
            0 -> evalWoodMainAng(s.t) * (180f / PI.toFloat()) * 0.45f
            1 -> evalWoodUpperAng(s.t) * (180f / PI.toFloat()) * 0.45f
            else -> 0f
        }
    }
    internal fun gpuSnailX(): Float = tankX + snail.normX * tankW
    internal fun gpuSnailY(): Float = if (snail.plane == SurfacePlane.FRONT_GLASS || snail.plane == SurfacePlane.BACK_GLASS) {
        waterY + snail.normY * (sandY - waterY).coerceAtLeast(60f)
    } else {
        sandFloorYAtZ(snail.zDepth) + tankH * 0.008f
    }
    internal fun gpuSnailZ(): Float = snail.zDepth
    internal fun gpuSnailDir(): Float = snail.dir
    internal fun gpuSnailAngleRad(): Float = snail.angleRad
    internal fun gpuSnailIsFrontGlass(): Boolean = snail.plane == SurfacePlane.FRONT_GLASS
    internal val gpuFloaterFracs: FloatArray get() = floaterLiveFracs
    internal val gpuWaveH: FloatArray get() = waveH
    internal val gpuBubbleCount: Int get() = bubbles.size
    internal fun gpuBubbleActive(i: Int): Boolean = bubbles[i].active
    internal fun gpuBubbleX(i: Int): Float = bubbles[i].x
    internal fun gpuBubbleY(i: Int): Float = bubbles[i].y
    internal fun gpuBubbleR(i: Int): Float = bubbles[i].r
    internal val gpuPelletCount: Int get() = pellets.size
    internal fun gpuPelletActive(i: Int): Boolean = pellets[i].active
    internal fun gpuPelletX(i: Int): Float = pellets[i].x
    internal fun gpuPelletY(i: Int): Float = pellets[i].y
    internal fun gpuPelletZ(i: Int): Float = pellets[i].z
    internal fun gpuPelletIsWafer(i: Int): Boolean = pellets[i].isWafer
    internal val gpuMoteCount: Int get() = motes.size
    internal fun gpuMoteX(i: Int): Float = tankX + ((motes[i].nx + sin(simTime * 0.25f + motes[i].phase) * 0.025f).coerceIn(0.02f, 0.98f)) * tankW
    internal fun gpuMoteY(i: Int): Float = waterY + motes[i].ny * (sandY - waterY).coerceAtLeast(60f)
    internal fun gpuMoteR(i: Int): Float = motes[i].r
    internal val gpuSandPuffCount: Int get() = sandPuffs.size
    internal fun gpuSandPuffActive(i: Int): Boolean = sandPuffs[i].active
    internal fun gpuSandPuffX(i: Int): Float = sandPuffs[i].x
    internal fun gpuSandPuffY(i: Int): Float = sandPuffs[i].y
    internal fun gpuSandPuffAlpha(i: Int): Float = (1f - (sandPuffs[i].age / sandPuffs[i].maxAge).coerceIn(0f, 1f))
    internal fun gpuSandFloorYAtZ(z: Float): Float = sandFloorYAtZ(z)

    companion object {
        internal const val SPINE_N = 12
        internal const val KUHLI_N = 10
    }
}
