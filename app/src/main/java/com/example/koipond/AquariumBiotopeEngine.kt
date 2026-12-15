package com.example.koipond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private fun hypot(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)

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
        var yaw = 0f
        var yawRate = 0f
        var pitch = 0f
        var curSpeed = 16f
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
        var targetAngleRad: Float = -0.35f,
        var pauseTimer: Float = 3.5f,
        var transitProgress: Float = 0f,
        var startX: Float = 0.44f,
        var startY: Float = 0.68f,
        var startZ: Float = 0.54f,
        var endX: Float = 0.34f,
        var endY: Float = 0.52f,
        var endZ: Float = 0.04f,
        var nextPlane: SurfacePlane = SurfacePlane.FRONT_GLASS,
        var phase: Float = 0f,
        var yaw: Float = PI.toFloat(),
        var pitch: Float = -0.55f,
        var turnCurve: Float = 0f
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
        var sortZ: Float = zDepth,
        var yaw: Float = if (dir >= 0f) 0f else PI.toFloat(),
        var pitch: Float = 0f,
        var turnCurve: Float = 0f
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
        var phase: Float = 0f,
        var yaw: Float = if (dir >= 0f) 0f else PI.toFloat(),
        var targetYaw: Float = if (dir >= 0f) 0f else PI.toFloat(),
        var pitch: Float = 0f,
        var turnCurve: Float = 0f,
        var pauseTimer: Float = 1.2f,
        var grazeOffX: Float = 0f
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
        var sortZ: Float = 0.45f,
        var yaw: Float = 0f,
        var pitch: Float = 0f,
        var turnCurve: Float = 0f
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
        var sortZ: Float = zDepth,
        var yaw: Float = 0f,
        var pitch: Float = 0f,
        var turnCurve: Float = 0f
    )

    private class KuhliLoach {
        val kx = FloatArray(KUHLI_N)
        val ky = FloatArray(KUHLI_N)
        val kz = FloatArray(KUHLI_N)
        var vx = 14f
        var vy = 0f
        var vz = 0f
        var yaw = 0f
        var pitch = 0f
        var curSpeed = 20f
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
    private val fillPaint = MinamoPaint(Paint.Style.FILL)
    private val strokePaint = MinamoPaint(Paint.Style.STROKE, Paint.Cap.ROUND, Paint.Join.ROUND)
    private val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shaderMatrix = Matrix()
    private val destRect = RectF()
    private val srcRect = android.graphics.Rect()
    private val shapePath = MinamoPath()
    private val detailPath = MinamoPath()
    private val veilPath = MinamoPath()
    private val bodyPath = MinamoPath()
    private val bakeCanvas = MinamoCanvas()
    private val swCanvasWrap = MinamoCanvas()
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
    private var liveParallaxY = 0f
    private var lastBackdropFrameDirty = true
    private var lastAqPalSnap: TimeOfDayPalette.TimeSnapshot? = null
    private var lastAqPalCfgKey = 0

    /**
     * Returns true and fills [outRect] = (glX, glY, w, h) in bottom-left GL coordinates when the area
     * outside the aquarium tank is 100% static this frame (enabling `EGL_KHR_swap_buffers_with_damage`!).
     */
    fun tryFillStaticRoomDamageRect(screenW: Int, screenH: Int, outRect: IntArray): Boolean {
        if (lastBackdropFrameDirty || catState != CatState.HIDDEN || lampPulseTimer > 0f) {
            return false
        }
        val pad = 16
        val x0 = (tankX.toInt() - pad).coerceIn(0, screenW)
        val x1 = ((tankX + tankW).toInt() + pad).coerceIn(x0, screenW)
        val yTop = (lampY.toInt() - pad).coerceIn(0, screenH)
        val yBot = ((tankY + tankH).toInt() + pad).coerceIn(yTop, screenH)
        val w = (x1 - x0).coerceAtLeast(0)
        val h = (yBot - yTop).coerceAtLeast(0)
        if (w <= 0 || h <= 0) return false
        outRect[0] = x0
        outRect[1] = (screenH - yBot).coerceAtLeast(0)
        outRect[2] = w
        outRect[3] = h
        return true
    }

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

    // Betta 3D Spine & Volumetric Mesh Scratch Buffers (Zero-Allocation!)
    private val projX = FloatArray(SPINE_N)
    private val projY = FloatArray(SPINE_N)
    private val projS = FloatArray(SPINE_N)
    private val tangX = FloatArray(SPINE_N)
    private val tangY = FloatArray(SPINE_N)
    private val tangZ = FloatArray(SPINE_N)
    private val latX = FloatArray(SPINE_N)
    private val upX = FloatArray(SPINE_N)
    private val upY = FloatArray(SPINE_N)
    private val upZ = FloatArray(SPINE_N)
    private val rightX = FloatArray(SPINE_N)
    private val rightY = FloatArray(SPINE_N)
    private val rightZ = FloatArray(SPINE_N)
    private val outX = FloatArray(SPINE_N)
    private val outY = FloatArray(SPINE_N)
    private val bodyRadii = floatArrayOf(0.056f, 0.124f, 0.158f, 0.148f, 0.114f, 0.076f, 0.046f, 0.025f)

    // True 3D Elliptical Betta Mesh Buffers (9 rings × 10 sectors = 90 verts, 80 quads — zero heap allocs!)
    private val bettaRings = 9
    private val bettaSectors = 10
    private val bettaCos = FloatArray(10) { k -> cos(k * (2.0 * PI / 10.0)).toFloat() }
    private val bettaSin = FloatArray(10) { k -> sin(k * (2.0 * PI / 10.0)).toFloat() }
    private val bVertX = FloatArray(90)
    private val bVertY = FloatArray(90)
    private val bVertZ = FloatArray(90)
    private val bVertNz = FloatArray(90)
    private val bVertCol = IntArray(90)
    private val bQuadFront = BooleanArray(80)
    private val bQuadVisIdx = IntArray(80)
    private val bQuadVisZ = FloatArray(80)

    // 3D Pleated Silk Fin & Small-Mate 3D Volumetric Scratch Buffers (Zero-Allocation!)
    private val finBaseX = FloatArray(10)
    private val finBaseY = FloatArray(10)
    private val finMidX = FloatArray(10)
    private val finMidY = FloatArray(10)
    private val finTipX = FloatArray(10)
    private val finTipY = FloatArray(10)
    private val finBaseC = IntArray(10)
    private val finMidC = IntArray(10)
    private val finTipC = IntArray(10)

    private val mateRings = 6
    private val mateSectors = 8
    private val mateCos = FloatArray(8) { k -> cos(k * (2.0 * PI / 8.0)).toFloat() }
    private val mateSin = FloatArray(8) { k -> sin(k * (2.0 * PI / 8.0)).toFloat() }
    private val mateSx = FloatArray(7)
    private val mateSy = FloatArray(7)
    private val mateSz = FloatArray(7)
    private val mateRx = FloatArray(6)
    private val mateRy = FloatArray(6)
    private val kuhliSegOrder = IntArray(KUHLI_N)
    private val kuhliSegZ = FloatArray(KUHLI_N)
    private val shrimpSegR = floatArrayOf(0.95f, 2.35f, 2.55f, 2.05f, 1.35f, 0.72f)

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
                    val pushYaw = atan2(0f, dx)
                    val dY = wrapAngleRad(pushYaw - b.yaw)
                    b.yawRate = (b.yawRate + dY * 1.4f).coerceIn(-3.4f, 3.4f)
                    b.curSpeed = max(b.curSpeed, tankW * 0.14f)
                    b.pitch = (b.pitch + (dy / d) * 0.18f).coerceIn(-0.46f, 0.46f)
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
        canvas: MinamoCanvas,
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
        val cfgPalKey = config.themeMode.ordinal * 17 + config.paletteFamily.ordinal * 7
        if (lastAqPalSnap !== snapshot || lastAqPalCfgKey != cfgPalKey) {
            resolveAquariumPalette(config, snapshot)
            lastAqPalSnap = snapshot
            lastAqPalCfgKey = cfgPalKey
        }
        val prevBackdropNull = (fullBackdropBitmap == null)
        invalidateStaticLayersIfNeeded(w.roundToInt(), h.roundToInt(), config.waterClarity)
        lastBackdropFrameDirty = prevBackdropNull || (fullBackdropBitmap == null)

        // Pre-bake GPU vertex-shader swaying aquatic plants ONCE per layout/palette (0.005ms/frame vs 55 CPU Bezier paths!)
        canvas.gles3d?.let { g3d ->
            if (g3d.isReady) {
                val plantKey = (cachedStaticPalHash * 31 + tankW.roundToInt()) * 31 + tankY.roundToInt()
                g3d.ensureAquariumPlantsBaked(
                    key = plantKey,
                    tankX = tankX, tankY = tankY, tankW = tankW, tankH = tankH, sandY = sandY,
                    fernDark = aqPal.fernDark, fernHi = aqPal.fernHi,
                    cryptBronze = aqPal.cryptBronze, cryptOlive = aqPal.cryptOlive,
                    mossCol = aqPal.moss, plantFront = aqPal.plantFront,
                    contourCol = aqPal.contour
                )
            }
        }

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

        // 3A. Live 3D Parallax Glass Box Interior, Floating Motes & Underside Meniscus Reflections
        draw3DGlassBoxPerspective(canvas)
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
        liveParallaxY = parallaxY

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
            b.yaw = yaw
            b.yawRate = 0f
            b.pitch = 0f
            b.curSpeed = tankW * 0.042f
            b.vx = cos(yaw) * b.curSpeed
            b.vy = 0f
            b.vz = (sin(yaw) * b.curSpeed) / (tankW * 0.58f).coerceAtLeast(1f)
            b.smoothFacing = cos(yaw)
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
        val nightCalm = if (aqPal.isNight) 0.84f else 1.0f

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
                                roll < 0.22f && b.hideCooldown <= 0f -> {
                                    b.state = BettaState.HIDE
                                    b.stateTimer = 2.2f + rand.nextFloat() * 1.8f
                                    b.hideCooldown = 18f + rand.nextFloat() * 12f
                                    when (b.hideAnchorIdx) {
                                        0 -> { b.targetX = 0.10f; b.targetY = 0.56f; b.targetZ = 0.82f }
                                        1 -> { b.targetX = 0.89f; b.targetY = 0.54f; b.targetZ = 0.82f }
                                        else -> { b.targetX = 0.54f; b.targetY = 0.72f; b.targetZ = 0.68f }
                                    }
                                }
                                // Lounge on broad Java Fern / Anubias hammock leaves or under frogbit roots!
                                roll < (if (aqPal.isNight) 0.34f else 0.30f) -> {
                                    b.state = BettaState.REST
                                    b.stateTimer = 2.0f + rand.nextFloat() * 1.8f
                                    when (b.restAnchorIdx) {
                                        0 -> { b.targetX = 0.64f; b.targetY = 0.56f; b.targetZ = 0.44f }
                                        1 -> { b.targetX = 0.44f; b.targetY = 0.64f; b.targetZ = 0.48f }
                                        else -> { b.targetX = 0.62f; b.targetY = 0.14f; b.targetZ = 0.32f }
                                    }
                                }
                                // Curiously inspect a shrimp or front-glass Otocinclus!
                                roll < 0.44f && enableCleaners -> {
                                    b.state = BettaState.INSPECT
                                    b.stateTimer = 2.2f + rand.nextFloat() * 1.4f
                                    val sh = shrimps[rand.nextInt(shrimps.size)]
                                    val sx = evalShrimpHomeX(sh.homeKind, sh.t)
                                    val sy = evalShrimpHomeY(sh.homeKind, sh.t)
                                    b.targetX = ((sx - tankX) / tankW - 0.06f).coerceIn(0.11f, 0.89f)
                                    b.targetY = ((sy - waterY) / waterSpanY - 0.08f).coerceIn(0.12f, 0.84f)
                                    b.targetZ = evalShrimpHomeZ(sh.homeKind).coerceIn(0.14f, 0.78f)
                                }
                                roll < 0.50f -> {
                                    b.state = BettaState.HOVER
                                    b.stateTimer = 1.4f + rand.nextFloat() * 1.4f
                                }
                                else -> {
                                    b.state = BettaState.CRUISE
                                    b.stateTimer = 3.2f + rand.nextFloat() * 3.0f
                                    val curNx = ((hx - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    var nextX = 0.09f + rand.nextFloat() * 0.82f
                                    // Encourage sweeping full-tank patrols across the aquascape!
                                    if (abs(nextX - curNx) < 0.24f) {
                                        nextX = if (curNx < 0.5f) (0.62f + rand.nextFloat() * 0.29f) else (0.09f + rand.nextFloat() * 0.29f)
                                    }
                                    b.targetX = nextX
                                    b.targetY = 0.09f + rand.nextFloat() * 0.74f
                                    // Explore wide 3D tank volume cleanly!
                                    b.targetZ = if (b.targetX > 0.36f && b.targetY > 0.42f) {
                                        0.16f + rand.nextFloat() * 0.34f
                                    } else {
                                        0.14f + rand.nextFloat() * 0.62f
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
                b.state == BettaState.ESCAPE -> 0.40f
                b.state == BettaState.CHASE -> 0.285f
                foodPellet != null -> 0.205f
                b.state == BettaState.BREATH -> 0.135f
                b.state == BettaState.HOVER -> 0.018f
                b.state == BettaState.HIDE || b.state == BettaState.REST -> if (dist3D > tankW * 0.045f) 0.096f else 0.014f
                b.state == BettaState.INSPECT -> 0.088f
                else -> 0.118f
            } * varietySpdMult * nightCalm

            // True 3D Curved-Arc Steering (C² continuous yaw/yawRate/pitch/curSpeed — full-tank freedom, ZERO stutter!)
            val isHovering = (b.state == BettaState.HOVER ||
                ((b.state == BettaState.HIDE || b.state == BettaState.REST) && dist3D < tankW * 0.045f)) &&
                foodPellet == null

            // Gentle outer-edge glass banking so Bettas explore glass-to-glass across the entire tank!
            var wallX = 0f; var wallY = 0f; var wallZPx = 0f
            val bankX = tankW * 0.085f
            if (hx < tankX + bankX) wallX += ((tankX + bankX - hx) / bankX) * tankW * 0.18f
            if (hx > tankX + tankW - bankX) wallX -= ((hx - (tankX + tankW - bankX)) / bankX) * tankW * 0.18f
            val topLim = waterY + tankH * (if (b.state == BettaState.BREATH) 0.020f else 0.045f)
            val botLim = sandY - tankH * 0.075f
            if (hy < topLim) wallY += ((topLim - hy) / (tankH * 0.06f).coerceAtLeast(1f)) * tankW * 0.16f
            if (hy > botLim) wallY -= ((hy - botLim) / (tankH * 0.06f).coerceAtLeast(1f)) * tankW * 0.16f
            if (hz < 0.13f) wallZPx += ((0.13f - hz) / 0.09f) * zScalePx * 0.20f
            if (hz > 0.85f) wallZPx -= ((hz - 0.85f) / 0.09f) * zScalePx * 0.20f

            val maxYawRate = when (b.state) {
                BettaState.ESCAPE -> 4.2f
                BettaState.CHASE -> 3.2f
                else -> (2.15f * varietySpdMult).coerceIn(1.75f, 2.75f)
            }

            if (isHovering && abs(repX) < 1f && abs(repZ) < 1f && abs(wallX) < 1f && abs(wallZPx) < 1f) {
                // Serene poised hover: gentle drift with zero facing flip/jitter!
                val idleYawRate = sin(simTime * 0.50f + idx * 2.1f) * 0.24f
                b.yawRate += (idleYawRate - b.yawRate) * (1f - exp(-3.8f * dt))
                b.yaw = wrapAngleRad(b.yaw + b.yawRate * dt)
                val idlePitch = sin(simTime * 0.92f + idx * 1.7f) * 0.12f
                b.pitch += (idlePitch - b.pitch) * (1f - exp(-3.4f * dt))
                val idleSpd = tankW * 0.011f * nightCalm
                b.curSpeed += (idleSpd - b.curSpeed) * (1f - exp(-3.0f * dt))
            } else {
                val goalX = (if (isHovering) 0f else dx) + repX * 2.1f + wallX
                val goalY = (if (isHovering) 0f else dy) + repY * 1.8f + wallY
                val goalZPx = (if (isHovering) 0f else dzPx) + repZ * 2.1f + wallZPx
                val horizGoal = hypot(goalX, goalZPx)

                var dYaw = 0f
                if (horizGoal > 4f) {
                    val desiredYaw = atan2(goalZPx, goalX)
                    dYaw = wrapAngleRad(desiredYaw - b.yaw)
                    // 180-deg dead-center U-turn commitment: never hesitate or oscillate when target is straight behind!
                    if (abs(dYaw) > 2.35f) {
                        val turnSign = if (abs(b.yawRate) > 0.18f) {
                            if (b.yawRate >= 0f) 1f else -1f
                        } else {
                            // Arc gracefully toward open center water (away from closer front/back glass!)
                            val curveIntoTank = if (cos(b.yaw) >= 0f) 1f else -1f
                            if (hz < 0.48f) curveIntoTank else -curveIntoTank
                        }
                        dYaw = turnSign * abs(dYaw)
                    }
                }
                val desiredYawRate = (dYaw * 2.55f).coerceIn(-maxYawRate, maxYawRate)
                b.yawRate += (desiredYawRate - b.yawRate) * (1f - exp(-6.2f * dt))
                b.yaw = wrapAngleRad(b.yaw + b.yawRate * dt)

                val maxPitch = if (b.state == BettaState.BREATH) 0.66f else 0.56f
                val desiredPitch = atan2(goalY, horizGoal.coerceAtLeast(tankW * 0.045f)).coerceIn(-maxPitch, maxPitch)
                b.pitch += (desiredPitch - b.pitch) * (1f - exp(-4.4f * dt))

                val ramp = (dist3D / (tankW * 0.075f)).coerceIn(0.32f, 1f)
                // Maintain smooth forward arc momentum during turns so the head sweeps a graceful C-curve!
                val turnProgress = (abs(dYaw) / 1.25f).coerceIn(0f, 1f)
                val minTurnSpd = tankW * 0.074f * varietySpdMult * nightCalm
                val targetSpd = max(baseSpd * ramp, minTurnSpd * turnProgress)
                b.curSpeed += (targetSpd - b.curSpeed) * (1f - exp(-3.8f * dt))
            }

            val cosP = cos(b.pitch)
            val headFx = cos(b.yaw) * cosP
            val headFy = sin(b.pitch)
            val headFz = sin(b.yaw) * cosP
            b.vx = headFx * b.curSpeed
            b.vy = headFy * b.curSpeed
            b.vz = (headFz * b.curSpeed) / zScalePx.coerceAtLeast(1f)
            b.speed = b.curSpeed
            b.smoothFacing = cos(b.yaw)

            // Organic burst-and-coast tail propulsion pulse (lively natural glide surge!)
            val thrustPulse = 1f + sin(b.swimPhase) * (if (b.state == BettaState.CRUISE) 0.14f else 0.05f)
            b.nx[0] = (hx + b.vx * thrustPulse * dt).coerceIn(tankX + tankW * 0.045f, tankX + tankW * 0.955f)
            b.ny[0] = (hy + b.vy * thrustPulse * dt).coerceIn(waterY + tankH * 0.020f, sandY - tankH * 0.048f)
            b.nz[0] = (hz + b.vz * thrustPulse * dt).coerceIn(0.11f, 0.88f)

            val spdNorm = b.speed / tankW.coerceAtLeast(1f)
            // Smooth capped oscillation speeds prevent aliasing/stuttering on fast turns or 30fps!
            b.swimPhase = (b.swimPhase + dt * (2.5f + (spdNorm * 16f).coerceAtMost(6.6f))) % 628.3185f
            b.pecPhase = (b.pecPhase + dt * (if (b.variety == BettaVariety.DUMBO_VEIL) (2.6f + (spdNorm * 6.5f).coerceAtMost(2.8f)) else (3.5f + (spdNorm * 9.0f).coerceAtMost(3.6f)))) % 628.3185f

            // Angle-constrained elastic 3D vertebrate spine (graceful fluid S-curves, ZERO hairpin kinks or collapse!)
            var prevRx = -headFx
            var prevRy = -headFy
            var prevRz = -headFz
            for (i in 1 until SPINE_N) {
                val px = b.nx[i - 1]; val py = b.ny[i - 1]; val pz = b.nz[i - 1]
                var sdx = b.nx[i] - px; var sdy = b.ny[i] - py; var sdzPx = (b.nz[i] - pz) * zScalePx
                val d = sqrtSafe(sdx * sdx + sdy * sdy + sdzPx * sdzPx)
                var cx: Float; var cy: Float; var cz: Float
                if (d < 0.001f) {
                    cx = prevRx; cy = prevRy; cz = prevRz
                } else {
                    cx = sdx / d; cy = sdy / d; cz = sdzPx / d
                }

                // Clamp per-vertebra bend angle to graceful fish backbone flexibility (17° torso / 24° tail)
                val cosMax = if (i <= 5) 0.956f else 0.914f
                val sinMax = if (i <= 5) 0.293f else 0.406f
                val dot = cx * prevRx + cy * prevRy + cz * prevRz
                if (dot < cosMax) {
                    val perpX = cx - prevRx * dot
                    val perpY = cy - prevRy * dot
                    val perpZ = cz - prevRz * dot
                    val pLen = sqrtSafe(perpX * perpX + perpY * perpY + perpZ * perpZ)
                    if (pLen > 0.0001f) {
                        cx = prevRx * cosMax + (perpX / pLen) * sinMax
                        cy = prevRy * cosMax + (perpY / pLen) * sinMax
                        cz = prevRz * cosMax + (perpZ / pLen) * sinMax
                    } else {
                        cx = prevRx; cy = prevRy; cz = prevRz
                    }
                }

                // Gentle elastic uncurling + lively horizontal tail swish in 3D X-Z plane
                val stiff = 1f - exp((if (i <= 5) -1.9f else -0.85f) * dt)
                cx += (prevRx - cx) * stiff
                cy += (prevRy - cy) * stiff
                cz += (prevRz - cz) * stiff

                val frac = i.toFloat() / (SPINE_N - 1).toFloat()
                val hLen = hypot(cx, cz).coerceAtLeast(0.001f)
                val swishAmp = sin(b.swimPhase - i * 0.54f) * (0.055f + frac * frac * 0.18f) * dt * 4.4f
                cx += (-cz / hLen) * swishAmp
                cz += (cx / hLen) * swishAmp

                val cLen = sqrtSafe(cx * cx + cy * cy + cz * cz).coerceAtLeast(0.001f)
                cx /= cLen; cy /= cLen; cz /= cLen

                b.nx[i] = px + cx * segLen
                b.ny[i] = py + cy * segLen
                b.nz[i] = (pz + (cz * segLen) / zScalePx).coerceIn(0.08f, 0.92f)
                prevRx = cx; prevRy = cy; prevRz = cz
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

            // Clamp 3D velocity & steer true 360° 3D yaw/pitch/turnCurve (ZERO 2D mirror snaps!)
            val maxSpd = tankW * (if (r.dartTimer > 0f) 0.28f else if (rasboraPellet != null) 0.175f else 0.105f) * nightCalm
            val minSpd = tankW * 0.036f * nightCalm
            val vzPx = r.vz * zScalePx
            val spd3d = sqrtSafe(r.vx * r.vx + r.vy * r.vy + vzPx * vzPx).coerceAtLeast(0.01f)
            if (spd3d > maxSpd) {
                val sc3 = maxSpd / spd3d
                r.vx *= sc3; r.vy *= sc3; r.vz *= sc3
            } else if (spd3d < minSpd) {
                val sc3 = minSpd / spd3d
                r.vx *= sc3; r.vy *= sc3; r.vz *= sc3
            }
            r.vz = r.vz.coerceIn(-0.22f, 0.22f)

            r.x = (r.x + r.vx * dt).coerceIn(tankX + tankW * 0.07f, tankX + tankW * 0.93f)
            r.y = (r.y + r.vy * dt).coerceIn(waterY + tankH * 0.055f, sandY - tankH * 0.14f)
            r.z = (r.z + r.vz * dt).coerceIn(0.16f, 0.76f)
            val rxFrac = ((r.x - tankX) / tankW.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val ryFrac = ((r.y - waterY) / waterSpanY.coerceAtLeast(1f)).coerceIn(0f, 1f)
            r.sortZ = advanceSafeSortZ(r.sortZ, r.z, rxFrac, ryFrac, dt)
            val spd = hypot(r.vx, r.vz * zScalePx).coerceAtLeast(0.01f)
            r.phase = (r.phase + dt * (5.6f + (spd / tankW.coerceAtLeast(1f)).coerceAtMost(0.22f) * 24f)) % 628.3185f

            // Continuous 360° 3D heading turn (steers smoothly through ±90° depth arc instead of flipping 2D!)
            val horizVzPx = r.vz * zScalePx * 1.15f
            if (hypot(r.vx, horizVzPx) > 4f) {
                val targetYaw = atan2(horizVzPx, r.vx)
                var dyaw = wrapAngleRad(targetYaw - r.yaw)
                // Break exact 180° dead-center ties cleanly toward tank center in Z
                if (abs(dyaw) > 2.85f) {
                    dyaw = if (r.z > 0.45f) -abs(dyaw) else abs(dyaw)
                }
                val yawStep = dyaw * (1f - exp(-5.4f * dt))
                r.yaw = wrapAngleRad(r.yaw + yawStep)
                val tgtCurve = (dyaw * 0.85f).coerceIn(-1.15f, 1.15f)
                r.turnCurve += (tgtCurve - r.turnCurve) * (1f - exp(-6.0f * dt))
            } else {
                r.turnCurve *= exp(-4.5f * dt)
            }
            val tgtPitchRad = atan2(r.vy, spd.coerceAtLeast(14f)).coerceIn(-0.42f, 0.42f)
            r.pitch += (tgtPitchRad - r.pitch) * (1f - exp(-6.2f * dt))
            r.smoothFacing = cos(r.yaw)
            r.smoothPitch = r.pitch * (180f / PI.toFloat())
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

            // True 360° 3D heading & smooth curved turn for Glass Catfish / Honey Gourami!
            val gHoriz = hypot(g.vx, g.vz * 0.65f)
            if (gHoriz > 0.012f) {
                val targetYaw = atan2(g.vz * 0.65f, g.vx)
                var dyaw = wrapAngleRad(targetYaw - g.yaw)
                if (abs(dyaw) > 2.85f) {
                    dyaw = if (g.zDepth > 0.45f) -abs(dyaw) else abs(dyaw)
                }
                g.yaw = wrapAngleRad(g.yaw + dyaw * (1f - exp(-3.8f * dt)))
                val tgtCurve = (dyaw * 0.80f).coerceIn(-1.10f, 1.10f)
                g.turnCurve += (tgtCurve - g.turnCurve) * (1f - exp(-4.8f * dt))
            } else {
                g.turnCurve *= exp(-3.5f * dt)
            }
            val tgtPitchRad = atan2(g.vy, gHoriz.coerceAtLeast(0.025f)).coerceIn(-0.34f, 0.34f)
            g.pitch += (tgtPitchRad - g.pitch) * (1f - exp(-4.6f * dt))
            g.smoothFacing = cos(g.yaw)
            g.smoothPitch = g.pitch * (180f / PI.toFloat())
        }

        // C. Banded Kuhli Loach (10-joint TRUE 3D horizontal eel-slithering swimmer — ZERO 2D vertical worm-bounce!)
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
            kuhli.stateTimer = 3.4f + rand.nextFloat() * 3.8f
            // Alternate between sneaking under the dark spiderwood root cave (x~0.52, z~0.58) & foraging foreground sand!
            if (rand.nextFloat() < 0.40f) {
                kuhli.targetX = 0.44f + rand.nextFloat() * 0.24f
                kuhli.targetZ = 0.54f + rand.nextFloat() * 0.16f
                kuhli.targetY = 0.92f
            } else {
                kuhli.targetX = 0.14f + rand.nextFloat() * 0.72f
                kuhli.targetZ = 0.18f + rand.nextFloat() * 0.50f
                kuhli.targetY = if (!aqPal.isDaylight && rand.nextFloat() < 0.28f) 0.74f else 0.95f
            }
        }

        val kTx = tankX + kuhli.targetX * tankW
        val kFloorY = sandFloorYAtZ(kuhli.targetZ) - tankH * 0.012f
        val kTy = if (kuhli.targetY < 0.85f) (waterY + kuhli.targetY * waterSpanY) else kFloorY
        val kdx = kTx - kuhli.kx[0]; val kdy = kTy - kuhli.ky[0]; val kdzPx = (kuhli.targetZ - kuhli.kz[0]) * zScalePx
        val kdHoriz = hypot(kdx, kdzPx)
        val kd = sqrtSafe(kdx * kdx + kdy * kdy + kdzPx * kdzPx)
        val kMaxSpd = tankW * (if (waferX > 0f) 0.125f else if (aqPal.isNight) 0.098f else 0.072f)

        // Smooth 360° 3D heading steering (arcs gracefully across X-Z sand floor instead of reversing into its own spine!)
        if (kdHoriz > 8f) {
            val targetYaw = atan2(kdzPx, kdx)
            var dyaw = wrapAngleRad(targetYaw - kuhli.yaw)
            if (abs(dyaw) > 2.80f) {
                dyaw = if (kuhli.kz[0] > 0.45f) -abs(dyaw) else abs(dyaw)
            }
            kuhli.yaw = wrapAngleRad(kuhli.yaw + dyaw * (1f - exp(-3.4f * dt)))
            val turnSlow = (1.0f - (abs(dyaw) / PI.toFloat()) * 0.45f).coerceIn(0.42f, 1.0f)
            val ramp = (kd / (tankW * 0.08f)).coerceIn(0.28f, 1.0f)
            val desSpd = kMaxSpd * ramp * turnSlow
            kuhli.curSpeed += (desSpd - kuhli.curSpeed) * (1f - exp(-3.8f * dt))
        } else {
            kuhli.curSpeed *= exp(-3.0f * dt)
        }
        val tgtPitch = atan2(kdy, kdHoriz.coerceAtLeast(18f)).coerceIn(-0.42f, 0.42f)
        kuhli.pitch += (tgtPitch - kuhli.pitch) * (1f - exp(-4.0f * dt))

        val cpK = cos(kuhli.pitch)
        val headFx = cos(kuhli.yaw) * cpK
        val headFy = sin(kuhli.pitch)
        val headFz = sin(kuhli.yaw) * cpK
        kuhli.vx = headFx * kuhli.curSpeed
        kuhli.vy = headFy * kuhli.curSpeed
        kuhli.vz = (headFz * kuhli.curSpeed) / zScalePx

        // Subtle head horizontal S-weave in the X-Z plane (like a real Kuhli Loach sniffing sand!)
        val kLiveSpd = (kuhli.curSpeed / tankW.coerceAtLeast(1f)).coerceIn(0f, 0.25f)
        kuhli.phase = (kuhli.phase + dt * (3.8f + kLiveSpd * 58f)) % 628.3185f
        val headWeave = sin(kuhli.phase) * kSeg * 0.22f * (0.25f + kLiveSpd * 6f)
        val hPerpX = -sin(kuhli.yaw)
        val hPerpZ = cos(kuhli.yaw)
        kuhli.kx[0] = (kuhli.kx[0] + (kuhli.vx + hPerpX * headWeave * 2.2f) * dt).coerceIn(tankX + tankW * 0.08f, tankX + tankW * 0.92f)
        kuhli.kz[0] = (kuhli.kz[0] + (kuhli.vz + (hPerpZ * headWeave * 2.2f) / zScalePx) * dt).coerceIn(0.18f, 0.74f)
        val curFloor = sandFloorYAtZ(kuhli.kz[0]) - tankH * 0.009f
        val rawY0 = kuhli.ky[0] + kuhli.vy * dt
        kuhli.ky[0] = if (kuhli.targetY >= 0.85f) {
            (rawY0 + (curFloor - rawY0) * (1f - exp(-5.0f * dt))).coerceIn(waterY + waterSpanY * 0.52f, curFloor)
        } else {
            rawY0.coerceIn(waterY + waterSpanY * 0.52f, curFloor)
        }

        // Propagate 10-joint 3D vertebrate chain with PURE HORIZONTAL (X-Z) serpentine swimming wave (ZERO vertical inchworm bounce!)
        for (i in 1 until KUHLI_N) {
            val px = kuhli.kx[i - 1]; val py = kuhli.ky[i - 1]; val pz = kuhli.kz[i - 1]
            var sdx = kuhli.kx[i] - px; var sdy = kuhli.ky[i] - py; var sdzPx = (kuhli.kz[i] - pz) * zScalePx
            var d = sqrtSafe(sdx * sdx + sdy * sdy + sdzPx * sdzPx)
            if (d < 0.001f) { sdx = -headFx; sdy = -headFy; sdzPx = -headFz; d = 1f }
            val frac = i.toFloat() / (KUHLI_N - 1).toFloat()
            // Horizontal lateral perpendicular to local segment direction in X-Z plane!
            val hSegLen = hypot(sdx, sdzPx).coerceAtLeast(0.01f)
            val latPerpX = -sdzPx / hSegLen
            val latPerpZ = sdx / hSegLen
            val slither = sin(kuhli.phase - i * 0.72f) * kSeg * (0.14f + frac * 0.42f) * (0.20f + kLiveSpd * 7.5f)

            val tx = px + (sdx / d) * kSeg + latPerpX * slither * dt * 6.5f
            val ty = py + (sdy / d) * kSeg
            val tzPx = pz * zScalePx + (sdzPx / d) * kSeg + latPerpZ * slither * dt * 6.5f
            val rdx = tx - px; val rdy = ty - py; val rdzPx = tzPx - pz * zScalePx
            val rd = sqrtSafe(rdx * rdx + rdy * rdy + rdzPx * rdzPx).coerceAtLeast(0.001f)
            kuhli.kx[i] = px + (rdx / rd) * kSeg
            kuhli.kz[i] = (pz + ((rdzPx / rd) * kSeg) / zScalePx).coerceIn(0.16f, 0.76f)
            val segFloor = sandFloorYAtZ(kuhli.kz[i]) - tankH * 0.007f
            val nextY = py + (rdy / rd) * kSeg
            kuhli.ky[i] = if (kuhli.targetY >= 0.85f) {
                (nextY + (segFloor - nextY) * (1f - exp(-4.5f * dt))).coerceAtMost(segFloor)
            } else {
                nextY.coerceAtMost(segFloor)
            }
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

        // B. Bristlenose Pleco / Hillstream Butterfly Loach: Smooth 360° 3D turns around Spiderwood & active glass exploring!
        pleco.phase += dt * 3.0f
        when (pleco.plane) {
            SurfacePlane.WOOD -> {
                val minT = 0.14f
                val maxT = if (aqPal.isDaylight) 0.56f else 0.76f
                // Branch tangent points up-left (evalWoodMainAng ~ -2.35 rad): woodDir=+1 travels up-left, woodDir=-1 travels down-right!
                val woodAng = evalWoodMainAng(pleco.woodT)
                val travelDx = cos(woodAng) * pleco.woodDir
                val travelDy = sin(woodAng) * pleco.woodDir
                val tgtYaw = if (travelDx >= 0f) 0f else PI.toFloat()
                var dyaw = wrapAngleRad(tgtYaw - pleco.yaw)
                if (abs(dyaw) > 2.85f) dyaw = -abs(dyaw) // Turn smoothly toward viewer around front of branch!
                pleco.yaw = wrapAngleRad(pleco.yaw + dyaw * (1f - exp(-2.8f * dt)))
                val tgtCurve = (dyaw * 0.75f).coerceIn(-1.05f, 1.05f)
                pleco.turnCurve += (tgtCurve - pleco.turnCurve) * (1f - exp(-4.0f * dt))
                val tgtPitch = atan2(travelDy, abs(travelDx).coerceAtLeast(0.25f)).coerceIn(-0.75f, 0.75f)
                pleco.pitch += (tgtPitch - pleco.pitch) * (1f - exp(-3.5f * dt))
                // Gently wrap Z slightly forward as it pivots around the cylindrical branch (zero 2D flatness!)
                pleco.zDepth = 0.532f + sin(pleco.yaw) * 0.018f

                pleco.pauseTimer -= dt
                if (pleco.pauseTimer <= 0f) {
                    val aligned = abs(cos(pleco.yaw)).coerceIn(0.15f, 1f)
                    if (pleco.woodT > maxT) pleco.woodDir = -1f
                    if (pleco.woodT < minT) pleco.woodDir = 1f
                    pleco.woodT = (pleco.woodT + pleco.woodDir * 0.036f * aligned * dt).coerceIn(0.12f, 0.78f)
                    if (pleco.woodT >= maxT || pleco.woodT <= minT) {
                        pleco.woodDir = -pleco.woodDir
                        pleco.pauseTimer = 2.4f + rand.nextFloat() * 2.6f
                    } else if (rand.nextFloat() < dt * (if (aqPal.isDaylight) 0.055f else 0.10f)) {
                        // Venture off the stick onto Front Glass or Back Glass in a smooth 3D swim!
                        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
                        pleco.startX = ((evalWoodMainX(pleco.woodT) - tankX) / tankW).coerceIn(0.1f, 0.9f)
                        pleco.startY = ((evalWoodMainY(pleco.woodT) - waterY) / waterSpan).coerceIn(0.2f, 0.85f)
                        pleco.startZ = pleco.zDepth
                        val toFront = rand.nextFloat() < 0.65f
                        pleco.nextPlane = if (toFront) SurfacePlane.FRONT_GLASS else SurfacePlane.BACK_GLASS
                        pleco.endX = 0.20f + rand.nextFloat() * 0.60f
                        pleco.endY = 0.30f + rand.nextFloat() * 0.44f
                        pleco.endZ = if (toFront) 0.04f else 0.93f
                        pleco.angleRad = -PI.toFloat() * 0.5f + (rand.nextFloat() - 0.5f) * 1.1f
                        pleco.targetAngleRad = pleco.angleRad
                        pleco.transitProgress = 0f
                        pleco.plane = SurfacePlane.TRANSIT
                    } else if (rand.nextFloat() < dt * 0.22f) {
                        pleco.pauseTimer = 2.5f + rand.nextFloat() * 3.0f
                    }
                }
            }
            SurfacePlane.FRONT_GLASS, SurfacePlane.BACK_GLASS -> {
                pleco.angleRad = wrapAngleRad(pleco.angleRad + wrapAngleRad(pleco.targetAngleRad - pleco.angleRad) * (1f - exp(-3.5f * dt)))
                pleco.pauseTimer -= dt
                if (pleco.pauseTimer <= 0f) {
                    pleco.normX += cos(pleco.angleRad) * 0.030f * dt
                    pleco.normY += sin(pleco.angleRad) * 0.030f * dt
                    if (pleco.normX < 0.16f || pleco.normX > 0.84f || pleco.normY < 0.24f || pleco.normY > 0.78f) {
                        pleco.normX = pleco.normX.coerceIn(0.16f, 0.84f)
                        pleco.normY = pleco.normY.coerceIn(0.24f, 0.78f)
                        pleco.targetAngleRad = atan2(0.50f - pleco.normY, 0.50f - pleco.normX)
                        pleco.pauseTimer = 2.0f
                    } else if (rand.nextFloat() < dt * (if (aqPal.isDaylight) 0.10f else 0.055f)) {
                        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
                        pleco.startX = pleco.normX; pleco.startY = pleco.normY; pleco.startZ = pleco.zDepth
                        pleco.nextPlane = SurfacePlane.WOOD
                        pleco.woodT = 0.22f + rand.nextFloat() * 0.35f
                        pleco.endX = ((evalWoodMainX(pleco.woodT) - tankX) / tankW).coerceIn(0.1f, 0.9f)
                        pleco.endY = ((evalWoodMainY(pleco.woodT) - waterY) / waterSpan).coerceIn(0.2f, 0.85f)
                        pleco.endZ = 0.532f
                        pleco.transitProgress = 0f
                        pleco.plane = SurfacePlane.TRANSIT
                    } else if (rand.nextFloat() < dt * 0.30f) {
                        pleco.targetAngleRad = wrapAngleRad(pleco.angleRad + (rand.nextFloat() - 0.5f) * 1.1f)
                        pleco.pauseTimer = 2.0f + rand.nextFloat() * 2.6f
                    }
                }
            }
            SurfacePlane.TRANSIT -> {
                pleco.transitProgress += dt * 0.48f
                val u = pleco.transitProgress.coerceIn(0f, 1f)
                val ease = u * u * (3f - 2f * u)
                val prevX = pleco.normX; val prevY = pleco.normY; val prevZ = pleco.zDepth
                // Graceful curved 3D swim arc between wood & glass!
                val arcLift = sin(u * PI.toFloat()) * 0.045f
                pleco.normX = pleco.startX + (pleco.endX - pleco.startX) * ease
                pleco.normY = (pleco.startY + (pleco.endY - pleco.startY) * ease - arcLift).coerceIn(0.16f, 0.86f)
                pleco.zDepth = pleco.startZ + (pleco.endZ - pleco.startZ) * ease
                val vx = pleco.normX - prevX
                val vy = pleco.normY - prevY
                val vz = (pleco.zDepth - prevZ) * 0.65f
                val hSpd = hypot(vx, vz)
                if (hSpd > 0.0005f) {
                    val tYaw = atan2(vz, vx)
                    val dyaw = wrapAngleRad(tYaw - pleco.yaw)
                    pleco.yaw = wrapAngleRad(pleco.yaw + dyaw * (1f - exp(-5.0f * dt)))
                    pleco.turnCurve += ((dyaw * 0.8f).coerceIn(-1.0f, 1.0f) - pleco.turnCurve) * (1f - exp(-5.0f * dt))
                    pleco.pitch += (atan2(vy, hSpd).coerceIn(-0.65f, 0.65f) - pleco.pitch) * (1f - exp(-5.0f * dt))
                }
                if (pleco.transitProgress >= 1f) {
                    pleco.plane = pleco.nextPlane
                    pleco.zDepth = pleco.endZ
                    pleco.pauseTimer = 2.4f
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
                c.normX = (c.normX + cos(c.yaw) * 0.08f * dt).coerceIn(0.14f, 0.86f)
                val dashPitch = -cos(u * PI.toFloat()) * 0.68f
                c.pitch += (dashPitch - c.pitch) * (1f - exp(-8.0f * dt))
                c.turnCurve *= exp(-5.0f * dt)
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
                // Continuous 360° 3D heading turn across the sloped sand floor (ZERO 2D flip!)
                val targetYaw = atan2(dz * 0.85f, dx)
                var dyaw = wrapAngleRad(targetYaw - c.yaw)
                if (abs(dyaw) > 2.85f) {
                    dyaw = if (c.zDepth > 0.42f) -abs(dyaw) else abs(dyaw)
                }
                c.yaw = wrapAngleRad(c.yaw + dyaw * (1f - exp(-4.8f * dt)))
                val tgtCurve = (dyaw * 0.78f).coerceIn(-1.05f, 1.05f)
                c.turnCurve += (tgtCurve - c.turnCurve) * (1f - exp(-5.5f * dt))
                c.normX = (c.normX + cos(c.yaw) * spd * dt).coerceIn(0.12f, 0.84f)
                c.zDepth = (c.zDepth + sin(c.yaw) * spd * 0.85f * dt).coerceIn(0.16f, 0.72f)
                c.dir = if (cos(c.yaw) >= 0f) 1f else -1f
                c.snuffleTimer += dt
                if (c.snuffleTimer > 0.82f && rand.nextFloat() < 0.48f) {
                    c.snuffleTimer = 0f
                    spawnSandPuff(tankX + c.normX * tankW + cos(c.yaw) * tankW * 0.018f, sandFloorYAtZ(c.zDepth))
                }
            } else {
                c.turnCurve *= exp(-4.5f * dt)
            }
            val foragePitch = sin(c.phase * 0.65f) * 0.08f
            c.pitch += (foragePitch - c.pitch) * (1f - exp(-5.0f * dt))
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

        // E. Red Cherry / Blue Dream / Crystal Bee Shrimps (TRUE 360° 3D walking, turning, grazing & curving 3D swim hops!)
        for (sIdx in shrimps.indices) {
            val s = shrimps[sIdx]
            s.phase = (s.phase + dt * (if (s.hopProgress > 0f) 11.5f else 6.2f)) % 628.3185f
            if (s.hopProgress > 0f) {
                s.hopProgress += dt * 1.10f
                val u = s.hopProgress.coerceIn(0f, 1f)
                s.zDepth = s.hopStartZ + (s.hopEndZ - s.hopStartZ) * u
                val hDx = s.hopEndX - s.hopStartX
                val hDzPx = (s.hopEndZ - s.hopStartZ) * (tankW * 0.56f)
                val hopYaw = atan2(hDzPx, hDx)
                val dyaw = wrapAngleRad(hopYaw - s.yaw)
                s.yaw = wrapAngleRad(s.yaw + dyaw * (1f - exp(-7.5f * dt)))
                s.turnCurve += ((dyaw * 0.75f).coerceIn(-1.0f, 1.0f) - s.turnCurve) * (1f - exp(-6.0f * dt))
                val hopPitch = -cos(u * PI.toFloat()) * 0.48f
                s.pitch += (hopPitch - s.pitch) * (1f - exp(-7.0f * dt))
                s.dir = if (cos(s.yaw) >= 0f) 1f else -1f
                if (s.hopProgress >= 1f) {
                    s.hopProgress = 0f
                    s.zDepth = evalShrimpHomeZ(s.homeKind)
                    s.targetYaw = s.yaw
                    s.pauseTimer = 1.4f + rand.nextFloat() * 2.0f
                }
                continue
            }

            val sx = evalShrimpHomeX(s.homeKind, s.t) + s.grazeOffX
            val sy = evalShrimpHomeY(s.homeKind, s.t)
            // Gather 3 shrimps eagerly around any sunken algae wafer on the sand bed!
            if (activeWaferPxX > 0f && sIdx < 3 && s.homeKind != 6 && rand.nextFloat() < dt * 1.6f) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                s.homeKind = 6
                s.t = 0.25f + sIdx * 0.25f
                s.grazeOffX = 0f
                s.hopEndX = evalShrimpHomeX(6, s.t)
                s.hopEndY = evalShrimpHomeY(6, s.t)
                s.hopEndZ = evalShrimpHomeZ(6)
                s.hopProgress = 0.01f
                continue
            } else if (activeWaferPxX <= 0f && s.homeKind == 6) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                s.homeKind = rand.nextInt(6)
                s.t = 0.25f + rand.nextFloat() * 0.50f
                s.grazeOffX = 0f
                s.hopEndX = evalShrimpHomeX(s.homeKind, s.t)
                s.hopEndY = evalShrimpHomeY(s.homeKind, s.t)
                s.hopEndZ = evalShrimpHomeZ(s.homeKind)
                s.hopProgress = 0.01f
                continue
            }

            var startled = false
            for (i in 0 until activeBettaCount) {
                if (hypot(bettas[i].nx[0] - sx, bettas[i].ny[0] - sy) < tankW * 0.085f) {
                    startled = true; break
                }
            }
            if (startled || (s.homeKind != 6 && rand.nextFloat() < dt * 0.075f)) {
                s.hopStartX = sx; s.hopStartY = sy; s.hopStartZ = s.zDepth
                if ((s.homeKind == 0 || s.homeKind == 1) && rand.nextFloat() < 0.55f) {
                    s.t = (s.t + (if (rand.nextBoolean()) 0.22f else -0.22f)).coerceIn(0.14f, 0.86f)
                } else {
                    s.homeKind = rand.nextInt(6)
                    s.t = 0.20f + rand.nextFloat() * 0.60f
                }
                s.grazeOffX = 0f
                s.hopEndX = evalShrimpHomeX(s.homeKind, s.t)
                s.hopEndY = evalShrimpHomeY(s.homeKind, s.t)
                s.hopEndZ = evalShrimpHomeZ(s.homeKind)
                s.hopProgress = 0.01f
            } else if (s.homeKind == 0 || s.homeKind == 1) {
                // Smooth stop-and-go 3D walking & continuous 3D turning along the spiderwood branches!
                val wAng = if (s.homeKind == 0) evalWoodMainAng(s.t) else evalWoodUpperAng(s.t)
                val trDx = cos(wAng) * s.dir
                val trDy = sin(wAng) * s.dir
                s.targetYaw = if (trDx >= 0f) 0f else PI.toFloat()
                var dyaw = wrapAngleRad(s.targetYaw - s.yaw)
                if (abs(dyaw) > 2.85f) dyaw = -abs(dyaw)
                s.yaw = wrapAngleRad(s.yaw + dyaw * (1f - exp(-4.2f * dt)))
                s.turnCurve += ((dyaw * 0.7f).coerceIn(-0.95f, 0.95f) - s.turnCurve) * (1f - exp(-5.0f * dt))
                val woodPitch = atan2(trDy, abs(trDx).coerceAtLeast(0.30f)).coerceIn(-0.62f, 0.62f)
                s.pitch += (woodPitch - s.pitch) * (1f - exp(-4.5f * dt))
                s.pauseTimer -= dt
                if (s.pauseTimer <= 0f) {
                    val aligned = abs(cos(s.yaw)).coerceIn(0.15f, 1f)
                    s.t += s.dir * 0.022f * aligned * dt
                    if (s.t > 0.85f) { s.dir = -1f; s.pauseTimer = 1.4f + rand.nextFloat() * 2.0f }
                    else if (s.t < 0.15f) { s.dir = 1f; s.pauseTimer = 1.4f + rand.nextFloat() * 2.0f }
                    else if (rand.nextFloat() < dt * 0.25f) { s.pauseTimer = 1.2f + rand.nextFloat() * 2.2f }
                }
            } else {
                // Active 360° 3D foraging turns across stones, moss cushions & Catappa leaves!
                s.pauseTimer -= dt
                if (s.pauseTimer <= 0f) {
                    s.targetYaw = (rand.nextFloat() * 2f - 1f) * PI.toFloat()
                    s.pauseTimer = 2.0f + rand.nextFloat() * 2.8f
                }
                val dyaw = wrapAngleRad(s.targetYaw - s.yaw)
                s.yaw = wrapAngleRad(s.yaw + dyaw * (1f - exp(-3.2f * dt)))
                s.turnCurve += ((dyaw * 0.7f).coerceIn(-0.95f, 0.95f) - s.turnCurve) * (1f - exp(-5.0f * dt))
                s.pitch += (sin(s.phase * 0.4f) * 0.08f - s.pitch) * (1f - exp(-4.5f * dt))
                s.grazeOffX = (s.grazeOffX + cos(s.yaw) * tankW * 0.008f * dt).coerceIn(-tankW * 0.016f, tankW * 0.016f)
                s.dir = if (cos(s.yaw) >= 0f) 1f else -1f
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

    private fun drawRoomAndLamp(
        canvas: MinamoCanvas,
        w: Float,
        h: Float,
        drawFixtureVector: Boolean,
        enableBatteryIndicator: Boolean,
        isCharging: Boolean
    ) {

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

        if (drawFixtureVector) {
            drawLampFixtureVector(canvas, w, enableBatteryIndicator, isCharging)
        }
    }

    private fun drawLampFixtureVector(
        canvas: MinamoCanvas,
        w: Float,
        enableBatteryIndicator: Boolean,
        isCharging: Boolean
    ) {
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
        canvas: MinamoCanvas,
        wInt: Int,
        hInt: Int,
        waterClarity: Float,
        isBatterySaver: Boolean,
        enableBatteryIndicator: Boolean,
        isCharging: Boolean
    ) {
        var bBmp = fullBackdropBitmap
        if (bBmp == null || bBmp.isRecycled) {
            // Exact Mali POT 512x1024 RGB_565 in GLES mode (1.0 MB GPU VRAM, 0.0 MB/s per-frame upload!)
            val bakeW = if (canvas.isGlesBackend) 512 else wInt.coerceAtLeast(240).coerceAtMost(720)
            val bakeH = if (canvas.isGlesBackend) 1024 else ((hInt.coerceAtLeast(320) * (bakeW.toFloat() / wInt.coerceAtLeast(240).toFloat())).roundToInt() and 1.inv()).coerceAtLeast(320)
            val bmp = Bitmap.createBitmap(bakeW, bakeH, Bitmap.Config.RGB_565)
            val c = Canvas(bmp)
            c.scale(bakeW.toFloat() / wInt.coerceAtLeast(240).toFloat(), bakeH.toFloat() / hInt.coerceAtLeast(320).toFloat())
            bakeCanvas.bindCanvas(c)
            val prevFillDither = fillPaint.isDither
            val prevGradDither = gradPaint.isDither
            fillPaint.isDither = true
            gradPaint.isDither = true
            val savedBeamTop = aqPal.beamTop
            val savedBeamBot = aqPal.beamBot
            if (aqPal.isAmoled) {
                aqPal.beamTop = withAlpha(savedBeamTop, ((savedBeamTop ushr 24) * 0.42f).toInt().coerceIn(8, 24))
                aqPal.beamBot = withAlpha(savedBeamBot, 0)
            }
            try {
                drawRoomAndLamp(
                    bakeCanvas,
                    w = wInt.toFloat(),
                    h = hInt.toFloat(),
                    drawFixtureVector = false,
                    enableBatteryIndicator = false,
                    isCharging = false
                )
                bakeCanvas.save()
                bakeCanvas.clipRect(tankX, tankY, tankX + tankW, tankY + tankH)
                drawStaticWaterAndSeams(bakeCanvas)
                drawStaticRaysAndShade(bakeCanvas, waterClarity, isBatterySaver)
                drawBackgroundFlora(bakeCanvas, isBatterySaver)
                drawStaticSubstrate(bakeCanvas)
                drawAdaGlassHardware(bakeCanvas)
                drawInteriorDepthVignette(bakeCanvas)
                bakeCanvas.restore()
            } finally {
                aqPal.beamTop = savedBeamTop
                aqPal.beamBot = savedBeamBot
                fillPaint.isDither = prevFillDither
                gradPaint.isDither = prevGradDither
            }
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
        if (aqPal.isAmoled && canvas.isGlesBackend && hInt > 0) {
            // AMOLED Fast-Path: Skip shading ~1.4M pure-black wall pixels above lamp & below tank (already cleared to 0x000000!)
            val yTopPx = (lampY - 10f).coerceIn(0f, hInt.toFloat())
            val yBotPx = (tankY + tankH + 14f).coerceIn(yTopPx, hInt.toFloat())
            val sTop = ((yTopPx / hInt.toFloat()) * bBmp.height).toInt().coerceIn(0, bBmp.height - 1)
            val sBot = ((yBotPx / hInt.toFloat()) * bBmp.height).roundToInt().coerceIn(sTop + 1, bBmp.height)
            srcRect.set(0, sTop, bBmp.width, sBot)
            destRect.set(0f, yTopPx, wInt.toFloat(), yBotPx)
            canvas.drawBitmap(bBmp, srcRect, destRect, bitmapPaint)
        } else {
            destRect.set(0f, 0f, wInt.toFloat(), hInt.toFloat())
            canvas.drawBitmap(bBmp, null, destRect, bitmapPaint)
        }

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
        // Render twin cables + LED lamp bar at crisp native display resolution (24 verts, razor-sharp!)
        drawLampFixtureVector(canvas, w, enableBatteryIndicator, isCharging)
    }

    private fun drawStaticWaterAndSeams(canvas: MinamoCanvas) {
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
    }

    /**
     * Live 3D Parallax Rimless Glass Box Perspective (~20 vertices, ~0.02ms!):
     * - Shifts receding back-glass silicone seams and tinted left/right side-glass depth planes
     *   in real-time as you tilt or scroll, turning the aquarium into a true 3D glass diorama!
     */
    private fun draw3DGlassBoxPerspective(canvas: MinamoCanvas) {
        val insetX = tankW * 0.068f
        val pBackX = (-liveParallaxX * tankW * 0.036f).coerceIn(-insetX * 0.72f, insetX * 0.72f)
        val pBackY = (-liveParallaxY * tankH * 0.014f).coerceIn(-tankH * 0.014f, tankH * 0.014f)
        val backL = tankX + insetX + pBackX
        val backR = tankX + tankW - insetX + pBackX
        val backTopY = (tankY + tankH * 0.024f + pBackY).coerceIn(tankY + 2f, waterY - 2f)
        val backWaterY = (waterY - tankH * 0.022f + pBackY).coerceIn(tankY + 4f, waterY - 1f)
        val backBotY = (sandY - tankH * 0.095f + pBackY).coerceIn(waterY + 20f, sandY - 8f)

        // Subtle cool-tinted left & right inner glass side-wall depth planes (creates instant 3D cube cavity!)
        if (!aqPal.isAmoled) {
            val sideShade = if (aqPal.isNight) 0x26040E14 else 0x1E123230
            canvas.drawQuadColor(tankX, waterY, backL, backWaterY, backL, backBotY, tankX, sandY, sideShade)
            canvas.drawQuadColor(tankX + tankW, waterY, backR, backWaterY, backR, backBotY, tankX + tankW, sandY, sideShade)
        }

        // Receding low-iron silicone corner seams
        val seamTopCol = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 54 else 76)
        val seamSideCol = withAlpha(aqPal.glassEdge, if (aqPal.isAmoled) 36 else 52)
        canvas.drawLineColor(backL, backTopY, backR, backTopY, 1.15f, seamTopCol)
        canvas.drawLineColor(tankX, tankY, backL, backTopY, 1.15f, seamTopCol)
        canvas.drawLineColor(tankX + tankW, tankY, backR, backTopY, 1.15f, seamTopCol)
        canvas.drawLineColor(backL, backTopY, backL, backBotY, 1.05f, seamSideCol)
        canvas.drawLineColor(backR, backTopY, backR, backBotY, 1.05f, seamSideCol)
    }

    private fun drawStaticRaysAndShade(canvas: MinamoCanvas, waterClarity: Float, isBatterySaver: Boolean) {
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

    private fun drawWaterMotesOnly(canvas: MinamoCanvas, isBatterySaver: Boolean) {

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
    private fun drawUndersideMeniscusReflections(canvas: MinamoCanvas, activeBettaCount: Int) {
        if (aqPal.isAmoled) return
        val insetX = tankW * 0.068f
        val pBackX = (-liveParallaxX * tankW * 0.036f).coerceIn(-insetX * 0.72f, insetX * 0.72f)
        val pBackY = (-liveParallaxY * tankH * 0.014f).coerceIn(-tankH * 0.014f, tankH * 0.014f)
        val backL = tankX + insetX + pBackX
        val backR = tankX + tankW - insetX + pBackX
        val backWaterY = (waterY - tankH * 0.022f + pBackY).coerceIn(tankY + 4f, waterY - 1f)

        // Smooth GPU-gradient 3D underside water surface trapezoid (Total Internal Reflection!)
        val rearCol = withAlpha(aqPal.lampGlow, if (aqPal.isNight) 54 else 78)
        val frontCol = withAlpha(aqPal.lampGlow, if (aqPal.isNight) 14 else 24)
        canvas.drawQuadGrad(
            backL, backWaterY, rearCol,
            backR, backWaterY, rearCol,
            tankX + tankW, waterY, frontCol,
            tankX, waterY, frontCol
        )

        // Subtle animated specular surface ripples gliding across the 3D underside water plane
        val ripCol = withAlpha(0xFFFFFFFF.toInt(), if (aqPal.isNight) 34 else 58)
        for (r in 0..2) {
            val frac = 0.24f + r * 0.27f
            val ry = backWaterY + (waterY - backWaterY) * frac
            val drift = sin(simTime * 1.9f + r * 1.8f) * (tankW * 0.026f)
            val spanL = tankX + tankW * (0.14f + r * 0.08f) + drift
            val spanR = spanL + tankW * (0.18f + (r % 2) * 0.08f)
            canvas.drawLineColor(spanL, ry, spanR, ry, 1.1f, ripCol)
        }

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
    private fun drawCreatureSandShadows(canvas: MinamoCanvas, activeBettaCount: Int, enableCleaners: Boolean) {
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
    private fun drawInteriorDepthVignette(canvas: MinamoCanvas) {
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
    private fun drawAdaGlassHardware(canvas: MinamoCanvas) {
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
    private fun drawBackgroundFlora(canvas: MinamoCanvas, isBatterySaver: Boolean) {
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
    private fun drawStaticSubstrate(c: MinamoCanvas) {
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

        // Subtle dark gravel grain along the sand-to-soil border + 3D front cut-glass sand cross-section lip!
        if (!aqPal.isAmoled) {
            fillPaint.color = withAlpha(aqPal.stoneDark, 110)
            for (g in 0 until 14) {
                val gx = tankX + tankW * (0.06f + g * 0.068f)
                val gy = sandY + tankH * (0.005f + ((g * 29) % 5) * 0.007f)
                val gr = (tankW * (0.0032f + (g % 3) * 0.0014f)).coerceIn(1.2f, 3.2f)
                c.drawOval(gx - gr * 1.4f, gy - gr * 0.7f, gx + gr * 1.4f, gy + gr * 0.7f, fillPaint)
            }
            // Front glass cut-edge sand cross-section (distinct darker vertical sand layer right behind bottom glass!)
            val crossTopY = botY - (tankH * 0.034f).coerceIn(10f, 28f)
            fillPaint.color = TimeOfDayPalette.lerpColor(aqPal.sandBot, aqPal.soilBack, 0.34f) or (0xFF shl 24)
            c.drawRect(tankX, crossTopY, tankX + tankW, botY, fillPaint)
            strokePaint.color = withAlpha(aqPal.sandTop, 110)
            strokePaint.strokeWidth = 1.1f
            c.drawLine(tankX, crossTopY, tankX + tankW, crossTopY, strokePaint)
        }
    }

    private fun drawSandCausticsOnly(canvas: MinamoCanvas, isBatterySaver: Boolean) {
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
    private fun drawMidgroundHardscape(canvas: MinamoCanvas, isBatterySaver: Boolean) {
        // Tight-cropped horizontal span (0.34..1.00 of tankW -> skips ~34% empty alpha=0 pixel fill every frame!)
        val midLeftX = tankX + tankW * 0.34f
        val midTopY = tankY + tankH * 0.25f
        val midWorldH = (tankH * 0.75f).coerceAtLeast(64f)
        val midWorldW = (tankW * 0.66f).coerceAtLeast(64f)
        val bmpW = midWorldW.roundToInt().coerceIn(64, 448)
        val bmpH = (midWorldH * (bmpW.toFloat() / midWorldW)).roundToInt().coerceAtLeast(64)

        var mBmp = staticMidHardscapeBitmap
        if (mBmp == null || mBmp.isRecycled || mBmp.width != bmpW || mBmp.height != bmpH) {
            mBmp?.let { if (!it.isRecycled) it.recycle() }
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(bmpW.toFloat() / midWorldW, bmpH.toFloat() / midWorldH)
            c.translate(-midLeftX, -midTopY)
            bakeCanvas.bindCanvas(c)
            // Under-arch cave ambient occlusion shadow beneath Spiderwood root arch (baked once -> 0.00ms/frame!)
            if (!aqPal.isAmoled) {
                fillPaint.color = 0x3C0B1618
                bakeCanvas.drawOval(
                    tankX + tankW * 0.40f, sandY - tankH * 0.036f,
                    tankX + tankW * 0.80f, sandY + tankH * 0.022f,
                    fillPaint
                )
            }
            // 1. Midground Stone Anchor Cluster supporting the Spiderwood Base (Golden-Ratio ~68% right!)
            drawSculptedStone(bakeCanvas, tankX + tankW * 0.76f, sandY - tankH * 0.042f, tankW * 0.095f, tankH * 0.052f)
            drawSculptedStone(bakeCanvas, tankX + tankW * 0.62f, sandY - tankH * 0.018f, tankW * 0.074f, tankH * 0.038f)
            drawSculptedStone(bakeCanvas, tankX + tankW * 0.86f, sandY - tankH * 0.068f, tankW * 0.068f, tankH * 0.040f)

            // 2. Sculpted Multi-Branch Spiderwood Root Arch (forming a natural dark cave underneath!)
            drawTaperedWoodCurve(bakeCanvas, 2, tankW * 0.016f, tankW * 0.005f, aqPal.woodDark)
            drawTaperedWoodCurve(bakeCanvas, 0, tankW * 0.024f, tankW * 0.0055f, aqPal.woodMid)
            drawTaperedWoodCurve(bakeCanvas, 1, tankW * 0.015f, tankW * 0.0040f, aqPal.woodRim)

            // Epiphytic Velvety Java Moss Cushions draped right along the upper curves of the spiderwood!
            for (mt in mossTFracs) {
                val mx = evalWoodMainX(mt)
                val my = evalWoodMainY(mt) - tankH * 0.014f
                val mr = tankW * (0.024f + (1f - mt) * 0.012f)
                drawMossCushion(bakeCanvas, mx, my, mr)
            }
            drawMossCushion(bakeCanvas, tankX + tankW * 0.84f, sandY - tankH * 0.088f, tankW * 0.040f)

            // Broad-Leaf Anubias Hammocks (stiff leathery leaves where Bettas lounge — baked into midground island!)
            drawAnubiasCluster(bakeCanvas, tankX + tankW * 0.64f, sandY - tankH * 0.13f, tankW * 0.00205f)
            drawAnubiasCluster(bakeCanvas, tankX + tankW * 0.45f, sandY - tankH * 0.10f, tankW * 0.00175f)

            staticMidHardscapeBitmap = bmp
            mBmp = bmp
        }
        val pMidX = (-liveParallaxX * tankW * 0.015f).coerceIn(-tankW * 0.022f, tankW * 0.022f)
        destRect.set(midLeftX + pMidX, midTopY, midLeftX + midWorldW + pMidX, midTopY + midWorldH)
        canvas.drawBitmap(mBmp, null, destRect, bitmapPaint)

        // 3. Java Fern swaying fronds: 1 static GPU vertex-shader draw call (0 CPU paths!) or software fallback
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            g3d.drawPlantPlaneGpu(gBatch, 0, simTime, pMidX, 0f, 0f)
        } else {
            drawJavaFernCluster(canvas, tankX + tankW * 0.72f + pMidX, sandY - tankH * 0.14f, tankH * 0.24f, isBatterySaver)
            drawJavaFernCluster(canvas, tankX + tankW * 0.54f + pMidX, sandY - tankH * 0.18f, tankH * 0.17f, isBatterySaver)
        }
    }

    /**
     * Foreground Botanicals (z = 0.25):
     * - Static stone, Marimo moss, Catappa leaves & Alder cones baked into 1 compact strip bitmap!
     * - Swaying Cryptocoryne rosettes & Dwarf Hairgrass rendered via 1 static GPU vertex-shader draw!
     */
    private fun drawForegroundBotanicals(canvas: MinamoCanvas) {
        val foreTopY = tankY + tankH * 0.78f
        val foreWorldH = (tankH * 0.22f).coerceAtLeast(32f)
        val foreWorldW = tankW.coerceAtLeast(64f)
        val bmpW = foreWorldW.roundToInt().coerceIn(64, 512)
        val bmpH = (foreWorldH * (bmpW.toFloat() / foreWorldW)).roundToInt().coerceAtLeast(32)

        var fBmp = staticForeBotanicalsBitmap
        if (fBmp == null || fBmp.isRecycled || fBmp.width != bmpW || fBmp.height != bmpH) {
            fBmp?.let { if (!it.isRecycled) it.recycle() }
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(bmpW.toFloat() / foreWorldW, bmpH.toFloat() / foreWorldH)
            c.translate(-tankX, -foreTopY)
            bakeCanvas.bindCanvas(c)
            // Foreground left accent river stone + velvety Marimo moss cushion
            drawSculptedStone(bakeCanvas, tankX + tankW * 0.22f, sandY - tankH * 0.004f, tankW * 0.068f, tankH * 0.032f)
            drawMossCushion(bakeCanvas, tankX + tankW * 0.24f, sandY - tankH * 0.028f, tankW * 0.032f)
            // Fallen Indian Almond (Catappa) leaves + tiny dark Alder Cones on the sand
            drawCatappaLeaf(bakeCanvas, tankX + tankW * 0.38f, sandY + tankH * 0.024f, 9f)
            drawCatappaLeaf(bakeCanvas, tankX + tankW * 0.64f, sandY + tankH * 0.032f, -12f)
            drawAlderCone(bakeCanvas, tankX + tankW * 0.46f, sandY + tankH * 0.030f)
            drawAlderCone(bakeCanvas, tankX + tankW * 0.29f, sandY + tankH * 0.028f)
            staticForeBotanicalsBitmap = bmp
            fBmp = bmp
        }
        val pForeX = (liveParallaxX * tankW * 0.016f).coerceIn(-tankW * 0.022f, tankW * 0.022f)
        destRect.set(tankX + pForeX, foreTopY, tankX + foreWorldW + pForeX, foreTopY + foreWorldH)
        canvas.drawBitmap(fBmp, null, destRect, bitmapPaint)

        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            g3d.drawPlantPlaneGpu(gBatch, 1, simTime, pForeX, 0f, 0f)
        } else {
            drawCryptocoryneRosette(canvas, tankX + tankW * 0.30f + pForeX, sandY + tankH * 0.004f, tankW * 0.0018f)
            drawCryptocoryneRosette(canvas, tankX + tankW * 0.72f + pForeX, sandY + tankH * 0.006f, tankW * 0.0019f)
            drawHairgrassTuft(canvas, tankX + tankW * 0.16f + pForeX, sandY + tankH * 0.010f, tankH * 0.072f)
            drawHairgrassTuft(canvas, tankX + tankW * 0.56f + pForeX, sandY + tankH * 0.004f, tankH * 0.062f)
            drawHairgrassTuft(canvas, tankX + tankW * 0.80f + pForeX, sandY + tankH * 0.010f, tankH * 0.068f)
        }
    }

    /** Foreground Framing Plants (z = 0.11 — IN FRONT of hiding & midground Bettas, GPU reactive sway!) */
    private fun drawForegroundFramingPlants(canvas: MinamoCanvas) {
        val pFrontX = (liveParallaxX * tankW * 0.024f).coerceIn(-tankW * 0.032f, tankW * 0.032f)
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            g3d.drawPlantPlaneGpu(gBatch, 2, simTime, pFrontX, leftPlantBend * tankW * 0.045f, rightPlantBend * tankW * 0.045f)
        } else {
            drawVallisneriaGroup(canvas, tankX + tankW * 0.068f + pFrontX, tankH * 0.50f, 4, aqPal.plantFront, 1.0f, 1.0f, leftPlantBend * tankW * 0.045f)
            drawVallisneriaGroup(canvas, tankX + tankW * 0.932f + pFrontX, tankH * 0.47f, 4, aqPal.plantFront, 0.94f, 1.0f, rightPlantBend * tankW * 0.045f)
        }
    }

    private fun drawVallisneriaGroup(
        canvas: MinamoCanvas,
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

    private fun drawJavaFernCluster(canvas: MinamoCanvas, cx: Float, cy: Float, maxLen: Float, isBatterySaver: Boolean) {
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

    private fun drawAnubiasCluster(canvas: MinamoCanvas, cx: Float, cy: Float, scale: Float) {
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

    private fun drawCryptocoryneRosette(canvas: MinamoCanvas, cx: Float, cy: Float, scale: Float) {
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

    private fun drawHairgrassTuft(canvas: MinamoCanvas, cx: Float, cy: Float, heightPx: Float) {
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

    private fun drawSculptedStone(canvas: MinamoCanvas, cx: Float, cy: Float, rx: Float, ry: Float) {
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

    private fun drawTaperedWoodCurve(canvas: MinamoCanvas, curveId: Int, rStart: Float, rEnd: Float, fillCol: Int) {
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

    private fun drawMossCushion(canvas: MinamoCanvas, cx: Float, cy: Float, r: Float) {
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

    private fun drawCatappaLeaf(canvas: MinamoCanvas, cx: Float, cy: Float, deg: Float) {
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

    private fun drawAlderCone(canvas: MinamoCanvas, cx: Float, cy: Float) {
        val r = (tankW * 0.0085f).coerceIn(2.6f, 6.2f)
        fillPaint.color = aqPal.woodDark
        canvas.drawOval(cx - r * 1.25f, cy - r * 0.85f, cx + r * 1.25f, cy + r * 0.85f, fillPaint)
        strokePaint.color = aqPal.woodRim
        strokePaint.strokeWidth = 0.8f
        canvas.drawLine(cx - r * 0.5f, cy - r * 0.6f, cx - r * 0.5f, cy + r * 0.6f, strokePaint)
        canvas.drawLine(cx + r * 0.2f, cy - r * 0.65f, cx + r * 0.2f, cy + r * 0.65f, strokePaint)
    }

    // =========================================================================
    // 4 GENUINELY DISTINCT 3D VOLUMETRIC BETTA & PLEATED SILK RENDERERS!
    // =========================================================================

    private fun shadeBettaColor(baseCol: Int, hiCol: Int, darkCol: Int, tone: Float, alpha: Int = 255): Int {
        val c = if (tone >= 0f) {
            TimeOfDayPalette.lerpColor(baseCol, hiCol, tone.coerceIn(0f, 1f))
        } else {
            TimeOfDayPalette.lerpColor(baseCol, darkCol, (-tone).coerceIn(0f, 1f))
        }
        return withAlpha(c, alpha.coerceIn(0, 255))
    }

    private fun drawArticulatedBetta(canvas: MinamoCanvas, b: BettaFish, isBatterySaver: Boolean) {
        val avgZ = b.nz[2]
        val fogAmt = depthFog(avgZ)
        val unitLen = (tankW * 0.076f).coerceIn(25f, 78f)
        val zScalePx = tankW * 0.58f

        val spdNormForWave = (b.speed / tankW.coerceAtLeast(1f)).coerceIn(0f, 0.35f)
        for (i in 0 until SPINE_N) {
            projX[i] = b.nx[i]
            projY[i] = b.ny[i]
            projS[i] = perspScale(b.nz[i]) // True 1.24x front -> 0.58x back perspective sizing!
        }

        // True 3D Singularity-Free Orthonormal Frame (F, U, R) along all 12 joints!
        val cosPHead = cos(b.pitch)
        val headFx = cos(b.yaw) * cosPHead
        val headFy = sin(b.pitch)
        val headFz = sin(b.yaw) * cosPHead
        for (i in 0 until SPINE_N) {
            val pIdx = if (i == 0) 0 else i - 1
            val nIdx = if (i == SPINE_N - 1) SPINE_N - 1 else i + 1
            val d3x = b.nx[pIdx] - b.nx[nIdx]
            val d3y = b.ny[pIdx] - b.ny[nIdx]
            val d3z = (b.nz[pIdx] - b.nz[nIdx]) * zScalePx
            val d3Len = sqrtSafe(d3x * d3x + d3y * d3y + d3z * d3z)
            var fx3: Float; var fy3: Float; var fz3: Float
            if (d3Len < 0.001f) {
                fx3 = headFx; fy3 = headFy; fz3 = headFz
            } else {
                fx3 = d3x / d3Len; fy3 = d3y / d3Len; fz3 = d3z / d3Len
                if (i == 0) {
                    fx3 = fx3 * 0.45f + headFx * 0.55f
                    fy3 = fy3 * 0.45f + headFy * 0.55f
                    fz3 = fz3 * 0.45f + headFz * 0.55f
                    val hl = sqrtSafe(fx3 * fx3 + fy3 * fy3 + fz3 * fz3).coerceAtLeast(0.001f)
                    fx3 /= hl; fy3 /= hl; fz3 /= hl
                }
            }
            tangX[i] = fx3
            tangY[i] = fy3
            tangZ[i] = fz3

            // Gram-Schmidt dorsal-up U from worldUp (0, -1, 0) orthogonal to F:
            // uy3 is strictly negative at every 3D yaw 0..360° -> C∞ smooth, ZERO flips!
            val ux3 = fy3 * fx3
            val uy3 = -(1f - fy3 * fy3)
            val uz3 = fy3 * fz3
            val u3Len = sqrtSafe(ux3 * ux3 + uy3 * uy3 + uz3 * uz3).coerceAtLeast(0.001f)
            val nux = ux3 / u3Len
            val nuy = uy3 / u3Len
            val nuz = uz3 / u3Len
            upX[i] = nux
            upY[i] = nuy
            upZ[i] = nuz

            // Exact 3D Right-Flank unit vector R = F × U (points toward viewer -Z when swimming right +X!)
            var rx3 = fy3 * nuz - fz3 * nuy
            var ry3 = fz3 * nux - fx3 * nuz
            var rz3 = fx3 * nuy - fy3 * nux
            val r3Len = sqrtSafe(rx3 * rx3 + ry3 * ry3 + rz3 * rz3).coerceAtLeast(0.001f)
            rx3 /= r3Len; ry3 /= r3Len; rz3 /= r3Len
            rightX[i] = rx3
            rightY[i] = ry3
            rightZ[i] = rz3

            val hLen = hypot(fx3, fz3).coerceAtLeast(0.001f)
            latX[i] = -fz3 / hLen
        }

        // Authentic lateral (horizontal X-Z) traveling S-wave along the trailing body & tail
        for (i in 2 until SPINE_N) {
            val frac = (i - 1).toFloat() / (SPINE_N - 2).toFloat()
            val amp = unitLen * (0.044f + spdNormForWave * 0.14f) * frac * frac * projS[i]
            val wave = sin(b.swimPhase - i * 0.56f) * amp
            projX[i] += rightX[i] * wave * 0.58f
            projY[i] += upY[i] * wave * 0.08f
        }

        val spdNorm = b.speed / tankW.coerceAtLeast(1f)
        val billow = (1.18f - (spdNorm * 0.88f).coerceAtMost(0.32f)) + b.flare * 0.28f
        val inShaft = isInLightShaft(b.nx[2])
        val sunBoost = if (inShaft) (if (aqPal.isNight) 0.18f else 0.28f) else 0f
        val moonGlint = if (aqPal.isNight || aqPal.isAmoled) (0.5f + 0.5f * sin(simTime * 2.2f + b.swimPhase * 0.4f)) else 0f

        val bodyCol = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.bodyCol, aqPal.lampGlow, sunBoost * 0.42f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val rawBodyHi = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.bodyHi, aqPal.lampGlow, sunBoost * 0.85f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val bodyHiCol = if (moonGlint > 0f) (TimeOfDayPalette.lerpColor(rawBodyHi, aqPal.lampGlow, moonGlint * 0.36f) or (0xFF shl 24)) else rawBodyHi
        val bodyShadowCol = TimeOfDayPalette.lerpColor(bodyCol, aqPal.contour, 0.58f) or (0xFF shl 24)
        val spotCol = TimeOfDayPalette.lerpColor(b.spotCol, aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val spotHiCol = TimeOfDayPalette.lerpColor(spotCol, bodyHiCol, 0.38f) or (0xFF shl 24)

        val finBaseRgb = TimeOfDayPalette.lerpColor(b.finBase, aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val finMidRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.finMid, aqPal.lampGlow, sunBoost * 0.52f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val finTipRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(b.finTip, aqPal.lampGlow, sunBoost * 0.88f), aqPal.fogColor, fogAmt) or (0xFF shl 24)
        val finShadeRgb = TimeOfDayPalette.lerpColor(finBaseRgb, aqPal.contour, 0.50f) or (0xFF shl 24)
        val finHiRgb = TimeOfDayPalette.lerpColor(finTipRgb, 0xFFFFFFFF.toInt(), if (inShaft) 0.42f else 0.26f) or (0xFF shl 24)
        val contourCol = withAlpha(aqPal.contour, if (aqPal.isAmoled) 235 else 218)

        val dorsalScale = when (b.variety) {
            BettaVariety.HALFMOON -> 1.20f
            BettaVariety.CROWNTAIL -> 1.08f
            BettaVariety.DUMBO_VEIL -> 0.98f
            BettaVariety.PLAKAT -> 0.58f
        }
        val analScale = when (b.variety) {
            BettaVariety.HALFMOON -> 1.18f
            BettaVariety.CROWNTAIL -> 1.08f
            BettaVariety.DUMBO_VEIL -> 1.12f
            BettaVariety.PLAKAT -> 0.54f
        }

        // 1. 3D PLEATED BACKLIT SILK DORSAL & ANAL FINS (Drawn behind torso seam -> seamlessly tucked!)
        drawPleatedEdgeFin3D(
            canvas, b, isUpper = true, scale = dorsalScale, unitLen = unitLen, billow = billow,
            finBaseRgb = finBaseRgb, finMidRgb = finMidRgb, finTipRgb = finTipRgb,
            finShadeRgb = finShadeRgb, finHiRgb = finHiRgb, isBatterySaver = isBatterySaver
        )
        drawPleatedEdgeFin3D(
            canvas, b, isUpper = false, scale = analScale, unitLen = unitLen, billow = billow,
            finBaseRgb = finBaseRgb, finMidRgb = finMidRgb, finTipRgb = finTipRgb,
            finShadeRgb = finShadeRgb, finHiRgb = finHiRgb, isBatterySaver = isBatterySaver
        )

        // 2A. 3D PLEATED CAUDAL TAIL BEFORE TORSO when head is closer to viewer (zero pop at broadside!)
        val tailAvgZ = (b.nz[6] + b.nz[10]) * 0.5f
        val tailInFront = tailAvgZ < b.nz[1]
        if (!tailInFront) {
            drawPleatedCaudalTail3D(
                canvas, b, unitLen, billow, finBaseRgb, finMidRgb, finTipRgb, finShadeRgb, finHiRgb, isBatterySaver
            )
        }

        // 2B. FAR-SIDE 3D PECTORAL FIN (behind torso so body cleanly occludes its root!)
        val rightIsFar = rightZ[2] > 0f
        drawBettaPectoral3D(
            canvas, b, side = if (rightIsFar) 1f else -1f, unitLen = unitLen,
            finBaseRgb = finBaseRgb, finMidRgb = finMidRgb, finTipRgb = finTipRgb,
            finShadeRgb = finShadeRgb, spotCol = spotCol, isNear = false
        )

        // 3. TRUE 3D VOLUMETRIC ELLIPTICAL TORSO MESH
        // GPU-Native Fast Path: Static VBO + GPU vertex-shader spine skinning + hardware Z-buffer + inverted-hull ink!
        // (Zero per-frame CPU mesh math, zero CPU lighting, zero CPU Painter's sort, zero CPU silhouette loops!)
        val bodyChub = if (b.variety == BettaVariety.PLAKAT) 1.15f else 1.02f
        val widthRatioBase = if (b.variety == BettaVariety.PLAKAT) 0.68f else 0.58f
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            g3d.drawBettaTorsoGpu(
                batcher = gBatch,
                projX = projX, projY = projY, nz = b.nz, projS = projS,
                zScalePx = zScalePx, unitLen = unitLen, chub = bodyChub,
                widthRatio = widthRatioBase, flare = b.flare,
                isPlakat = (b.variety == BettaVariety.PLAKAT),
                outlinePx = (unitLen * 0.032f * projS[2]).coerceIn(1.1f, 2.2f),
                bodyCol = bodyCol, bodyHiCol = bodyHiCol, bodyDarkCol = bodyShadowCol,
                spotCol = spotCol, contourCol = contourCol
            )
        } else {
        // Software Canvas Fallback (Settings MinamoPreviewView)
        val lightX = 0.10f; val lightY = -0.90f; val lightZ = -0.42f

        for (r in 0 until bettaRings) {
            val j = (r - 1).coerceIn(0, 7)
            val s = projS[j]
            val cx: Float; val cy: Float; val cz: Float
            val hR: Float; val wR: Float; val fSlope: Float
            if (r == 0) {
                // Smooth rounded snout cap ahead of joint 0
                val noseExt = unitLen * 0.095f * s
                cx = projX[0] + tangX[0] * noseExt
                cy = projY[0] + tangY[0] * noseExt
                cz = b.nz[0] * zScalePx + tangZ[0] * noseExt
                hR = unitLen * 0.014f * bodyChub * s
                wR = hR * 0.90f
                fSlope = 0.85f
            } else {
                cx = projX[j]
                cy = projY[j]
                cz = b.nz[j] * zScalePx
                hR = unitLen * bodyRadii[j] * bodyChub * s
                val noseRound = if (j == 0) 1.18f else if (j == 1) 1.06f else 1.0f
                val gillFlare = if (j == 1 && b.flare > 0.22f) (1f + b.flare * 0.28f) else 1f
                wR = hR * widthRatioBase * noseRound * gillFlare
                fSlope = when (j) {
                    0 -> 0.48f
                    1 -> 0.22f
                    2 -> 0.04f
                    else -> -0.14f
                }
            }

            val rx = rightX[j]; val ry = rightY[j]; val rz = rightZ[j]
            val ux = upX[j]; val uy = upY[j]; val uz = upZ[j]
            val fx = tangX[j]; val fy = tangY[j]; val fz = tangZ[j]
            val baseIdx = r * bettaSectors

            for (k in 0 until bettaSectors) {
                val ca = bettaCos[k]
                val sa = bettaSin[k]
                val idx = baseIdx + k

                // Slight anatomical dorsal ridge fullness & ventral gill-beard expansion when flaring
                val flareDrop = if (r == 2 && sa < -0.35f && b.flare > 0.22f) (1f + b.flare * 0.34f) else 1f
                val dx = rx * (ca * wR) + ux * (sa * hR * flareDrop)
                val dy = ry * (ca * wR) + uy * (sa * hR * flareDrop)
                val dz = rz * (ca * wR) + uz * (sa * hR * flareDrop)
                bVertX[idx] = cx + dx
                bVertY[idx] = cy + dy
                bVertZ[idx] = cz + dz

                // Smooth analytic outward 3D surface normal
                var nx = rx * (ca * 1.45f) + ux * sa + fx * fSlope
                var ny = ry * (ca * 1.45f) + uy * sa + fy * fSlope
                var nz = rz * (ca * 1.45f) + uz * sa + fz * fSlope
                val nLen = sqrtSafe(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.001f)
                nx /= nLen; ny /= nLen; nz /= nLen
                bVertNz[idx] = nz

                // Overhead LED Lambertian + Specular Dorsal Rim + Fresnel Sheen!
                val ndl = nx * lightX + ny * lightY + nz * lightZ
                val rim = (1f - abs(nz)).coerceIn(0f, 1f)
                val dorsalSpec = (sa.coerceAtLeast(0f) * ndl.coerceAtLeast(0f)) * 0.45f
                val tone = (ndl * 0.78f + dorsalSpec + rim * rim * 0.22f - 0.08f).coerceIn(-0.92f, 1.0f)

                // Calico Koi patches wrapped natively onto 3D PLAKAT torso mesh + dark gill flare collar!
                val isKoiSpot = (b.variety == BettaVariety.PLAKAT) && (
                    ((r == 3 || r == 4) && (k in 1..4 || k == 0)) ||
                    ((r == 5 || r == 6) && (k in 6..8))
                )
                val isFlareBeard = (b.flare > 0.25f) && (r == 2) && (sa < -0.45f)
                val vBase = when {
                    isFlareBeard -> spotCol
                    isKoiSpot -> spotCol
                    else -> bodyCol
                }
                val vHi = when {
                    isFlareBeard -> spotHiCol
                    isKoiSpot -> spotHiCol
                    else -> bodyHiCol
                }
                val vDark = if (isKoiSpot || isFlareBeard) aqPal.contour else bodyShadowCol
                bVertCol[idx] = shadeBettaColor(vBase, vHi, vDark, tone, 255)
            }
        }

        // Backface cull & collect visible torso quads (8 ring-bands × 10 sectors = 80 max, ~42 visible!)
        var visCount = 0
        for (s in 0 until (bettaRings - 1)) {
            val r0 = s * bettaSectors
            val r1 = (s + 1) * bettaSectors
            val qRow = s * bettaSectors
            for (k in 0 until bettaSectors) {
                val kn = if (k + 1 == bettaSectors) 0 else k + 1
                val i0 = r0 + k
                val i1 = r1 + k
                val i2 = r1 + kn
                val i3 = r0 + kn
                val avgNz = (bVertNz[i0] + bVertNz[i1] + bVertNz[i2] + bVertNz[i3]) * 0.25f
                val qIdx = qRow + k
                bQuadFront[qIdx] = avgNz < 0.02f
                if (avgNz < 0.16f) {
                    bQuadVisIdx[visCount] = qIdx
                    bQuadVisZ[visCount] = (bVertZ[i0] + bVertZ[i1] + bVertZ[i2] + bVertZ[i3]) * 0.25f
                    visCount++
                }
            }
        }

        // Painter's Sort visible quads descending by Z (+Z farthest -> -Z nearest, zero allocations!)
        for (i in 1 until visCount) {
            val keyIdx = bQuadVisIdx[i]
            val keyZ = bQuadVisZ[i]
            var j = i - 1
            while (j >= 0 && bQuadVisZ[j] < keyZ) {
                bQuadVisIdx[j + 1] = bQuadVisIdx[j]
                bQuadVisZ[j + 1] = bQuadVisZ[j]
                j--
            }
            bQuadVisIdx[j + 1] = keyIdx
            bQuadVisZ[j + 1] = keyZ
        }

        // Draw 3D Gouraud-Shaded Torso Quads + Occlusion-Correct True 3D Silhouette Ink Edges!
        val silStrokeW = (unitLen * 0.036f * projS[2]).coerceIn(1.05f, 2.25f)
        for (v in 0 until visCount) {
            val qIdx = bQuadVisIdx[v]
            val s = qIdx / bettaSectors
            val k = qIdx - s * bettaSectors
            val kn = if (k + 1 == bettaSectors) 0 else k + 1
            val i0 = s * bettaSectors + k
            val i1 = (s + 1) * bettaSectors + k
            val i2 = (s + 1) * bettaSectors + kn
            val i3 = s * bettaSectors + kn

            canvas.drawQuadGrad(
                bVertX[i0], bVertY[i0], bVertCol[i0],
                bVertX[i1], bVertY[i1], bVertCol[i1],
                bVertX[i2], bVertY[i2], bVertCol[i2],
                bVertX[i3], bVertY[i3], bVertCol[i3]
            )

            // Draw crisp 3D silhouette ink ONLY along true front/back visibility boundaries (zero internal seams!)
            if (bQuadFront[qIdx]) {
                val kPrev = if (k == 0) bettaSectors - 1 else k - 1
                if (!bQuadFront[s * bettaSectors + kPrev]) {
                    canvas.drawLineColor(bVertX[i0], bVertY[i0], bVertX[i1], bVertY[i1], silStrokeW, contourCol)
                }
                if (!bQuadFront[s * bettaSectors + kn]) {
                    canvas.drawLineColor(bVertX[i3], bVertY[i3], bVertX[i2], bVertY[i2], silStrokeW, contourCol)
                }
                if (s > 0 && !bQuadFront[(s - 1) * bettaSectors + k]) {
                    canvas.drawLineColor(bVertX[i0], bVertY[i0], bVertX[i3], bVertY[i3], silStrokeW, contourCol)
                }
                if (s + 1 < bettaRings - 1 && !bQuadFront[(s + 1) * bettaSectors + k]) {
                    canvas.drawLineColor(bVertX[i1], bVertY[i1], bVertX[i2], bVertY[i2], silStrokeW, contourCol)
                }
            }
        }
        } // end software fallback

        // 4. PAIRED 3D CHEEK EYES (True left & right 3D eyes on rounded head — both appear smoothly head-on!)
        val headS = projS[1]
        val headHR = unitLen * bodyRadii[1] * bodyChub * headS
        val headWR = headHR * widthRatioBase * 1.06f
        val er = (unitLen * 0.048f * headS).coerceIn(1.65f, 4.35f)
        val irisCol = TimeOfDayPalette.lerpColor(bodyHiCol, 0xFFFFF0C8.toInt(), 0.48f) or (0xFF shl 24)
        for (sideIdx in 0..1) {
            val side = if (sideIdx == 0) -1f else 1f
            // Eye outward normal on cheek (lateral ±0.90, dorsal +0.32, forward +0.28)
            val enz = rightZ[1] * (side * 0.90f) + upZ[1] * 0.32f + tangZ[1] * 0.28f
            val eyeVis = ((0.10f - enz) / 0.26f).coerceIn(0f, 1f)
            if (eyeVis > 0.04f) {
                val ex = projX[1] + tangX[1] * (unitLen * 0.032f * headS) + rightX[1] * (side * headWR * 0.96f) + upX[1] * (headHR * 0.28f)
                val ey = projY[1] + tangY[1] * (unitLen * 0.032f * headS) + rightY[1] * (side * headWR * 0.96f) + upY[1] * (headHR * 0.28f)
                val irisA = (eyeVis * 225f).toInt().coerceIn(0, 225)
                val pupilA = (eyeVis * 255f).toInt().coerceIn(0, 255)
                val glintA = (eyeVis * 238f).toInt().coerceIn(0, 238)
                canvas.drawCircleColor(ex, ey, er * 1.18f, withAlpha(irisCol, irisA))
                canvas.drawCircleColor(ex, ey, er * 0.86f, withAlpha(0xFF0A0F14.toInt(), pupilA))
                canvas.drawCircleColor(ex + er * 0.26f, ey - er * 0.30f, er * 0.34f, withAlpha(0xFFFFFFFF.toInt(), glintA))
            }
        }

        // 5. PAIRED 3D VENTRAL PELVIC RIBBONS & NEAR-SIDE 3D PECTORAL / DUMBO BUTTERFLY WING
        val ventScale = if (b.variety == BettaVariety.PLAKAT) 0.58f else 1.02f
        val ventLag = sin(b.swimPhase * 0.88f - 1.3f) * (unitLen * 0.068f) * projS[3]
        val ventBaseCol = withAlpha(finMidRgb, 200)
        val ventTipCol = withAlpha(finTipRgb, 215)
        for (vSide in -1..1 step 2) {
            val sf = vSide.toFloat()
            val vRootX = projX[2] - upX[2] * unitLen * 0.12f * projS[2] + rightX[2] * (sf * unitLen * 0.025f * projS[2])
            val vRootY = projY[2] - upY[2] * unitLen * 0.12f * projS[2] + rightY[2] * (sf * unitLen * 0.025f * projS[2])
            val vMidX = projX[3] - upX[3] * unitLen * 0.28f * ventScale * projS[3] - tangX[3] * ventLag * 0.45f + rightX[3] * (sf * unitLen * 0.042f * projS[3] + ventLag * 0.32f)
            val vMidY = projY[3] - upY[3] * unitLen * 0.28f * ventScale * projS[3] - tangY[3] * ventLag * 0.45f + rightY[3] * (sf * unitLen * 0.042f * projS[3])
            val vTipX = projX[4] - upX[4] * unitLen * 0.38f * ventScale * projS[4] - tangX[4] * (unitLen * 0.06f + ventLag) + rightX[4] * (sf * unitLen * 0.050f * projS[4] + ventLag * 0.52f)
            val vTipY = projY[4] - upY[4] * unitLen * 0.38f * ventScale * projS[4] - tangY[4] * (unitLen * 0.06f + ventLag) + rightY[4] * (sf * unitLen * 0.050f * projS[4])
            val wBase = (unitLen * 0.042f * projS[2]).coerceIn(1.2f, 2.8f)
            canvas.drawLineColor(vRootX, vRootY, vMidX, vMidY, wBase, ventBaseCol)
            canvas.drawLineColor(vMidX, vMidY, vTipX, vTipY, wBase * 0.72f, ventTipCol)
        }

        drawBettaPectoral3D(
            canvas, b, side = if (rightIsFar) -1f else 1f, unitLen = unitLen,
            finBaseRgb = finBaseRgb, finMidRgb = finMidRgb, finTipRgb = finTipRgb,
            finShadeRgb = finShadeRgb, spotCol = spotCol, isNear = true
        )

        // 2C. 3D PLEATED CAUDAL TAIL OVER TORSO when swimming/turning away into the tank!
        if (tailInFront) {
            drawPleatedCaudalTail3D(
                canvas, b, unitLen, billow, finBaseRgb, finMidRgb, finTipRgb, finShadeRgb, finHiRgb, isBatterySaver
            )
        }
    }

    private fun drawBettaPectoral3D(
        canvas: MinamoCanvas,
        b: BettaFish,
        side: Float,
        unitLen: Float,
        finBaseRgb: Int,
        finMidRgb: Int,
        finTipRgb: Int,
        finShadeRgb: Int,
        spotCol: Int,
        isNear: Boolean
    ) {
        val s2 = projS[2]
        val shoulderH = unitLen * bodyRadii[2] * s2
        val shoulderW = shoulderH * (if (b.variety == BettaVariety.PLAKAT) 0.64f else 0.54f)
        val rootX = projX[2] + rightX[2] * (side * shoulderW * 0.85f) - upX[2] * (shoulderH * 0.16f)
        val rootY = projY[2] + rightY[2] * (side * shoulderW * 0.85f) - upY[2] * (shoulderH * 0.16f)

        // 3D flapping pectoral sweep: flares outward along R*side & sweeps backward along -F
        val phaseOff = if (side > 0f) 0f else 0.55f
        val flap = sin(b.pecPhase + phaseOff)
        val sweep = cos(b.pecPhase + phaseOff)
        val outScale = 0.52f + flap * 0.22f
        val backScale = 0.80f + sweep * 0.14f
        val dirX = rightX[2] * (side * outScale) - tangX[2] * backScale
        val dirY = rightY[2] * (side * outScale) - tangY[2] * backScale
        val ux = upX[2]; val uy = upY[2]

        val isDumbo = b.variety == BettaVariety.DUMBO_VEIL
        val earLen = unitLen * (if (isDumbo) 0.44f else 0.22f) * s2
        val earSpan = unitLen * (if (isDumbo) 0.28f else 0.13f) * s2
        val sectors = if (isDumbo) 4 else 2
        val nearAlphaMul = if (isNear) 1.0f else 0.78f

        val baseRgb = if (isDumbo) spotCol else finMidRgb
        val tipRgb = if (isDumbo) TimeOfDayPalette.lerpColor(spotCol, finTipRgb, 0.35f) else finTipRgb
        val rimRgb = if (isDumbo) finTipRgb else 0xFFFFFFFF.toInt()
        val baseA = ((if (isDumbo) 205 else 132) * nearAlphaMul).toInt()
        val tipA = ((if (isDumbo) 172 else 82) * nearAlphaMul).toInt()

        for (r in 0..sectors) {
            val f = 1f - (r.toFloat() / sectors.toFloat()) * 2f // +1 top -> -1 bottom
            val pleat = sin(b.pecPhase * 1.15f + phaseOff - r * 1.05f)
            val env = 1.0f - f * f * 0.24f
            val tipDist = earLen * env
            val spread = earSpan * f * (1.0f + pleat * 0.10f)
            val ruffle = pleat * earLen * (if (isDumbo) 0.08f else 0.04f)
            finTipX[r] = rootX + dirX * tipDist + ux * (spread + ruffle)
            finTipY[r] = rootY + dirY * tipDist + uy * (spread + ruffle)
            val tone = (f * 0.35f + pleat * 0.32f + (if (isNear) 0.12f else -0.22f)).coerceIn(-0.6f, 0.75f)
            finBaseC[r] = shadeBettaColor(baseRgb, 0xFFFFFFFF.toInt(), finShadeRgb, tone * 0.6f, baseA)
            finTipC[r] = shadeBettaColor(tipRgb, 0xFFFFFFFF.toInt(), finBaseRgb, tone, tipA)
        }

        for (r in 0 until sectors) {
            val rX0 = rootX + ux * (earSpan * 0.16f * (1f - (r.toFloat() / sectors) * 2f))
            val rY0 = rootY + uy * (earSpan * 0.16f * (1f - (r.toFloat() / sectors) * 2f))
            val rX1 = rootX + ux * (earSpan * 0.16f * (1f - ((r + 1).toFloat() / sectors) * 2f))
            val rY1 = rootY + uy * (earSpan * 0.16f * (1f - ((r + 1).toFloat() / sectors) * 2f))
            canvas.drawQuadGrad(
                rX0, rY0, finBaseC[r],
                finTipX[r], finTipY[r], finTipC[r],
                finTipX[r + 1], finTipY[r + 1], finTipC[r + 1],
                rX1, rY1, finBaseC[r + 1]
            )
            // Delicate ruffled silk outer edge
            canvas.drawLineColor(
                finTipX[r], finTipY[r], finTipX[r + 1], finTipY[r + 1],
                if (isDumbo) 1.15f else 0.78f,
                withAlpha(rimRgb, ((if (isDumbo) 175 else 115) * nearAlphaMul).toInt())
            )
        }
    }

    private fun drawPleatedEdgeFin3D(
        canvas: MinamoCanvas,
        b: BettaFish,
        isUpper: Boolean,
        scale: Float,
        unitLen: Float,
        billow: Float,
        finBaseRgb: Int,
        finMidRgb: Int,
        finTipRgb: Int,
        finShadeRgb: Int,
        finHiRgb: Int,
        isBatterySaver: Boolean
    ) {
        val sign = if (isUpper) 1f else -1f
        val startI = 2
        val endI = 7
        val count = endI - startI + 1 // 6 stations -> 5 pleated panels
        val phaseShift = if (isUpper) 0f else 1.55f
        val baseAlpha = if (aqPal.isAmoled) 212 else 218
        val midAlpha = if (aqPal.isAmoled) 186 else 192
        val tipAlpha = if (aqPal.isAmoled) 152 else 160
        val isCrown = b.variety == BettaVariety.CROWNTAIL

        for (idx in 0 until count) {
            val i = startI + idx
            val frac = idx / (count - 1f)
            val s = projS[i]
            val h = unitLen * (0.26f + sin(frac * PI.toFloat() * 0.88f) * 0.40f) * scale * billow * s
            val pleatArg = b.swimPhase * 0.90f - i * 1.08f + phaseShift
            val pleatSin = sin(pleatArg)
            val pleatCos = cos(pleatArg)
            val rip = pleatSin * (unitLen * 0.056f) * s
            val sweep = unitLen * 0.16f * frac * s

            // Rooted slightly inside body ridge for seamless attachment
            val bx = projX[i] + sign * upX[i] * (unitLen * 0.055f * s)
            val by = projY[i] + sign * upY[i] * (unitLen * 0.055f * s)
            val tx = projX[i] + sign * upX[i] * (h + rip * 0.24f) - tangX[i] * sweep + rightX[i] * (rip * 0.78f)
            val ty = projY[i] + sign * upY[i] * (h + rip * 0.24f) - tangY[i] * sweep + rightY[i] * (rip * 0.22f)
            val mx = bx + (tx - bx) * 0.52f + rightX[i] * (rip * 0.28f)
            val my = by + (ty - by) * 0.52f + rightY[i] * (rip * 0.10f)

            finBaseX[idx] = bx; finBaseY[idx] = by
            finMidX[idx] = mx; finMidY[idx] = my
            finTipX[idx] = tx; finTipY[idx] = ty

            // Overhead-lit 3D silk pleat tone: crests glow backlit, recessed folds deepen!
            val dorsalBias = if (isUpper) 0.22f else -0.14f
            val tone = (pleatCos * 0.44f + dorsalBias).coerceIn(-0.65f, 0.78f)
            finBaseC[idx] = shadeBettaColor(finBaseRgb, finMidRgb, finShadeRgb, tone * 0.55f - 0.10f, baseAlpha)
            finMidC[idx] = shadeBettaColor(finMidRgb, finHiRgb, finShadeRgb, tone, midAlpha)
            finTipC[idx] = shadeBettaColor(finTipRgb, finHiRgb, finBaseRgb, tone * 0.85f + 0.10f, tipAlpha)
        }

        val rimW = (unitLen * 0.028f * projS[4]).coerceIn(0.9f, 1.85f)
        val rayCol = withAlpha(finHiRgb, if (isCrown) 165 else 82)
        for (p in 0 until (count - 1)) {
            // Inner pleated silk band (rich jewel base -> backlit mid-chiffon)
            canvas.drawQuadGrad(
                finBaseX[p], finBaseY[p], finBaseC[p],
                finMidX[p], finMidY[p], finMidC[p],
                finMidX[p + 1], finMidY[p + 1], finMidC[p + 1],
                finBaseX[p + 1], finBaseY[p + 1], finBaseC[p + 1]
            )
            if (isCrown) {
                // Show-grade Lace Crowntail: concave crescent scallop dipped between extended glowing rays!
                val scX = (finMidX[p] + finMidX[p + 1]) * 0.5f + ((finTipX[p] + finTipX[p + 1]) * 0.5f - (finMidX[p] + finMidX[p + 1]) * 0.5f) * 0.18f
                val scY = (finMidY[p] + finMidY[p + 1]) * 0.5f + ((finTipY[p] + finTipY[p + 1]) * 0.5f - (finMidY[p] + finMidY[p + 1]) * 0.5f) * 0.18f
                val scC = TimeOfDayPalette.lerpColor(finMidC[p], finMidC[p + 1], 0.5f)
                val tipExt0X = finBaseX[p] + (finTipX[p] - finBaseX[p]) * 1.12f
                val tipExt0Y = finBaseY[p] + (finTipY[p] - finBaseY[p]) * 1.12f
                val tipExt1X = finBaseX[p + 1] + (finTipX[p + 1] - finBaseX[p + 1]) * 1.12f
                val tipExt1Y = finBaseY[p + 1] + (finTipY[p + 1] - finBaseY[p + 1]) * 1.12f
                canvas.drawQuadGrad(
                    finMidX[p], finMidY[p], finMidC[p],
                    tipExt0X, tipExt0Y, finTipC[p],
                    scX, scY, scC,
                    (finMidX[p] + finMidX[p + 1]) * 0.5f, (finMidY[p] + finMidY[p + 1]) * 0.5f, scC
                )
                canvas.drawQuadGrad(
                    (finMidX[p] + finMidX[p + 1]) * 0.5f, (finMidY[p] + finMidY[p + 1]) * 0.5f, scC,
                    scX, scY, scC,
                    tipExt1X, tipExt1Y, finTipC[p + 1],
                    finMidX[p + 1], finMidY[p + 1], finMidC[p + 1]
                )
                val laceRim = withAlpha(finTipRgb, 192)
                canvas.drawLineColor(tipExt0X, tipExt0Y, scX, scY, rimW, laceRim)
                canvas.drawLineColor(scX, scY, tipExt1X, tipExt1Y, rimW, laceRim)
                if (!isBatterySaver) {
                    canvas.drawLineColor(finBaseX[p], finBaseY[p], tipExt0X, tipExt0Y, rimW * 0.85f, rayCol)
                }
            } else {
                // Smooth pleated backlit outer silk chiffon band
                canvas.drawQuadGrad(
                    finMidX[p], finMidY[p], finMidC[p],
                    finTipX[p], finTipY[p], finTipC[p],
                    finTipX[p + 1], finTipY[p + 1], finTipC[p + 1],
                    finMidX[p + 1], finMidY[p + 1], finMidC[p + 1]
                )
                canvas.drawLineColor(finTipX[p], finTipY[p], finTipX[p + 1], finTipY[p + 1], rimW, withAlpha(finTipRgb, 185))
                if (!isBatterySaver && p > 0) {
                    canvas.drawLineColor(finBaseX[p], finBaseY[p], finTipX[p], finTipY[p], 0.82f, rayCol)
                }
            }
        }
        // Close leading & trailing fin edge accents
        canvas.drawLineColor(finBaseX[0], finBaseY[0], finTipX[0], finTipY[0], rimW * 0.9f, withAlpha(finTipRgb, 165))
        canvas.drawLineColor(finBaseX[count - 1], finBaseY[count - 1], finTipX[count - 1], finTipY[count - 1], rimW * 0.8f, withAlpha(finTipRgb, 150))
    }

    private fun drawPleatedCaudalTail3D(
        canvas: MinamoCanvas,
        b: BettaFish,
        unitLen: Float,
        billow: Float,
        finBaseRgb: Int,
        finMidRgb: Int,
        finTipRgb: Int,
        finShadeRgb: Int,
        finHiRgb: Int,
        isBatterySaver: Boolean
    ) {
        val tbX = projX[6]; val tbY = projY[6]; val tbS = projS[6]
        val zScalePx = tankW * 0.58f
        // True 3D tail direction vector (foreshortens smoothly -1 -> 0 -> +1 during 180° turns — ZERO snap!)
        val t3x = b.nx[11] - b.nx[6]
        val t3y = b.ny[11] - b.ny[6]
        val t3z = (b.nz[11] - b.nz[6]) * zScalePx
        val t3Len = sqrtSafe(t3x * t3x + t3y * t3y + t3z * t3z).coerceAtLeast(0.001f)
        val dirX = (t3x / t3Len) * 0.72f + (-tangX[6]) * 0.28f
        val dirY = (t3y / t3Len) * 0.72f + (-tangY[6]) * 0.28f
        val nuX = upX[6]; val nuY = upY[6]
        val rx6 = rightX[6]; val ry6 = rightY[6]

        val silkWave = sin(b.swimPhase * 0.92f - 2.35f) * unitLen * tbS
        val lagX = nuX * (silkWave * 0.042f) + rx6 * (silkWave * 0.145f)
        val lagY = nuY * (silkWave * 0.042f)

        val rays = when (b.variety) {
            BettaVariety.HALFMOON -> 9
            BettaVariety.CROWNTAIL -> 9
            BettaVariety.DUMBO_VEIL -> 7
            BettaVariety.PLAKAT -> 7
        }
        val ext = when (b.variety) {
            BettaVariety.HALFMOON -> unitLen * 0.52f * tbS
            BettaVariety.CROWNTAIL -> unitLen * 0.54f * tbS
            BettaVariety.DUMBO_VEIL -> unitLen * 0.64f * tbS
            BettaVariety.PLAKAT -> unitLen * 0.32f * tbS
        }
        val fanSpan = when (b.variety) {
            BettaVariety.HALFMOON -> unitLen * 0.60f * billow * tbS
            BettaVariety.CROWNTAIL -> unitLen * 0.56f * billow * tbS
            BettaVariety.DUMBO_VEIL -> unitLen * 0.36f * billow * tbS
            BettaVariety.PLAKAT -> unitLen * 0.31f * billow * tbS
        }
        val droopY = if (b.variety == BettaVariety.DUMBO_VEIL) unitLen * 0.17f * tbS else 0f
        val isCrown = b.variety == BettaVariety.CROWNTAIL
        val baseA = if (aqPal.isAmoled) 222 else 228
        val midA = if (aqPal.isAmoled) 194 else 200
        val tipA = if (aqPal.isAmoled) 158 else 166

        for (r in 0 until rays) {
            val f = 1f - (r / (rays - 1f)) * 2f // +1 dorsal -> -1 ventral
            val pleatArg = b.swimPhase * 0.94f - 2.05f - r * 0.92f
            val pleatSin = sin(pleatArg)
            val pleatCos = cos(pleatArg)

            // Variety-authentic radial silhouette arc
            val arcLen = when (b.variety) {
                BettaVariety.HALFMOON -> 1.06f - f * f * 0.14f
                BettaVariety.CROWNTAIL -> 1.08f - f * f * 0.18f
                BettaVariety.DUMBO_VEIL -> 1.10f - f * f * 0.36f
                BettaVariety.PLAKAT -> 1.04f - f * f * 0.24f
            }
            val spreadCurve = when (b.variety) {
                BettaVariety.HALFMOON -> f * (1.08f - abs(f) * 0.08f)
                BettaVariety.DUMBO_VEIL -> f * (0.95f - abs(f) * 0.15f)
                else -> f
            }
            val pleatDisp = pleatSin * (unitLen * 0.058f * tbS)
            val bx = tbX + nuX * (unitLen * 0.048f * tbS * f)
            val by = tbY + nuY * (unitLen * 0.048f * tbS * f)
            val tx = tbX + dirX * (ext * arcLen) + nuX * (fanSpan * spreadCurve + pleatDisp * 0.45f) + lagX * 0.85f + rx6 * (pleatDisp * 0.92f)
            val ty = tbY + dirY * (ext * arcLen) + nuY * (fanSpan * spreadCurve + pleatDisp * 0.45f) + droopY * (0.55f + (1f - f) * 0.35f) + lagY * 0.85f + ry6 * (pleatDisp * 0.22f)
            val mx = bx + (tx - bx) * 0.54f + nuX * (fanSpan * spreadCurve * 0.10f) + rx6 * (pleatDisp * 0.32f)
            val my = by + (ty - by) * 0.54f + nuY * (fanSpan * spreadCurve * 0.10f) + droopY * 0.25f

            finBaseX[r] = bx; finBaseY[r] = by
            finMidX[r] = mx; finMidY[r] = my
            finTipX[r] = tx; finTipY[r] = ty

            val tone = (pleatCos * 0.48f + f * 0.26f).coerceIn(-0.68f, 0.82f)
            finBaseC[r] = shadeBettaColor(finBaseRgb, finMidRgb, finShadeRgb, tone * 0.45f - 0.12f, baseA)
            finMidC[r] = shadeBettaColor(finMidRgb, finHiRgb, finShadeRgb, tone, midA)
            finTipC[r] = shadeBettaColor(finTipRgb, finHiRgb, finBaseRgb, tone * 0.82f + 0.14f, tipA)
        }

        val rimW = (unitLen * 0.034f * tbS).coerceIn(1.0f, 2.2f)
        val rayHiCol = withAlpha(finHiRgb, if (isCrown) 195 else 92)
        for (r in 0 until (rays - 1)) {
            // Inner radial pleated silk panel
            canvas.drawQuadGrad(
                finBaseX[r], finBaseY[r], finBaseC[r],
                finMidX[r], finMidY[r], finMidC[r],
                finMidX[r + 1], finMidY[r + 1], finMidC[r + 1],
                finBaseX[r + 1], finBaseY[r + 1], finBaseC[r + 1]
            )
            if (isCrown) {
                // Show-Grade Double-Ray Lace Crowntail scallops + extended glowing tips!
                val midM01X = (finMidX[r] + finMidX[r + 1]) * 0.5f
                val midM01Y = (finMidY[r] + finMidY[r + 1]) * 0.5f
                val scX = midM01X + ((finTipX[r] + finTipX[r + 1]) * 0.5f - midM01X) * 0.22f
                val scY = midM01Y + ((finTipY[r] + finTipY[r + 1]) * 0.5f - midM01Y) * 0.22f
                val scC = TimeOfDayPalette.lerpColor(finMidC[r], finMidC[r + 1], 0.5f)
                val ext0X = finBaseX[r] + (finTipX[r] - finBaseX[r]) * 1.14f
                val ext0Y = finBaseY[r] + (finTipY[r] - finBaseY[r]) * 1.14f
                val ext1X = finBaseX[r + 1] + (finTipX[r + 1] - finBaseX[r + 1]) * 1.14f
                val ext1Y = finBaseY[r + 1] + (finTipY[r + 1] - finBaseY[r + 1]) * 1.14f
                canvas.drawQuadGrad(
                    finMidX[r], finMidY[r], finMidC[r],
                    ext0X, ext0Y, finTipC[r],
                    scX, scY, scC,
                    midM01X, midM01Y, scC
                )
                canvas.drawQuadGrad(
                    midM01X, midM01Y, scC,
                    scX, scY, scC,
                    ext1X, ext1Y, finTipC[r + 1],
                    finMidX[r + 1], finMidY[r + 1], finMidC[r + 1]
                )
                val laceCol = withAlpha(finTipRgb, 200)
                canvas.drawLineColor(ext0X, ext0Y, scX, scY, rimW * 0.92f, laceCol)
                canvas.drawLineColor(scX, scY, ext1X, ext1Y, rimW * 0.92f, laceCol)
                if (!isBatterySaver) {
                    canvas.drawLineColor(finBaseX[r], finBaseY[r], ext0X, ext0Y, rimW * 0.85f, rayHiCol)
                }
            } else {
                // Outer backlit translucent chiffon veil panel
                canvas.drawQuadGrad(
                    finMidX[r], finMidY[r], finMidC[r],
                    finTipX[r], finTipY[r], finTipC[r],
                    finTipX[r + 1], finTipY[r + 1], finTipC[r + 1],
                    finMidX[r + 1], finMidY[r + 1], finMidC[r + 1]
                )
                canvas.drawLineColor(finTipX[r], finTipY[r], finTipX[r + 1], finTipY[r + 1], rimW, withAlpha(finTipRgb, 205))
                if (!isBatterySaver && r > 0) {
                    canvas.drawLineColor(finBaseX[r], finBaseY[r], finTipX[r], finTipY[r], 0.88f, rayHiCol)
                }
            }
        }
        // Leading dorsal & trailing ventral caudal silk edges
        val lastR = rays - 1
        val edgeA = withAlpha(finTipRgb, 190)
        canvas.drawLineColor(finBaseX[0], finBaseY[0], finTipX[0], finTipY[0], rimW * 0.92f, edgeA)
        canvas.drawLineColor(finBaseX[lastR], finBaseY[lastR], finTipX[lastR], finTipY[lastR], rimW * 0.92f, edgeA)
        if (isCrown && !isBatterySaver) {
            val extLX = finBaseX[lastR] + (finTipX[lastR] - finBaseX[lastR]) * 1.14f
            val extLY = finBaseY[lastR] + (finTipY[lastR] - finBaseY[lastR]) * 1.14f
            canvas.drawLineColor(finBaseX[lastR], finBaseY[lastR], extLX, extLY, rimW * 0.85f, rayHiCol)
        }
    }

    // =========================================================================
    // UNIQUE SOUTHEAST ASIAN BIOTOPE COMPANION FISH RENDERERS (True 360° 3D Volumetric!)
    // =========================================================================

    /**
     * Zero-allocation True 360° Volumetric 3D Small-Fish Engine (6 rings × 8 sectors, ~20 visible quads!):
     * Replaces all 2D mirror flips with continuous 3D yaw/pitch/turnCurve swimming, paired 3D cheek eyes,
     * Z-ordered 3D tails & paired 3D pectorals, and occlusion-correct 3D silhouette ink!
     *
     * mateKind:
     * 0 = HARLEQUIN_RASBORA, 1 = CARDINAL_TETRA, 2 = CELESTIAL_PEARL_DANIO, 3 = RUMMY_NOSE_TETRA,
     * 4 = HONEY_GOURAMI, 5 = GLASS_CATFISH, 6 = PANDA_CORYDORAS
     */
    private fun drawVolumetricTankMate3D(
        canvas: MinamoCanvas,
        cx: Float,
        cy: Float,
        sc: Float,
        fog: Float,
        sunBoost: Float,
        yaw: Float,
        pitch: Float,
        turnCurve: Float,
        phase: Float,
        mateKind: Int
    ) {
        // 1. Singularity-Free 3D Orthonormal Frame (F forward, U dorsal-up, R right-flank)
        val cp = cos(pitch)
        val fx = cos(yaw) * cp
        val fy = sin(pitch)
        val fz = sin(yaw) * cp

        val uxRaw = fy * fx
        val uyRaw = -(1f - fy * fy)
        val uzRaw = fy * fz
        val uLen = sqrtSafe(uxRaw * uxRaw + uyRaw * uyRaw + uzRaw * uzRaw).coerceAtLeast(0.001f)
        val ux = uxRaw / uLen; val uy = uyRaw / uLen; val uz = uzRaw / uLen

        var rx = fy * uz - fz * uy
        var ry = fz * ux - fx * uz
        var rz = fx * uy - fy * ux
        val rLen = sqrtSafe(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rLen; ry /= rLen; rz /= rLen

        // 2. Species Dimensions, 3D Cross-Section Profile & Palette
        val bodyLen = when (mateKind) {
            4 -> 22.8f * sc // Plump Honey Gourami
            5 -> 27.6f * sc // Sleek long Glass Catfish
            6 -> 23.8f * sc // Armored Panda Corydoras
            else -> 20.4f * sc // Rasbora / Tetra / Danio
        }
        val wagAmp = when (mateKind) {
            5 -> 0.14f
            4 -> 0.10f
            6 -> 0.12f
            else -> 0.15f
        }
        // Populate 6-ring height & width profiles (zero alloc!)
        when (mateKind) {
            4 -> { // Honey Gourami (deep plump oval, laterally compressed)
                mateRy[0] = 0.7f * sc; mateRy[1] = 4.6f * sc; mateRy[2] = 6.8f * sc; mateRy[3] = 6.2f * sc; mateRy[4] = 4.0f * sc; mateRy[5] = 1.9f * sc
                mateRx[0] = 0.6f * sc; mateRx[1] = 2.4f * sc; mateRx[2] = 3.2f * sc; mateRx[3] = 2.8f * sc; mateRx[4] = 1.7f * sc; mateRx[5] = 0.8f * sc
            }
            5 -> { // Glass Catfish (sleek blade-thin crystalline torso)
                mateRy[0] = 0.6f * sc; mateRy[1] = 3.4f * sc; mateRy[2] = 4.0f * sc; mateRy[3] = 3.2f * sc; mateRy[4] = 2.1f * sc; mateRy[5] = 1.0f * sc
                mateRx[0] = 0.5f * sc; mateRx[1] = 1.9f * sc; mateRx[2] = 1.7f * sc; mateRx[3] = 1.3f * sc; mateRx[4] = 0.9f * sc; mateRx[5] = 0.5f * sc
            }
            6 -> { // Panda Corydoras (broad rounded armored body + flat bottom)
                mateRy[0] = 0.9f * sc; mateRy[1] = 4.4f * sc; mateRy[2] = 6.2f * sc; mateRy[3] = 5.2f * sc; mateRy[4] = 3.2f * sc; mateRy[5] = 1.6f * sc
                mateRx[0] = 0.9f * sc; mateRx[1] = 3.6f * sc; mateRx[2] = 4.4f * sc; mateRx[3] = 3.4f * sc; mateRx[4] = 2.0f * sc; mateRx[5] = 1.0f * sc
            }
            else -> { // Harlequin Rasbora / Cardinal Tetra / Galaxy Danio / Rummy-Nose Tetra
                val tall = if (mateKind == 0 || mateKind == 2) 1.12f else 0.94f
                mateRy[0] = 0.6f * sc; mateRy[1] = 3.1f * sc * tall; mateRy[2] = 4.6f * sc * tall; mateRy[3] = 3.8f * sc * tall; mateRy[4] = 2.3f * sc * tall; mateRy[5] = 1.1f * sc
                mateRx[0] = 0.6f * sc; mateRx[1] = 2.1f * sc; mateRx[2] = 2.6f * sc; mateRx[3] = 2.1f * sc; mateRx[4] = 1.3f * sc; mateRx[5] = 0.6f * sc
            }
        }

        // 3. Curved 3D Spine Stations (0 = snout -> 5 = peduncle, 6 = tail fork tip)
        for (i in 0..6) {
            val u = if (i <= 5) (i / 5f) else 1.42f
            val along = (0.48f - u) * bodyLen
            val bend = (turnCurve * 0.25f * (u - 0.30f) * (u - 0.30f) + sin(phase - u * 3.1f) * wagAmp * u * u) * bodyLen
            mateSx[i] = cx + fx * along + rx * bend
            mateSy[i] = cy + fy * along + ry * bend
            mateSz[i] = fz * along + rz * bend
        }

        // Species Base Colors
        val primaryRgb: Int
        val hiRgb: Int
        val darkRgb: Int
        val accentRgb: Int
        val finBaseCol: Int
        val finTipCol: Int
        val bodyAlpha: Int
        when (mateKind) {
            1 -> { // CARDINAL_TETRA
                primaryRgb = TimeOfDayPalette.lerpColor(0xFF9AC4D0.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(primaryRgb, 0xFFE8FAFF.toInt(), 0.52f) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(0xFFEE2E3C.toInt(), aqPal.fogColor, fog * 0.72f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFF22EEFF.toInt(), aqPal.lampGlow, sunBoost * 0.5f), aqPal.fogColor, fog * 0.55f) or (0xFF shl 24)
                finBaseCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFDFF6FF.toInt(), aqPal.fogColor, fog), 152)
                finTipCol = withAlpha(finBaseCol, 92)
                bodyAlpha = 255
            }
            2 -> { // CELESTIAL_PEARL_DANIO
                primaryRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFF2E4968.toInt(), aqPal.lampGlow, sunBoost * 0.4f), aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(primaryRgb, 0xFF8AB8E6.toInt(), 0.48f) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(primaryRgb, aqPal.contour, 0.48f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFFEF5B44.toInt(), aqPal.fogColor, fog * 0.7f) or (0xFF shl 24)
                finBaseCol = withAlpha(accentRgb, 215)
                finTipCol = withAlpha(TimeOfDayPalette.lerpColor(accentRgb, 0xFFFFE6A0.toInt(), 0.42f), 175)
                bodyAlpha = 255
            }
            3 -> { // RUMMY_NOSE_TETRA
                primaryRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFFDCEAEF.toInt(), aqPal.lampGlow, sunBoost * 0.45f), aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(primaryRgb, 0xFFFFFFFF.toInt(), 0.55f) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(primaryRgb, aqPal.contour, 0.40f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFFEE2C34.toInt(), aqPal.fogColor, fog * 0.55f) or (0xFF shl 24)
                finBaseCol = TimeOfDayPalette.lerpColor(0xFFF6F9FC.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
                finTipCol = withAlpha(finBaseCol, 225)
                bodyAlpha = 228
            }
            4 -> { // HONEY_GOURAMI
                primaryRgb = TimeOfDayPalette.lerpColor(TimeOfDayPalette.lerpColor(0xFFF2AE3C.toInt(), aqPal.lampGlow, sunBoost), aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(0xFFFFE08A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(primaryRgb, aqPal.contour, 0.42f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFF7BE8E2.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                finBaseCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFFFC966.toInt(), aqPal.fogColor, fog), 198)
                finTipCol = withAlpha(accentRgb, 175)
                bodyAlpha = 255
            }
            5 -> { // GLASS_CATFISH
                primaryRgb = TimeOfDayPalette.lerpColor(0xFFC8EEFF.toInt(), aqPal.fogColor, fog * 0.4f) or (0xFF shl 24)
                hiRgb = 0xFFFFFFFF.toInt()
                darkRgb = TimeOfDayPalette.lerpColor(0xFF9ED4EE.toInt(), aqPal.fogColor, fog * 0.4f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFFE8FAFF.toInt(), aqPal.fogColor, fog * 0.3f) or (0xFF shl 24)
                finBaseCol = withAlpha(accentRgb, if (aqPal.isAmoled) 72 else 88)
                finTipCol = withAlpha(accentRgb, if (aqPal.isAmoled) 138 else 155)
                bodyAlpha = if (aqPal.isAmoled) 58 else 72
            }
            6 -> { // PANDA_CORYDORAS
                primaryRgb = TimeOfDayPalette.lerpColor(0xFFD8CCB4.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(primaryRgb, 0xFFFFF8E6.toInt(), 0.48f) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(primaryRgb, aqPal.contour, 0.38f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFF24201C.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                finBaseCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFE6DCC8.toInt(), aqPal.fogColor, fog), 185)
                finTipCol = withAlpha(finBaseCol, 128)
                bodyAlpha = 255
            }
            else -> { // HARLEQUIN_RASBORA
                val copperLit = TimeOfDayPalette.lerpColor(0xFFEA8A54.toInt(), aqPal.lampGlow, sunBoost)
                primaryRgb = TimeOfDayPalette.lerpColor(copperLit, aqPal.fogColor, fog) or (0xFF shl 24)
                hiRgb = TimeOfDayPalette.lerpColor(primaryRgb, 0xFFFFDDB8.toInt(), 0.48f) or (0xFF shl 24)
                darkRgb = TimeOfDayPalette.lerpColor(0xFFF6DEC8.toInt(), aqPal.contour, 0.30f) or (0xFF shl 24)
                accentRgb = TimeOfDayPalette.lerpColor(0xFF1D1D24.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
                finBaseCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFFFA86C.toInt(), aqPal.fogColor, fog), 192)
                finTipCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFFFD4A8.toInt(), aqPal.fogColor, fog), 125)
                bodyAlpha = 255
            }
        }
        val contourCol = withAlpha(aqPal.contour, if (mateKind == 5) 140 else 210)
        val tailInFront = mateSz[6] < mateSz[1]

        // 4A. 3D CAUDAL TAIL (drawn BEHIND torso when swimming toward/broadside to viewer!)
        if (!tailInFront) {
            drawMateCaudalTail3D(canvas, mateKind, sc, ux, uy, rx, ry, finBaseCol, finTipCol, contourCol, fog)
        }

        // 4B. FAR-SIDE 3D PECTORAL FIN (behind torso!)
        val rightIsFar = rz > 0f
        drawMatePectoral3D(canvas, mateKind, if (rightIsFar) 1f else -1f, sc, fx, fy, ux, uy, rx, ry, phase, finBaseCol, finTipCol, false)

        // 4C. 3D DORSAL & ANAL / VENTRAL RIBBON FINS (tucked smoothly into 3D spine!)
        drawMateMedianFins3D(canvas, mateKind, sc, fx, fy, ux, uy, rx, ry, phase, finBaseCol, finTipCol, accentRgb, contourCol)

        // 5. TRUE 3D VOLUMETRIC TORSO MESH
        // GPU-Native Fast Path: Static 8×10 GPU VBO + vertex-shader spine bend + hardware Z-buffer + inverted-hull ink!
        val isCory = (mateKind == 6)
        val isGlass = (mateKind == 5)
        val glassSilCol = withAlpha(accentRgb, if (aqPal.isAmoled) 168 else 185)
        val edgeInk = if (isGlass) glassSilCol else contourCol
        if (isGlass) {
            val pearlHead = withAlpha(TimeOfDayPalette.lerpColor(0xFFE6EDF2.toInt(), aqPal.fogColor, fog * 0.4f), 200)
            canvas.drawCircleColor(mateSx[1], mateSy[1], mateRy[1] * 0.78f, pearlHead)
            val boneCol = withAlpha(0xFFFFFFFF.toInt(), if (aqPal.isAmoled) 190 else 215)
            for (s in 1..4) {
                canvas.drawLineColor(mateSx[s], mateSy[s], mateSx[s + 1], mateSy[s + 1], 0.85f, boneCol)
                val rh = mateRy[s] * 0.72f
                canvas.drawLineColor(mateSx[s] + ux * rh, mateSy[s] + uy * rh, mateSx[s] - ux * rh, mateSy[s] - uy * rh, 0.55f, withAlpha(boneCol, 155))
            }
        }
        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            val hMul = when (mateKind) {
                4 -> 1.32f
                5 -> 0.64f
                6 -> 1.15f
                0, 2 -> 1.08f
                else -> 0.92f
            }
            val wMul = when (mateKind) {
                4 -> 1.08f
                5 -> 0.52f
                6 -> 1.48f
                else -> 0.98f
            }
            g3d.drawMateTorsoGpu(
                batcher = gBatch,
                cx = cx, cy = cy, bodyLen = bodyLen, heightMul = hMul, widthMul = wMul,
                fx = fx, fy = fy, fz = fz, ux = ux, uy = uy, uz = uz, rx = rx, ry = ry, rz = rz,
                turnCurve = turnCurve, swimPhase = phase, wagAmp = wagAmp,
                flatBelly = if (isCory) 0.56f else 1.0f,
                speciesId = mateKind, alpha = bodyAlpha * (1f / 255f),
                outlinePx = (0.78f * sc).coerceIn(0.68f, 1.45f),
                primaryCol = primaryRgb, hiCol = hiRgb, darkCol = darkRgb,
                accentCol = accentRgb, contourCol = edgeInk
            )
        } else {
        // Software Canvas Fallback
        val lightX = 0.10f; val lightY = -0.90f; val lightZ = -0.42f
        for (r in 0 until mateRings) {
            val sX = mateSx[r]; val sY = mateSy[r]; val sZ = mateSz[r]
            val hR = mateRy[r]; val wR = mateRx[r]
            val fSlope = when (r) { 0 -> 0.80f; 1 -> 0.34f; 2 -> 0.04f; else -> -0.18f }
            val baseIdx = r * mateSectors
            for (k in 0 until mateSectors) {
                val ca = mateCos[k]
                val sa = mateSin[k]
                val idx = baseIdx + k
                // Panda Corydoras: flat sand-skimming ventral underside + high arched armored back!
                val saShape = if (isCory && sa < 0f) sa * 0.56f else sa
                bVertX[idx] = sX + rx * (ca * wR) + ux * (saShape * hR)
                bVertY[idx] = sY + ry * (ca * wR) + uy * (saShape * hR)
                bVertZ[idx] = sZ + rz * (ca * wR) + uz * (saShape * hR)

                var nx = rx * (ca * 1.38f) + ux * sa + fx * fSlope
                var ny = ry * (ca * 1.38f) + uy * sa + fy * fSlope
                var nz = rz * (ca * 1.38f) + uz * sa + fz * fSlope
                val nLen = sqrtSafe(nx * nx + ny * ny + nz * nz).coerceAtLeast(0.001f)
                nx /= nLen; ny /= nLen; nz /= nLen
                bVertNz[idx] = nz

                val ndl = nx * lightX + ny * lightY + nz * lightZ
                val rim = (1f - abs(nz)).coerceIn(0f, 1f)
                val tone = (ndl * 0.78f + rim * rim * 0.24f - 0.06f).coerceIn(-0.88f, 1.0f)

                // Species-authentic 3D surface markings mapped directly around the 3D cross-section!
                bVertCol[idx] = when (mateKind) {
                    0 -> { // Harlequin Rasbora velvet-black rear triangular wedge on rings 3..5!
                        val inWedge = (r >= 3) && (k != 2 && k != 6)
                        if (inWedge) shadeBettaColor(accentRgb, 0xFF4A5266.toInt(), aqPal.contour, tone * 0.6f, 255)
                        else shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, 255)
                    }
                    1 -> { // Cardinal Tetra glowing electric-cyan lateral stripe + blazing ruby lower band!
                        if (r in 1..5 && (k == 0 || k == 1 || k == 3 || k == 4)) {
                            shadeBettaColor(accentRgb, 0xFFE6FFFF.toInt(), primaryRgb, (tone + 0.35f).coerceIn(-0.2f, 0.9f), 255)
                        } else if (k == 5 || k == 6 || k == 7) {
                            shadeBettaColor(darkRgb, 0xFFFF7A82.toInt(), aqPal.contour, tone * 0.75f, 255)
                        } else {
                            shadeBettaColor(primaryRgb, hiRgb, aqPal.contour, tone, 255)
                        }
                    }
                    2 -> { // Celestial Pearl Danio sapphire body + warm coral throat/belly blush!
                        if (r in 1..2 && (k == 5 || k == 6 || k == 7)) {
                            shadeBettaColor(accentRgb, 0xFFFFB296.toInt(), darkRgb, tone * 0.7f, 255)
                        } else {
                            shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, 255)
                        }
                    }
                    3 -> { // Rummy-Nose Tetra glowing ruby-crimson 3D head/snout mask!
                        if (r <= 1) shadeBettaColor(accentRgb, 0xFFFF8882.toInt(), aqPal.contour, tone * 0.7f, 255)
                        else shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, bodyAlpha)
                    }
                    4 -> { // Honey Gourami golden-apricot + turquoise dorsal crown sheen!
                        if (k == 2 && r in 1..4) shadeBettaColor(hiRgb, accentRgb, primaryRgb, 0.55f, 255)
                        else shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, 255)
                    }
                    5 -> { // Glass Catfish blown-glass rim Fresnel transparency (luminous glass edges, sheer core!)
                        val glassA = (bodyAlpha + (rim * rim * 88f).toInt()).coerceIn(28, 165)
                        shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone * 0.8f + rim * 0.35f, glassA)
                    }
                    6 -> { // Panda Corydoras velvet-black eye-band (r==1) & tail-peduncle blotch (r>=4)!
                        val isBand = (r == 1 && k != 6) || (r >= 4)
                        if (isBand) shadeBettaColor(accentRgb, 0xFF4C453E.toInt(), aqPal.contour, tone * 0.55f, 255)
                        else shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, 255)
                    }
                    else -> shadeBettaColor(primaryRgb, hiRgb, darkRgb, tone, bodyAlpha)
                }
            }
        }

        // Backface cull & Painter's sort visible quads (5 ring-bands × 8 sectors = 40 max, ~20 visible!)
        var visCount = 0
        for (s in 0 until (mateRings - 1)) {
            val r0 = s * mateSectors
            val r1 = (s + 1) * mateSectors
            val qRow = s * mateSectors
            for (k in 0 until mateSectors) {
                val kn = if (k + 1 == mateSectors) 0 else k + 1
                val i0 = r0 + k; val i1 = r1 + k; val i2 = r1 + kn; val i3 = r0 + kn
                val avgNz = (bVertNz[i0] + bVertNz[i1] + bVertNz[i2] + bVertNz[i3]) * 0.25f
                val qIdx = qRow + k
                bQuadFront[qIdx] = avgNz < 0.02f
                if (avgNz < 0.16f) {
                    bQuadVisIdx[visCount] = qIdx
                    bQuadVisZ[visCount] = (bVertZ[i0] + bVertZ[i1] + bVertZ[i2] + bVertZ[i3]) * 0.25f
                    visCount++
                }
            }
        }
        for (i in 1 until visCount) {
            val keyIdx = bQuadVisIdx[i]; val keyZ = bQuadVisZ[i]
            var j = i - 1
            while (j >= 0 && bQuadVisZ[j] < keyZ) {
                bQuadVisIdx[j + 1] = bQuadVisIdx[j]
                bQuadVisZ[j + 1] = bQuadVisZ[j]
                j--
            }
            bQuadVisIdx[j + 1] = keyIdx
            bQuadVisZ[j + 1] = keyZ
        }

        // Render sorted 3D Gouraud body quads + occlusion-correct 3D silhouette ink!
        val silW = (0.78f * sc).coerceIn(0.68f, 1.45f)
        for (v in 0 until visCount) {
            val qIdx = bQuadVisIdx[v]
            val s = qIdx / mateSectors
            val k = qIdx - s * mateSectors
            val kn = if (k + 1 == mateSectors) 0 else k + 1
            val i0 = s * mateSectors + k
            val i1 = (s + 1) * mateSectors + k
            val i2 = (s + 1) * mateSectors + kn
            val i3 = s * mateSectors + kn
            canvas.drawQuadGrad(
                bVertX[i0], bVertY[i0], bVertCol[i0],
                bVertX[i1], bVertY[i1], bVertCol[i1],
                bVertX[i2], bVertY[i2], bVertCol[i2],
                bVertX[i3], bVertY[i3], bVertCol[i3]
            )
            if (bQuadFront[qIdx]) {
                val kPrev = if (k == 0) mateSectors - 1 else k - 1
                if (!bQuadFront[s * mateSectors + kPrev]) canvas.drawLineColor(bVertX[i0], bVertY[i0], bVertX[i1], bVertY[i1], silW, edgeInk)
                if (!bQuadFront[s * mateSectors + kn]) canvas.drawLineColor(bVertX[i3], bVertY[i3], bVertX[i2], bVertY[i2], silW, edgeInk)
                if (s > 0 && !bQuadFront[(s - 1) * mateSectors + k]) canvas.drawLineColor(bVertX[i0], bVertY[i0], bVertX[i3], bVertY[i3], silW, edgeInk)
                if (s + 1 < mateRings - 1 && !bQuadFront[(s + 1) * mateSectors + k]) canvas.drawLineColor(bVertX[i1], bVertY[i1], bVertX[i2], bVertY[i2], silW, edgeInk)
            }
        }
        } // end software fallback

        // Species 3D Surface Embellishments (Cardinal neon night glow / Galaxy Danio 3D gold stars)
        if (mateKind == 1 && (aqPal.isNight || aqPal.isAmoled)) {
            canvas.drawLineColor(mateSx[1], mateSy[1], mateSx[5], mateSy[5], (4.2f * sc).coerceIn(2.4f, 6.8f), withAlpha(accentRgb, 62))
        } else if (mateKind == 2) {
            val pearlGold = TimeOfDayPalette.lerpColor(0xFFFFE6A0.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
            val starSide = if (rz <= 0f) 1f else -1f
            for (st in 2..4) {
                val starX = mateSx[st] + rx * (starSide * mateRx[st] * 0.88f) + ux * (mateRy[st] * (if (st == 3) -0.22f else 0.26f))
                val starY = mateSy[st] + ry * (starSide * mateRx[st] * 0.88f) + uy * (mateRy[st] * (if (st == 3) -0.22f else 0.26f))
                canvas.drawCircleColor(starX, starY, 0.80f * sc, pearlGold)
            }
        }

        // 6. PAIRED 3D CHEEK EYES (Smoothly fade in/out across 360° — BOTH eyes visible head-on!)
        val eyeR = (if (mateKind == 4) 1.75f else if (mateKind == 5) 1.30f else 1.48f) * sc
        val irisCol = when (mateKind) {
            1 -> accentRgb
            2 -> TimeOfDayPalette.lerpColor(0xFFFFE6A0.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
            3 -> 0xFFFFD8D0.toInt()
            4 -> hiRgb
            6 -> 0xFF3A342E.toInt()
            else -> 0xFFEAE2D4.toInt()
        }
        for (sideIdx in 0..1) {
            val side = if (sideIdx == 0) -1f else 1f
            val enz = rz * (side * 0.90f) + uz * 0.28f + fz * 0.30f
            val eyeVis = ((0.12f - enz) / 0.26f).coerceIn(0f, 1f)
            if (eyeVis > 0.05f) {
                val ex = mateSx[1] + fx * (0.9f * sc) + rx * (side * mateRx[1] * 0.98f) + ux * (mateRy[1] * 0.28f)
                val ey = mateSy[1] + fy * (0.9f * sc) + ry * (side * mateRx[1] * 0.98f) + uy * (mateRy[1] * 0.28f)
                val aIris = (eyeVis * 235f).toInt().coerceIn(0, 235)
                val aPup = (eyeVis * 255f).toInt().coerceIn(0, 255)
                val aGlint = (eyeVis * 235f).toInt().coerceIn(0, 235)
                if (!isGlass) canvas.drawCircleColor(ex, ey, eyeR, withAlpha(irisCol, aIris))
                canvas.drawCircleColor(ex, ey, eyeR * 0.64f, withAlpha(0xFF0A0F14.toInt(), aPup))
                canvas.drawCircleColor(ex + eyeR * 0.22f, ey - eyeR * 0.25f, eyeR * 0.28f, withAlpha(0xFFFFFFFF.toInt(), aGlint))
            }
        }

        // 7. NEAR-SIDE 3D PECTORAL FIN & SPECIES 3D WHISKERS / FEELERS / BARBELS!
        drawMatePectoral3D(canvas, mateKind, if (rightIsFar) -1f else 1f, sc, fx, fy, ux, uy, rx, ry, phase, finBaseCol, finTipCol, true)

        when (mateKind) {
            4 -> { // Honey Gourami iconic twin sweeping 3D tactile ventral feelers!
                val feelWave = sin(phase * 0.85f) * 2.4f * sc
                for (sSide in -1..1 step 2) {
                    val sf = sSide.toFloat()
                    val r0x = mateSx[2] - ux * (mateRy[2] * 0.82f) + rx * (sf * mateRx[2] * 0.32f)
                    val r0y = mateSy[2] - uy * (mateRy[2] * 0.82f) + ry * (sf * mateRx[2] * 0.32f)
                    val tipX = r0x + fx * (sf * 6.5f * sc) - ux * (9.2f * sc) + rx * (sf * 4.2f * sc + feelWave * 0.4f)
                    val tipY = r0y + fy * (sf * 6.5f * sc) - uy * (9.2f * sc) + feelWave * 0.6f
                    canvas.drawLineColor(r0x, r0y, tipX, tipY, 0.90f, hiRgb)
                }
            }
            5 -> { // Glass Catfish twin long sweeping forward 3D whiskers!
                val whiskWave = sin(phase * 0.72f) * 2.2f * sc
                for (sSide in -1..1 step 2) {
                    val sf = sSide.toFloat()
                    val w0x = mateSx[0] + rx * (sf * 0.8f * sc)
                    val w0y = mateSy[0] + ry * (sf * 0.8f * sc)
                    val w1x = w0x + fx * (10.5f * sc) + rx * (sf * 3.8f * sc) + ux * (sf * 1.4f * sc + whiskWave * 0.5f)
                    val w1y = w0y + fy * (10.5f * sc) + ry * (sf * 3.8f * sc) + uy * (sf * 1.4f * sc + whiskWave * 0.5f)
                    canvas.drawLineColor(w0x, w0y, w1x, w1y, 0.82f, glassSilCol)
                }
            }
            6 -> { // Panda Corydoras 3 pairs of twitching 3D sand-foraging barbels!
                val bWag = sin(phase * 1.1f) * 1.1f * sc
                for (sSide in -1..1 step 2) {
                    val sf = sSide.toFloat()
                    val b0x = mateSx[0] - ux * (0.8f * sc) + rx * (sf * 0.9f * sc)
                    val b0y = mateSy[0] - uy * (0.8f * sc) + ry * (sf * 0.9f * sc)
                    val b1x = b0x + fx * (4.4f * sc) - ux * (2.6f * sc) + rx * (sf * 2.6f * sc + bWag * 0.35f)
                    val b1y = b0y + fy * (4.4f * sc) - uy * (2.6f * sc) + ry * (sf * 2.6f * sc) + bWag * 0.25f
                    val b2x = b0x + fx * (3.1f * sc) - ux * (3.4f * sc) + rx * (sf * 3.4f * sc - bWag * 0.3f)
                    val b2y = b0y + fy * (3.1f * sc) - uy * (3.4f * sc) + ry * (sf * 3.4f * sc) - bWag * 0.2f
                    canvas.drawLineColor(b0x, b0y, b1x, b1y, 0.85f, contourCol)
                    canvas.drawLineColor(b0x, b0y, b2x, b2y, 0.78f, contourCol)
                }
            }
        }

        // 4D. 3D CAUDAL TAIL OVER TORSO when swimming away into the tank!
        if (tailInFront) {
            drawMateCaudalTail3D(canvas, mateKind, sc, ux, uy, rx, ry, finBaseCol, finTipCol, contourCol, fog)
        }
    }

    private fun drawMateCaudalTail3D(
        canvas: MinamoCanvas,
        mateKind: Int,
        sc: Float,
        ux: Float, uy: Float,
        rx: Float, ry: Float,
        finBaseCol: Int,
        finTipCol: Int,
        contourCol: Int,
        fog: Float
    ) {
        val bx = mateSx[5]; val by = mateSy[5]
        val tx = mateSx[6]; val ty = mateSy[6]
        val mx = bx + (tx - bx) * 0.56f
        val my = by + (ty - by) * 0.56f
        val span = when (mateKind) {
            4 -> 5.6f * sc
            5 -> 4.8f * sc
            6 -> 5.5f * sc
            else -> 4.8f * sc
        }
        if (mateKind == 4) {
            // Rounded backlit Honey Gourami caudal fan
            val topX = tx + ux * span; val topY = ty + uy * span
            val botX = tx - ux * span; val botY = ty - uy * span
            val tipMidX = tx + (tx - bx) * 0.16f; val tipMidY = ty + (ty - by) * 0.16f
            canvas.drawQuadGrad(bx + ux * sc, by + uy * sc, finBaseCol, topX, topY, finTipCol, tipMidX, tipMidY, finTipCol, bx, by, finBaseCol)
            canvas.drawQuadGrad(bx, by, finBaseCol, tipMidX, tipMidY, finTipCol, botX, botY, finTipCol, bx - ux * sc, by - uy * sc, finBaseCol)
            canvas.drawLineColor(topX, topY, tipMidX, tipMidY, 0.75f, contourCol)
            canvas.drawLineColor(tipMidX, tipMidY, botX, botY, 0.75f, contourCol)
        } else {
            // Forked 3D caudal tail (with zebra stripes for Rummy-Nose Tetra!)
            val topX = tx + ux * span; val topY = ty + uy * span
            val botX = tx - ux * span; val botY = ty - uy * span
            val notchX = mx + rx * (0.3f * sc); val notchY = my + ry * (0.3f * sc)
            canvas.drawQuadGrad(bx + ux * (0.7f * sc), by + uy * (0.7f * sc), finBaseCol, topX, topY, finTipCol, notchX, notchY, finBaseCol, bx, by, finBaseCol)
            canvas.drawQuadGrad(bx, by, finBaseCol, notchX, notchY, finBaseCol, botX, botY, finTipCol, bx - ux * (0.7f * sc), by - uy * (0.7f * sc), finBaseCol)
            if (mateKind == 3) {
                val tailInk = TimeOfDayPalette.lerpColor(0xFF151820.toInt(), aqPal.fogColor, fog * 0.5f) or (0xFF shl 24)
                val sw = (1.25f * sc).coerceIn(0.95f, 2.3f)
                canvas.drawLineColor(bx, by, notchX, notchY, sw, tailInk)
                canvas.drawLineColor(bx + (topX - bx) * 0.25f, by + (topY - by) * 0.25f, bx + (topX - bx) * 0.88f, by + (topY - by) * 0.88f, sw, tailInk)
                canvas.drawLineColor(bx + (botX - bx) * 0.25f, by + (botY - by) * 0.25f, bx + (botX - bx) * 0.88f, by + (botY - by) * 0.88f, sw, tailInk)
            } else {
                canvas.drawLineColor(bx, by, topX, topY, 0.70f, contourCol)
                canvas.drawLineColor(bx, by, botX, botY, 0.70f, contourCol)
            }
        }
    }

    private fun drawMateMedianFins3D(
        canvas: MinamoCanvas,
        mateKind: Int,
        sc: Float,
        fx: Float, fy: Float,
        ux: Float, uy: Float,
        rx: Float, ry: Float,
        phase: Float,
        finBaseCol: Int,
        finTipCol: Int,
        accentRgb: Int,
        contourCol: Int
    ) {
        if (mateKind == 5) {
            // Glass Catfish: Continuously Rippling 3D Translucent Underside Anal-Fin Ribbon!
            for (s in 1..4) {
                val w0 = sin(phase * 1.45f - s * 1.05f) * 1.5f * sc
                val w1 = sin(phase * 1.45f - (s + 1) * 1.05f) * 1.5f * sc
                val h0 = (5.4f - s * 0.65f) * sc
                val h1 = (5.4f - (s + 1) * 0.65f) * sc
                val b0x = mateSx[s] - ux * (mateRy[s] * 0.75f); val b0y = mateSy[s] - uy * (mateRy[s] * 0.75f)
                val b1x = mateSx[s + 1] - ux * (mateRy[s + 1] * 0.75f); val b1y = mateSy[s + 1] - uy * (mateRy[s + 1] * 0.75f)
                val t0x = mateSx[s] - ux * h0 + rx * w0; val t0y = mateSy[s] - uy * h0 + ry * w0
                val t1x = mateSx[s + 1] - ux * h1 + rx * w1; val t1y = mateSy[s + 1] - uy * h1 + ry * w1
                canvas.drawQuadGrad(b0x, b0y, finBaseCol, t0x, t0y, finTipCol, t1x, t1y, finTipCol, b1x, b1y, finBaseCol)
                canvas.drawLineColor(t0x, t0y, t1x, t1y, 0.72f, finTipCol)
            }
            return
        }

        // 3D Dorsal Fin rooted along spine stations 2 -> 4!
        val dBase0X = mateSx[2] + ux * (mateRy[2] * 0.75f); val dBase0Y = mateSy[2] + uy * (mateRy[2] * 0.75f)
        val dBase1X = mateSx[4] + ux * (mateRy[4] * 0.75f); val dBase1Y = mateSy[4] + uy * (mateRy[4] * 0.75f)
        val dH = when (mateKind) {
            6 -> 12.8f * sc // Tall bold Panda Cory dorsal sail!
            4 -> 11.4f * sc // Flowing Honey Gourami dorsal!
            else -> 8.6f * sc
        }
        val dTip0X = mateSx[2] + ux * dH - fx * (3.6f * sc)
        val dTip0Y = mateSy[2] + uy * dH - fy * (3.6f * sc)
        val dTip1X = mateSx[4] + ux * (dH * 0.62f) - fx * (2.6f * sc)
        val dTip1Y = mateSy[4] + uy * (dH * 0.62f) - fy * (2.6f * sc)
        val dBaseC = if (mateKind == 6) accentRgb else finBaseCol
        val dTipC = if (mateKind == 6) TimeOfDayPalette.lerpColor(accentRgb, 0xFF4C453E.toInt(), 0.25f) else finTipCol
        canvas.drawQuadGrad(dBase0X, dBase0Y, dBaseC, dTip0X, dTip0Y, dTipC, dTip1X, dTip1Y, dTipC, dBase1X, dBase1Y, dBaseC)
        canvas.drawLineColor(dBase0X, dBase0Y, dTip0X, dTip0Y, 0.75f, if (mateKind == 4) finTipCol else contourCol)
        canvas.drawLineColor(dTip0X, dTip0Y, dTip1X, dTip1Y, 0.75f, if (mateKind == 4) finTipCol else contourCol)

        // Honey Gourami flowing lower anal fin
        if (mateKind == 4) {
            val aBase0X = mateSx[2] - ux * (mateRy[2] * 0.75f); val aBase0Y = mateSy[2] - uy * (mateRy[2] * 0.75f)
            val aBase1X = mateSx[4] - ux * (mateRy[4] * 0.75f); val aBase1Y = mateSy[4] - uy * (mateRy[4] * 0.75f)
            val aTip0X = mateSx[2] - ux * (10.4f * sc) - fx * (3.2f * sc)
            val aTip0Y = mateSy[2] - uy * (10.4f * sc) - fy * (3.2f * sc)
            val aTip1X = mateSx[4] - ux * (7.2f * sc) - fx * (2.2f * sc)
            val aTip1Y = mateSy[4] - uy * (7.2f * sc) - fy * (2.2f * sc)
            canvas.drawQuadGrad(aBase0X, aBase0Y, finBaseCol, aTip0X, aTip0Y, finTipCol, aTip1X, aTip1Y, finTipCol, aBase1X, aBase1Y, finBaseCol)
        }
    }

    private fun drawMatePectoral3D(
        canvas: MinamoCanvas,
        mateKind: Int,
        side: Float,
        sc: Float,
        fx: Float, fy: Float,
        ux: Float, uy: Float,
        rx: Float, ry: Float,
        phase: Float,
        finBaseCol: Int,
        finTipCol: Int,
        isNear: Boolean
    ) {
        val rootX = mateSx[2] + rx * (side * mateRx[2] * 0.85f) - ux * (mateRy[2] * 0.25f)
        val rootY = mateSy[2] + ry * (side * mateRx[2] * 0.85f) - uy * (mateRy[2] * 0.25f)
        val flap = sin(phase * 1.25f + (if (side > 0f) 0f else 0.7f))
        val pLen = (if (mateKind == 6) 5.8f else if (mateKind == 4) 5.2f else 4.2f) * sc
        val pSpan = pLen * 0.48f
        val dirX = rx * (side * (0.62f + flap * 0.22f)) - fx * 0.74f
        val dirY = ry * (side * (0.62f + flap * 0.22f)) - fy * 0.74f
        val t0X = rootX + dirX * pLen + ux * pSpan
        val t0Y = rootY + dirY * pLen + uy * pSpan
        val t1X = rootX + dirX * (pLen * 0.88f) - ux * pSpan
        val t1Y = rootY + dirY * (pLen * 0.88f) - uy * pSpan
        val aMul = if (isNear) 0.85f else 0.60f
        val c0 = withAlpha(finBaseCol, ((finBaseCol ushr 24) * aMul).toInt())
        val c1 = withAlpha(finTipCol, ((finTipCol ushr 24) * aMul).toInt())
        canvas.drawQuadGrad(rootX, rootY, c0, t0X, t0Y, c1, t1X, t1Y, c1, rootX - ux * (pSpan * 0.35f), rootY - uy * (pSpan * 0.35f), c0)
    }

    private fun drawHarlequinRasbora(canvas: MinamoCanvas, r: HarlequinRasbora) {
        val sc = (tankW * 0.0022f).coerceIn(0.75f, 2.25f) * perspScale(r.z)
        val fog = depthFog(r.z)
        val sunBoost = if (isInLightShaft(r.x)) (if (aqPal.isNight) 0.14f else 0.28f) else 0f
        val kind = when (activeShoalSpecies) {
            ShoalSpecies.HARLEQUIN_RASBORA -> 0
            ShoalSpecies.CARDINAL_TETRA -> 1
            ShoalSpecies.CELESTIAL_PEARL_DANIO -> 2
            ShoalSpecies.RUMMY_NOSE_TETRA -> 3
        }
        drawVolumetricTankMate3D(
            canvas, r.x, r.y, sc, fog, sunBoost,
            yaw = r.yaw, pitch = r.pitch, turnCurve = r.turnCurve, phase = r.phase, mateKind = kind
        )
    }

    private fun drawGlassCatfish(canvas: MinamoCanvas, g: GlassCatfish) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val gx = tankX + g.normX * tankW
        val gy = waterY + g.normY * waterSpan
        val sc = (tankW * 0.0025f).coerceIn(0.85f, 2.5f) * perspScale(g.zDepth)
        val fog = depthFog(g.zDepth)
        val sunBoost = if (isInLightShaft(gx)) (if (aqPal.isNight) 0.14f else 0.25f) else 0f
        val kind = if (activePairSpecies == PairSpecies.HONEY_GOURAMI) 4 else 5
        drawVolumetricTankMate3D(
            canvas, gx, gy, sc, fog, sunBoost,
            yaw = g.yaw, pitch = g.pitch + sin(g.phase * 0.35f) * 0.035f, turnCurve = g.turnCurve, phase = g.phase, mateKind = kind
        )
    }

    /**
     * Banded Kuhli Loach (Pangio kuhlii):
     * 10-joint articulated Z-sorted 3D cylindrical undulating serpentine tube with per-joint perspective sizing,
     * sunlit golden-amber dorsal ridge, shaded cream belly, 7 wrapped 3D chocolate saddle bands & paired 3D eyes!
     */
    private fun drawKuhliLoach(canvas: MinamoCanvas) {
        val fog = depthFog(kuhli.zDepth)
        val goldCol = TimeOfDayPalette.lerpColor(0xFFE6AD5E.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val goldHi = TimeOfDayPalette.lerpColor(goldCol, 0xFFFFEBC0.toInt(), 0.48f) or (0xFF shl 24)
        val bellyShade = TimeOfDayPalette.lerpColor(goldCol, aqPal.contour, 0.36f) or (0xFF shl 24)
        val bandCol = TimeOfDayPalette.lerpColor(0xFF3E261A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val bandHi = TimeOfDayPalette.lerpColor(bandCol, 0xFF7A5238.toInt(), 0.38f) or (0xFF shl 24)
        val finCol = withAlpha(TimeOfDayPalette.lerpColor(0xFFF0C684.toInt(), aqPal.fogColor, fog), 178)
        val baseScale = (tankW * 0.0118f).coerceIn(3.6f, 9.6f)
        val zScalePx = tankW * 0.56f

        // Precompute smooth 3D cylindrical tube upper/lower edges with per-joint perspective sizing!
        for (i in 0 until KUHLI_N) {
            val pIdx = if (i == 0) 0 else i - 1
            val nIdx = if (i == KUHLI_N - 1) KUHLI_N - 1 else i + 1
            val dx = kuhli.kx[pIdx] - kuhli.kx[nIdx]
            val dy = kuhli.ky[pIdx] - kuhli.ky[nIdx]
            val dz = (kuhli.kz[pIdx] - kuhli.kz[nIdx]) * zScalePx
            val len3 = sqrtSafe(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
            val fx3 = dx / len3; val fy3 = dy / len3; val fz3 = dz / len3
            // Strictly dorsal-up 3D normal orthogonal to 3D tangent (zero flip during head-on turns!)
            val ux3 = fy3 * fx3
            val uy3 = -(1f - fy3 * fy3)
            val uz3 = fy3 * fz3
            val uLen = sqrtSafe(ux3 * ux3 + uy3 * uy3 + uz3 * uz3).coerceAtLeast(0.001f)
            val nx = ux3 / uLen; val ny = uy3 / uLen
            val taper = if (i == 0) 0.78f else (1.0f - (i.toFloat() / KUHLI_N.toFloat()) * 0.42f)
            val rad = baseScale * perspScale(kuhli.kz[i]) * 0.54f * taper
            finBaseX[i] = kuhli.kx[i] + nx * rad
            finBaseY[i] = kuhli.ky[i] + ny * rad
            finTipX[i] = kuhli.kx[i] - nx * rad
            finTipY[i] = kuhli.ky[i] - ny * rad
        }

        // Painter's Sort the 9 cylindrical segments back-to-front by 3D depth kz (so 180° coils overlap cleanly!)
        val segCount = KUHLI_N - 1
        for (i in 0 until segCount) {
            kuhliSegOrder[i] = i
            kuhliSegZ[i] = (kuhli.kz[i] + kuhli.kz[i + 1]) * 0.5f
        }
        for (i in 1 until segCount) {
            val kIdx = kuhliSegOrder[i]; val kZ = kuhliSegZ[kIdx]
            var j = i - 1
            while (j >= 0 && kuhliSegZ[kuhliSegOrder[j]] < kZ) {
                kuhliSegOrder[j + 1] = kuhliSegOrder[j]
                j--
            }
            kuhliSegOrder[j + 1] = kIdx
        }

        val tailThick = baseScale * perspScale(kuhli.kz[KUHLI_N - 1])
        val tailInFront = kuhli.kz[KUHLI_N - 1] < kuhli.kz[0]
        val tailDx = kuhli.kx[KUHLI_N - 1] - kuhli.kx[KUHLI_N - 2]
        val tailDy = kuhli.ky[KUHLI_N - 1] - kuhli.ky[KUHLI_N - 2]
        val tailLen = hypot(tailDx, tailDy).coerceAtLeast(0.01f)
        if (!tailInFront) {
            canvas.drawCircleColor(
                kuhli.kx[KUHLI_N - 1] + (tailDx / tailLen) * tailThick * 0.42f,
                kuhli.ky[KUHLI_N - 1] + (tailDy / tailLen) * tailThick * 0.42f,
                tailThick * 0.48f,
                finCol
            )
        }

        val outlineCol = withAlpha(aqPal.contour, 220)
        for (ord in 0 until segCount) {
            val i = kuhliSegOrder[ord]
            val mid0X = (finBaseX[i] + finTipX[i]) * 0.5f
            val mid0Y = (finBaseY[i] + finTipY[i]) * 0.5f
            val mid1X = (finBaseX[i + 1] + finTipX[i + 1]) * 0.5f
            val mid1Y = (finBaseY[i + 1] + finTipY[i + 1]) * 0.5f
            canvas.drawQuadGrad(
                finBaseX[i], finBaseY[i], goldHi,
                finBaseX[i + 1], finBaseY[i + 1], goldHi,
                mid1X, mid1Y, goldCol,
                mid0X, mid0Y, goldCol
            )
            canvas.drawQuadGrad(
                mid0X, mid0Y, goldCol,
                mid1X, mid1Y, goldCol,
                finTipX[i + 1], finTipY[i + 1], bellyShade,
                finTipX[i], finTipY[i], bellyShade
            )
            if (i in 1..7) {
                val b0T = 0.24f; val b1T = 0.76f
                val t0X = finBaseX[i] + (finBaseX[i + 1] - finBaseX[i]) * b0T
                val t0Y = finBaseY[i] + (finBaseY[i + 1] - finBaseY[i]) * b0T
                val t1X = finBaseX[i] + (finBaseX[i + 1] - finBaseX[i]) * b1T
                val t1Y = finBaseY[i] + (finBaseY[i + 1] - finBaseY[i]) * b1T
                val b0X = finBaseX[i] + (finTipX[i] - finBaseX[i]) * 0.78f + (finBaseX[i + 1] - finBaseX[i]) * b0T
                val b0Y = finBaseY[i] + (finTipY[i] - finBaseY[i]) * 0.78f + (finBaseY[i + 1] - finBaseY[i]) * b0T
                val b1X = finBaseX[i] + (finTipX[i] - finBaseX[i]) * 0.78f + (finBaseX[i + 1] - finBaseX[i]) * b1T
                val b1Y = finBaseY[i] + (finTipY[i] - finBaseY[i]) * 0.78f + (finBaseY[i + 1] - finBaseY[i]) * b1T
                canvas.drawQuadGrad(t0X, t0Y, bandHi, t1X, t1Y, bandHi, b1X, b1Y, bandCol, b0X, b0Y, bandCol)
            }
            canvas.drawLineColor(finBaseX[i], finBaseY[i], finBaseX[i + 1], finBaseY[i + 1], 1.0f, outlineCol)
            canvas.drawLineColor(finTipX[i], finTipY[i], finTipX[i + 1], finTipY[i + 1], 1.0f, outlineCol)

            // Draw rounded 3D head cap, paired 3D cheek eyes & barbels right on head segment (i == 0) for exact 3D occlusion!
            if (i == 0) {
                val headThick = baseScale * perspScale(kuhli.kz[0])
                val hDx = kuhli.kx[0] - kuhli.kx[1]
                val hDy = kuhli.ky[0] - kuhli.ky[1]
                val hDz = (kuhli.kz[0] - kuhli.kz[1]) * zScalePx
                val hLen3 = sqrtSafe(hDx * hDx + hDy * hDy + hDz * hDz).coerceAtLeast(0.01f)
                val fX = hDx / hLen3; val fY = hDy / hLen3; val fZ = hDz / hLen3
                val hx = kuhli.kx[0]; val hy = kuhli.ky[0]
                canvas.drawCircleColor(hx, hy, headThick * 0.42f, goldCol)
                val latX3 = -fZ
                canvas.drawLineColor(hx + fX * headThick * 0.35f, hy + fY * headThick * 0.35f, hx + fX * headThick * 0.92f + latX3 * headThick * 0.25f, hy + fY * headThick * 0.65f + headThick * 0.42f, 0.92f, goldCol)
                canvas.drawLineColor(hx + fX * headThick * 0.35f, hy + fY * headThick * 0.35f, hx + fX * headThick * 0.85f - latX3 * headThick * 0.25f, hy + fY * headThick * 0.72f + headThick * 0.48f, 0.92f, goldCol)
                val eyeR = (headThick * 0.17f).coerceIn(1.05f, 2.4f)
                // Paired 3D eyes on head (smoothly fade when facing away!)
                val eyeVis = ((0.45f - fZ) / 0.38f).coerceIn(0f, 1f)
                if (eyeVis > 0.05f) {
                    val spread = (-fZ).coerceIn(0f, 1f) * headThick * 0.22f
                    val aE = (eyeVis * 255f).toInt()
                    canvas.drawCircleColor(hx + fX * headThick * 0.10f + spread, hy - headThick * 0.15f, eyeR, withAlpha(0xFF100E0C.toInt(), aE))
                    canvas.drawCircleColor(hx + fX * headThick * 0.13f + spread, hy - headThick * 0.19f, eyeR * 0.36f, withAlpha(0xE6FFFFFF.toInt(), aE))
                    if (spread > headThick * 0.08f) {
                        canvas.drawCircleColor(hx + fX * headThick * 0.10f - spread, hy - headThick * 0.15f, eyeR * 0.92f, withAlpha(0xFF100E0C.toInt(), aE))
                    }
                }
            }
        }

        if (tailInFront) {
            canvas.drawCircleColor(
                kuhli.kx[KUHLI_N - 1] + (tailDx / tailLen) * tailThick * 0.42f,
                kuhli.ky[KUHLI_N - 1] + (tailDy / tailLen) * tailThick * 0.42f,
                tailThick * 0.48f,
                finCol
            )
        }
    }

    // =========================================================================
    // ANATOMICALLY DETAILED 3D CLEANERS & CRITTERS (FRONT GLASS / BACK GLASS / 3D DEPTH!)
    // =========================================================================

    private fun drawOtocinclus(canvas: MinamoCanvas, o: OtoCleaner) {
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

    private fun drawBristlenosePleco(canvas: MinamoCanvas) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val px: Float
        val py: Float
        if (pleco.plane == SurfacePlane.WOOD) {
            val rightAng = evalWoodMainAng(pleco.woodT) + PI.toFloat()
            val off = (tankW * 0.015f).coerceIn(6f, 18f)
            px = evalWoodMainX(pleco.woodT) + sin(rightAng) * off
            py = evalWoodMainY(pleco.woodT) - cos(rightAng) * off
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
                // TRUE 360° 3D VOLUMETRIC BRISTLENOSE PLECO ON SPIDERWOOD / TRANSIT (ZERO 2D FLIPS!)
                canvas.restore()
                drawCleanerStar3D(
                    canvas = canvas, px = px, py = py, sc = sc, fog = fog.coerceAtMost(0.55f),
                    yaw = pleco.yaw, pitch = pleco.pitch, turnCurve = pleco.turnCurve, phase = pleco.phase,
                    isHillstream = false
                )
                return
            }
        }
        canvas.restore()
    }

    /**
     * Reticulated Hillstream "Butterfly" Loach (Sewellia lineolata):
     * Miniature freshwater stingray with golden-ochre honeycomb/tiger reticulations!
     * Clings flat to front glass (ventral butterfly disc!), back glass (dorsal patterned disc), or driftwood!
     */
    private fun drawHillstreamButterflyLoach(canvas: MinamoCanvas, px: Float, py: Float, sc: Float, fog: Float) {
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
                // TRUE 360° 3D VOLUMETRIC HILLSTREAM BUTTERFLY LOACH ON SPIDERWOOD / TRANSIT (ZERO 2D FLIPS!)
                canvas.restore()
                drawCleanerStar3D(
                    canvas = canvas, px = px, py = py, sc = sc, fog = fog,
                    yaw = pleco.yaw, pitch = pleco.pitch, turnCurve = pleco.turnCurve, phase = pleco.phase,
                    isHillstream = true
                )
                return
            }
        }
        canvas.restore()
    }

    private fun drawCleanerWing3D(
        canvas: MinamoCanvas,
        side: Float, isNear: Boolean, isHillstream: Boolean, sc: Float,
        fx: Float, fy: Float, ux: Float, uy: Float, rx: Float, ry: Float,
        phase: Float, primaryCol: Int, hiCol: Int, darkCol: Int, contourCol: Int
    ) {
        val wingSpan = (if (isHillstream) 12.5f else 9.2f) * sc
        val wingLen = (if (isHillstream) 11.0f else 8.5f) * sc
        val ripple = sin(phase * 1.4f + (if (side > 0f) 0f else 0.8f)) * 1.2f * sc
        val r0x = mateSx[1] + rx * (side * 3.5f * sc) - ux * (1.2f * sc)
        val r0y = mateSy[1] + ry * (side * 3.5f * sc) - uy * (1.2f * sc)
        val r1x = mateSx[3] + rx * (side * 3.0f * sc) - ux * (1.2f * sc)
        val r1y = mateSy[3] + ry * (side * 3.0f * sc) - uy * (1.2f * sc)
        val t0x = r0x + rx * (side * wingSpan) - fx * (wingLen * 0.25f) - ux * (1.5f * sc - ripple)
        val t0y = r0y + ry * (side * wingSpan) - fy * (wingLen * 0.25f) - uy * (1.5f * sc - ripple)
        val t1x = r1x + rx * (side * wingSpan * 0.82f) - fx * (wingLen * 0.55f) - ux * (1.8f * sc + ripple)
        val t1y = r1y + ry * (side * wingSpan * 0.82f) - fy * (wingLen * 0.55f) - uy * (1.8f * sc + ripple)
        val cEdge = if (isNear) hiCol else darkCol
        canvas.drawQuadGrad(r0x, r0y, primaryCol, t0x, t0y, cEdge, t1x, t1y, cEdge, r1x, r1y, darkCol)
        canvas.drawLineColor(r0x, r0y, t0x, t0y, 0.85f, contourCol)
        canvas.drawLineColor(t0x, t0y, t1x, t1y, 0.85f, contourCol)
    }

    private fun drawCleanerTail3D(
        canvas: MinamoCanvas,
        sc: Float, ux: Float, uy: Float, tailSpan: Float,
        primaryCol: Int, hiCol: Int, darkCol: Int, contourCol: Int
    ) {
        val bx = mateSx[5]; val by = mateSy[5]
        val tx = mateSx[6]; val ty = mateSy[6]
        val mx = bx + (tx - bx) * 0.72f; val my = by + (ty - by) * 0.72f
        val topX = tx + ux * tailSpan; val topY = ty + uy * tailSpan
        val botX = tx - ux * tailSpan; val botY = ty - uy * tailSpan
        canvas.drawQuadGrad(bx + ux * sc, by + uy * sc, primaryCol, topX, topY, hiCol, mx, my, darkCol, bx, by, primaryCol)
        canvas.drawQuadGrad(bx, by, primaryCol, mx, my, darkCol, botX, botY, darkCol, bx - ux * sc, by - uy * sc, primaryCol)
        canvas.drawLineColor(bx, by, topX, topY, 0.9f, contourCol)
        canvas.drawLineColor(bx, by, botX, botY, 0.9f, contourCol)
    }

    /**
     * True 360° 3D Volumetric Bristlenose Pleco & Hillstream Butterfly Loach Renderer (WOOD & TRANSIT):
     * Uses our GPU-native static 3D mesh + hardware depth + inverted-hull silhouette + paired 3D splayed
     * pectoral wings, tall ribbed 3D dorsal sail, 3D crescent tail, paired 3D eyes, and 3D snout bristles!
     * ZERO `canvas.scale(-1, 1)` 2D flips & ZERO per-frame allocations!
     */
    private fun drawCleanerStar3D(
        canvas: MinamoCanvas,
        px: Float, py: Float, sc: Float, fog: Float,
        yaw: Float, pitch: Float, turnCurve: Float, phase: Float,
        isHillstream: Boolean
    ) {
        val cp = cos(pitch)
        val fx = cos(yaw) * cp
        val fy = sin(pitch)
        val fz = sin(yaw) * cp

        val uxRaw = fy * fx
        val uyRaw = -(1f - fy * fy)
        val uzRaw = fy * fz
        val uLen = sqrtSafe(uxRaw * uxRaw + uyRaw * uyRaw + uzRaw * uzRaw).coerceAtLeast(0.001f)
        val ux = uxRaw / uLen; val uy = uyRaw / uLen; val uz = uzRaw / uLen

        var rx = fy * uz - fz * uy
        var ry = fz * ux - fx * uz
        var rz = fx * uy - fy * ux
        val rLen = sqrtSafe(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val bodyLen = (if (isHillstream) 29.0f else 33.5f) * sc
        val wagAmp = if (isHillstream) 0.08f else 0.10f
        for (i in 0..6) {
            val u = if (i <= 5) (i / 5f) else 1.36f
            val along = (0.48f - u) * bodyLen
            val bend = (turnCurve * 0.24f * (u - 0.30f) * (u - 0.30f) + sin(phase - u * 2.8f) * wagAmp * u * u) * bodyLen
            mateSx[i] = px + fx * along + rx * bend
            mateSy[i] = py + fy * along + ry * bend
            mateSz[i] = fz * along + rz * bend
        }

        val primaryCol = if (isHillstream) {
            TimeOfDayPalette.lerpColor(0xFFD8AE5A.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        } else {
            TimeOfDayPalette.lerpColor(0xFF4F463C.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        }
        val hiCol = if (isHillstream) {
            TimeOfDayPalette.lerpColor(0xFFF6DC96.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        } else {
            TimeOfDayPalette.lerpColor(0xFF8C7D68.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        }
        val darkCol = if (isHillstream) {
            TimeOfDayPalette.lerpColor(0xFF42301C.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        } else {
            TimeOfDayPalette.lerpColor(0xFF28221C.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        }
        val bellyCol = if (isHillstream) {
            TimeOfDayPalette.lerpColor(0xFFF2E8D2.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        } else {
            TimeOfDayPalette.lerpColor(0xFFD2C4A8.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        }
        val spotCol = TimeOfDayPalette.lerpColor(0xFFC8B894.toInt(), aqPal.fogColor, fog) or (0xFF shl 24)
        val contourCol = withAlpha(aqPal.contour, 220)
        val tailInFront = mateSz[6] < mateSz[1]
        val rightIsFar = rz > 0f
        val tailSpan = (if (isHillstream) 4.8f else 6.2f) * sc

        if (!tailInFront) drawCleanerTail3D(canvas, sc, ux, uy, tailSpan, primaryCol, hiCol, darkCol, contourCol)
        drawCleanerWing3D(canvas, if (rightIsFar) 1f else -1f, false, isHillstream, sc, fx, fy, ux, uy, rx, ry, phase, primaryCol, hiCol, darkCol, contourCol)

        if (!isHillstream) {
            val d0x = mateSx[2] + ux * (3.2f * sc); val d0y = mateSy[2] + uy * (3.2f * sc)
            val d1x = mateSx[4] + ux * (2.2f * sc); val d1y = mateSy[4] + uy * (2.2f * sc)
            val dt0x = mateSx[2] + ux * (13.8f * sc) - fx * (5.2f * sc)
            val dt0y = mateSy[2] + uy * (13.8f * sc) - fy * (5.2f * sc)
            val dt1x = mateSx[4] + ux * (9.5f * sc) - fx * (4.0f * sc)
            val dt1y = mateSy[4] + uy * (9.5f * sc) - fy * (4.0f * sc)
            canvas.drawQuadGrad(d0x, d0y, primaryCol, dt0x, dt0y, hiCol, dt1x, dt1y, darkCol, d1x, d1y, primaryCol)
            canvas.drawLineColor(d0x, d0y, dt0x, dt0y, 0.95f, contourCol)
            canvas.drawLineColor(dt0x, dt0y, dt1x, dt1y, 0.95f, contourCol)
            canvas.drawLineColor(d0x + (d1x - d0x) * 0.45f, d0y + (d1y - d0y) * 0.45f, dt0x + (dt1x - dt0x) * 0.45f, dt0y + (dt1y - dt0y) * 0.45f, 0.78f, withAlpha(spotCol, 155))
        }

        val g3d = canvas.gles3d
        val gBatch = canvas.glesBatcher
        if (g3d != null && gBatch != null && g3d.isReady) {
            g3d.drawMateTorsoGpu(
                batcher = gBatch,
                cx = px, cy = py, bodyLen = bodyLen,
                heightMul = if (isHillstream) 0.56f else 0.78f,
                widthMul = if (isHillstream) 2.15f else 1.62f,
                fx = fx, fy = fy, fz = fz, ux = ux, uy = uy, uz = uz, rx = rx, ry = ry, rz = rz,
                turnCurve = turnCurve, swimPhase = phase, wagAmp = wagAmp,
                flatBelly = if (isHillstream) 0.24f else 0.34f,
                speciesId = 7, alpha = 1.0f, outlinePx = (1.05f * sc).coerceIn(0.85f, 1.8f),
                primaryCol = primaryCol, hiCol = hiCol, darkCol = darkCol,
                accentCol = bellyCol, contourCol = contourCol
            )
        } else {
            fillPaint.color = primaryCol
            canvas.drawOval(px - bodyLen * 0.42f, py - 5.5f * sc, px + bodyLen * 0.42f, py + 4.5f * sc, fillPaint)
        }

        val visSide = if (rz <= 0f) 1f else -1f
        val markCol = if (isHillstream) withAlpha(darkCol, 195) else withAlpha(spotCol, 195)
        for (st in 1..4) {
            val mx = mateSx[st] + rx * (visSide * (if (isHillstream) 3.8f else 2.8f) * sc) + ux * (1.8f * sc)
            val my = mateSy[st] + ry * (visSide * (if (isHillstream) 3.8f else 2.8f) * sc) + uy * (1.8f * sc)
            canvas.drawCircleColor(mx, my, (if (isHillstream) 1.35f else 1.1f) * sc, markCol)
        }
        val eyeR = 1.35f * sc
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            val enz = rz * (side * 0.72f) + uz * 0.55f + fz * 0.30f
            val eyeVis = ((0.16f - enz) / 0.28f).coerceIn(0f, 1f)
            if (eyeVis > 0.05f) {
                val ex = mateSx[1] + rx * (side * (if (isHillstream) 4.2f else 3.8f) * sc) + ux * (2.6f * sc)
                val ey = mateSy[1] + ry * (side * (if (isHillstream) 4.2f else 3.8f) * sc) + uy * (2.6f * sc)
                val aE = (eyeVis * 255f).toInt()
                canvas.drawCircleColor(ex, ey, eyeR, withAlpha(0xFF100E0C.toInt(), aE))
                canvas.drawCircleColor(ex + eyeR * 0.25f, ey - eyeR * 0.25f, eyeR * 0.34f, withAlpha(0xE6FFFFFF.toInt(), aE))
            }
        }
        if (!isHillstream) {
            for (b in -2..2) {
                val bf = b * 0.5f
                val b0x = mateSx[0] + rx * (bf * 2.2f * sc)
                val b0y = mateSy[0] + ry * (bf * 2.2f * sc)
                val b1x = b0x + fx * (4.6f * sc) + rx * (bf * 3.2f * sc) + ux * ((1.2f - abs(bf)) * 2.4f * sc)
                val b1y = b0y + fy * (4.6f * sc) + ry * (bf * 3.2f * sc) + uy * ((1.2f - abs(bf)) * 2.4f * sc)
                canvas.drawLineColor(b0x, b0y, b1x, b1y, 1.0f, spotCol)
            }
        }

        drawCleanerWing3D(canvas, if (rightIsFar) -1f else 1f, true, isHillstream, sc, fx, fy, ux, uy, rx, ry, phase, primaryCol, hiCol, darkCol, contourCol)
        if (tailInFront) drawCleanerTail3D(canvas, sc, ux, uy, tailSpan, primaryCol, hiCol, darkCol, contourCol)
    }

    private fun drawCorydoras(canvas: MinamoCanvas, c: CoryCatfish) {
        val waterSpan = (sandY - waterY).coerceAtLeast(60f)
        val cx = tankX + c.normX * tankW
        val cy = if (c.dashPhase > 0f) {
            waterY + c.normY * waterSpan
        } else {
            sandFloorYAtZ(c.zDepth) - tankH * 0.012f
        }
        val sc = (tankW * 0.0025f).coerceIn(0.85f, 2.6f) * perspScale(c.zDepth)
        val fog = depthFog(c.zDepth)
        val sunBoost = if (isInLightShaft(cx)) (if (aqPal.isNight) 0.10f else 0.22f) else 0f
        drawVolumetricTankMate3D(
            canvas, cx, cy, sc, fog, sunBoost,
            yaw = c.yaw, pitch = c.pitch, turnCurve = c.turnCurve, phase = c.phase, mateKind = 6
        )
    }

    private fun drawShrimpLegs3D(
        canvas: MinamoCanvas,
        side: Float, isNear: Boolean, sc: Float, phase: Float, legWigAmp: Float,
        fx: Float, fy: Float, ux: Float, uy: Float, rx: Float, ry: Float,
        rubyHi: Int, rubyShade: Int
    ) {
        val lCol = withAlpha(if (isNear) rubyHi else rubyShade, if (isNear) 225 else 165)
        for (l in 1..3) {
            val wig = sin(phase * 2.2f + l * 1.4f + (if (side > 0f) 0f else 1.5f)) * legWigAmp
            val rX = mateSx[l] + rx * (side * 1.6f * sc) - ux * (1.2f * sc)
            val rY = mateSy[l] + ry * (side * 1.6f * sc) - uy * (1.2f * sc)
            val kX = rX + rx * (side * 1.8f * sc) + fx * (0.9f * sc) - ux * (2.0f * sc)
            val kY = rY + ry * (side * 1.8f * sc) + fy * (0.9f * sc) - uy * (2.0f * sc)
            val fX = kX + fx * (0.6f * sc + wig * 0.7f) - ux * (2.2f * sc - abs(wig) * 0.35f)
            val fY = kY + fy * (0.6f * sc + wig * 0.7f) - uy * (2.2f * sc - abs(wig) * 0.35f)
            canvas.drawLineColor(rX, rY, kX, kY, 0.75f * sc, lCol)
            canvas.drawLineColor(kX, kY, fX, fY, 0.68f * sc, lCol)
        }
    }

    private fun drawShrimpTail3D(
        canvas: MinamoCanvas, sc: Float,
        fx: Float, fy: Float, ux: Float, uy: Float, rx: Float, ry: Float,
        rubyCol: Int, rubyHi: Int, rubyShade: Int, contourCol: Int
    ) {
        val bx = mateSx[4]; val by = mateSy[4]
        val tx = mateSx[5] - fx * (3.4f * sc) - ux * (1.8f * sc)
        val ty = mateSy[5] - fy * (3.4f * sc) - uy * (1.8f * sc)
        val sp = 2.4f * sc
        canvas.drawQuadGrad(bx, by, rubyCol, tx + rx * sp, ty + ry * sp, rubyHi, tx - rx * sp, ty - ry * sp, rubyHi, bx - ux * (1.4f * sc), by - uy * (1.4f * sc), rubyShade)
        canvas.drawLineColor(bx, by, tx + rx * sp, ty + ry * sp, 0.72f, contourCol)
        canvas.drawLineColor(bx, by, tx - rx * sp, ty - ry * sp, 0.72f, contourCol)
    }

    /**
     * True 360° 3D Articulated Cherry / Blue Dream / Crystal Red Bee Shrimp Renderer:
     * ZERO `canvas.scale(s.dir, 1f)` 2D flips, ZERO `MinamoPath` Bezier curves, ZERO per-frame allocations!
     */
    private fun drawCherryShrimp(canvas: MinamoCanvas, s: CherryShrimp) {
        val sx: Float
        val sy: Float
        if (s.hopProgress > 0f) {
            val u = s.hopProgress.coerceIn(0f, 1f)
            sx = s.hopStartX + (s.hopEndX - s.hopStartX) * u
            sy = s.hopStartY + (s.hopEndY - s.hopStartY) * u - sin(u * PI.toFloat()) * (tankH * 0.052f)
        } else {
            sx = evalShrimpHomeX(s.homeKind, s.t) + s.grazeOffX
            sy = evalShrimpHomeY(s.homeKind, s.t)
        }

        val sc = (tankW * 0.0024f).coerceIn(0.84f, 2.5f) * perspScale(s.zDepth)
        val fog = depthFog(s.zDepth)
        val baseHex = when (activeShrimpMorph) {
            ShrimpMorph.RED_CHERRY -> 0xFFE83E2E.toInt()
            ShrimpMorph.BLUE_DREAM -> 0xFF1E64D8.toInt()
            ShrimpMorph.CRYSTAL_RED_BEE -> 0xFFF7F2EC.toInt()
        }
        val hiHex = when (activeShrimpMorph) {
            ShrimpMorph.RED_CHERRY -> 0xFFFF9880.toInt()
            ShrimpMorph.BLUE_DREAM -> 0xFF72C6FF.toInt()
            ShrimpMorph.CRYSTAL_RED_BEE -> 0xFFE6322A.toInt()
        }
        val rubyCol = withAlpha(TimeOfDayPalette.lerpColor(baseHex, aqPal.fogColor, fog), 238)
        val rubyHi = withAlpha(TimeOfDayPalette.lerpColor(hiHex, aqPal.fogColor, fog), 232)
        val rubyShade = withAlpha(TimeOfDayPalette.lerpColor(baseHex, aqPal.contour, 0.42f), 238)
        val beeBandBot = withAlpha(TimeOfDayPalette.lerpColor(hiHex, aqPal.contour, 0.35f), 235)
        val contourCol = withAlpha(aqPal.contour, 205)

        val cp = cos(s.pitch)
        val fx = cos(s.yaw) * cp
        val fy = sin(s.pitch)
        val fz = sin(s.yaw) * cp
        val uxRaw = fy * fx
        val uyRaw = -(1f - fy * fy)
        val uzRaw = fy * fz
        val uLen = sqrtSafe(uxRaw * uxRaw + uyRaw * uyRaw + uzRaw * uzRaw).coerceAtLeast(0.001f)
        val ux = uxRaw / uLen; val uy = uyRaw / uLen; val uz = uzRaw / uLen
        var rx = fy * uz - fz * uy
        var ry = fz * ux - fx * uz
        var rz = fx * uy - fy * ux
        val rLen = sqrtSafe(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val bodyLen = 15.8f * sc
        for (i in 0..5) {
            val u = i / 5f
            val along = (0.48f - u) * bodyLen
            val archUp = sin(u * PI.toFloat()) * (3.1f * sc) - u * u * (1.2f * sc)
            val bend = (s.turnCurve * 0.28f * (u - 0.30f) * (u - 0.30f)) * bodyLen
            mateSx[i] = sx + fx * along + ux * archUp + rx * bend
            mateSy[i] = sy + fy * along + uy * archUp + ry * bend
            mateSz[i] = fz * along + uz * archUp + rz * bend
        }
        val tailInFront = mateSz[5] < mateSz[0]
        val rightIsFar = rz > 0f
        val legWigAmp = if (s.hopProgress > 0f) 1.8f * sc else 1.15f * sc

        if (!tailInFront) drawShrimpTail3D(canvas, sc, fx, fy, ux, uy, rx, ry, rubyCol, rubyHi, rubyShade, contourCol)
        drawShrimpLegs3D(canvas, if (rightIsFar) 1f else -1f, false, sc, s.phase, legWigAmp, fx, fy, ux, uy, rx, ry, rubyHi, rubyShade)

        val isBee = (activeShrimpMorph == ShrimpMorph.CRYSTAL_RED_BEE)
        for (i in 0..4) {
            kuhliSegOrder[i] = i
            kuhliSegZ[i] = (mateSz[i] + mateSz[i + 1]) * 0.5f
        }
        for (i in 1..4) {
            val kIdx = kuhliSegOrder[i]; val kZ = kuhliSegZ[kIdx]
            var j = i - 1
            while (j >= 0 && kuhliSegZ[kuhliSegOrder[j]] < kZ) {
                kuhliSegOrder[j + 1] = kuhliSegOrder[j]
                j--
            }
            kuhliSegOrder[j + 1] = kIdx
        }
        for (ord in 0..4) {
            val i = kuhliSegOrder[ord]
            val r0 = shrimpSegR[i] * sc; val r1 = shrimpSegR[i + 1] * sc
            val isRedBand = isBee && (i == 1 || i == 3)
            val cMid = if (isRedBand) rubyHi else rubyCol
            val cBot = if (isRedBand) beeBandBot else rubyShade
            val t0x = mateSx[i] + ux * r0; val t0y = mateSy[i] + uy * r0
            val t1x = mateSx[i + 1] + ux * r1; val t1y = mateSy[i + 1] + uy * r1
            val b0x = mateSx[i] - ux * (r0 * 0.85f); val b0y = mateSy[i] - uy * (r0 * 0.85f)
            val b1x = mateSx[i + 1] - ux * (r1 * 0.85f); val b1y = mateSy[i + 1] - uy * (r1 * 0.85f)
            canvas.drawQuadGrad(t0x, t0y, rubyHi, t1x, t1y, rubyHi, mateSx[i + 1], mateSy[i + 1], cMid, mateSx[i], mateSy[i], cMid)
            canvas.drawQuadGrad(mateSx[i], mateSy[i], cMid, mateSx[i + 1], mateSy[i + 1], cMid, b1x, b1y, cBot, b0x, b0y, cBot)
            canvas.drawLineColor(t0x, t0y, t1x, t1y, 0.72f, contourCol)
            canvas.drawLineColor(b0x, b0y, b1x, b1y, 0.68f, contourCol)
            if (i in 1..3) {
                canvas.drawLineColor(t1x, t1y, b1x, b1y, 0.62f, withAlpha(contourCol, 145))
            }
        }

        val eyeR = 0.92f * sc
        for (sIdx in 0..1) {
            val side = if (sIdx == 0) -1f else 1f
            val enz = rz * (side * 0.85f) + uz * 0.35f + fz * 0.35f
            val eyeVis = ((0.16f - enz) / 0.28f).coerceIn(0f, 1f)
            if (eyeVis > 0.05f) {
                val ex = mateSx[0] + fx * (0.4f * sc) + rx * (side * 1.35f * sc) + ux * (1.15f * sc)
                val ey = mateSy[0] + fy * (0.4f * sc) + ry * (side * 1.35f * sc) + uy * (1.15f * sc)
                val aE = (eyeVis * 255f).toInt()
                canvas.drawCircleColor(ex, ey, eyeR, withAlpha(0xFF0E0C0C.toInt(), aE))
                canvas.drawCircleColor(ex + eyeR * 0.25f, ey - eyeR * 0.25f, eyeR * 0.32f, withAlpha(0xEEFFFFFF.toInt(), aE))
            }
        }

        val antCol = withAlpha(0xFFFFE4D8.toInt(), if (fog > 0.3f) 145 else 210)
        for (sSide in -1..1 step 2) {
            val sf = sSide.toFloat()
            val antWave = sin(s.phase + sf * 0.9f) * 1.9f * sc
            val a0x = mateSx[0] + rx * (sf * 0.8f * sc) + ux * (0.4f * sc)
            val a0y = mateSy[0] + ry * (sf * 0.8f * sc) + uy * (0.4f * sc)
            val a1x = a0x + fx * (5.2f * sc) + rx * (sf * 2.6f * sc) + ux * (3.2f * sc + antWave * 0.4f)
            val a1y = a0y + fy * (5.2f * sc) + ry * (sf * 2.6f * sc) + uy * (3.2f * sc + antWave * 0.4f)
            val a2x = a1x + fx * (4.8f * sc) + rx * (sf * 3.2f * sc) + ux * (0.8f * sc + antWave)
            val a2y = a1y + fy * (4.8f * sc) + ry * (sf * 3.2f * sc) + uy * (0.8f * sc + antWave)
            canvas.drawLineColor(a0x, a0y, a1x, a1y, 0.78f, antCol)
            canvas.drawLineColor(a1x, a1y, a2x, a2y, 0.65f, withAlpha(antCol, 155))
        }

        drawShrimpLegs3D(canvas, if (rightIsFar) -1f else 1f, true, sc, s.phase, legWigAmp, fx, fy, ux, uy, rx, ry, rubyHi, rubyShade)
        if (tailInFront) drawShrimpTail3D(canvas, sc, fx, fy, ux, uy, rx, ry, rubyCol, rubyHi, rubyShade, contourCol)
    }

    private fun drawMysterySnail(canvas: MinamoCanvas) {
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

    private fun drawSandPuffs(canvas: MinamoCanvas) {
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

    private fun drawFloatingCanopyAndBubbleNest(canvas: MinamoCanvas) {
        val padRx = tankW * 0.025f
        val padRy = padRx * 0.28f

        for (i in floaterLiveFracs.indices) {
            val frac = floaterLiveFracs[i]
            val fx = tankX + frac * tankW
            val wIdx = (frac * (waveN - 1)).roundToInt().coerceIn(0, waveN - 1)
            val fy = waterY + waveH[wIdx]

            for (r in -1..1) {
                val sway = sin(simTime * 1.0f + i + r * 0.8f) * (tankW * 0.012f)
                val rootLen = tankH * (0.092f + (i % 2) * 0.036f)
                val r0x = fx + r * padRx * 0.36f
                val r0y = fy + padRy
                val r1x = fx + r * padRx * 0.45f + sway * 0.5f
                val r1y = fy + rootLen * 0.55f
                val r2x = fx + r * padRx * 0.55f + sway
                val r2y = fy + rootLen
                canvas.drawLineColor(r0x, r0y, r1x, r1y, 0.9f, 0x7284B494)
                canvas.drawLineColor(r1x, r1y, r2x, r2y, 0.8f, 0x5E84B494)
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

    private fun drawBubblesAndPellets(canvas: MinamoCanvas) {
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

    private fun drawMeniscusHighlight(canvas: MinamoCanvas) {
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

    private fun drawGlassFrame(canvas: MinamoCanvas) {
        val wallThick = (tankW * 0.014f).coerceIn(4f, 10f)
        fillPaint.color = aqPal.glassTint
        canvas.drawRect(tankX, tankY, tankX + wallThick, tankY + tankH, fillPaint)
        canvas.drawRect(tankX + tankW - wallThick, tankY, tankX + tankW, tankY + tankH, fillPaint)
        canvas.drawRect(tankX, tankY + tankH - wallThick, tankX + tankW, tankY + tankH, fillPaint)

        // Subtle diagonal low-iron glass reflection sheen (glides gently with phone tilt!)
        if (!aqPal.isAmoled) {
            val sheenShift = (liveParallaxX * tankW * 0.09f).coerceIn(-tankW * 0.08f, tankW * 0.14f)
            val gTopL = (tankX + tankW * 0.10f + sheenShift).coerceIn(tankX + 2f, tankX + tankW - 12f)
            val gTopR = (gTopL + tankW * 0.11f).coerceAtMost(tankX + tankW - 2f)
            canvas.drawQuadColor(
                gTopL, tankY + 2f,
                gTopR, tankY + 2f,
                (gTopR - tankW * 0.16f).coerceAtLeast(tankX + 2f), tankY + tankH * 0.42f,
                (gTopL - tankW * 0.16f).coerceAtLeast(tankX + 2f), tankY + tankH * 0.34f,
                0x11FFFFFF
            )
        }

        // Subtle emerald cut-glass inner bevel reinforcing rimless tank thickness
        strokePaint.color = if (aqPal.isAmoled) 0x38448882 else 0x4848A898
        strokePaint.strokeWidth = 1.15f
        canvas.drawRect(tankX + 2.5f, tankY + 2.5f, tankX + tankW - 2.5f, tankY + tankH - 2.5f, strokePaint)

        strokePaint.color = aqPal.glassEdge
        strokePaint.strokeWidth = (tankW * 0.0046f).coerceIn(1.8f, 3.6f)
        canvas.drawRect(tankX, tankY, tankX + tankW, tankY + tankH, strokePaint)
    }

    private fun drawCatBehindGlass(canvas: MinamoCanvas) {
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
    private fun drawCatTailPeek(canvas: MinamoCanvas) {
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

    private fun drawCatPawOverlay(canvas: MinamoCanvas) {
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

    private fun wrapAngleRad(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        val pi = PI.toFloat()
        while (r > pi) r -= twoPi
        while (r < -pi) r += twoPi
        return r
    }

    companion object {
        internal const val SPINE_N = 12
        internal const val KUHLI_N = 10
    }
}
