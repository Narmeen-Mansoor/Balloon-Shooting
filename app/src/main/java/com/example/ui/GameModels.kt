package com.example.ui

enum class GameState {
    START, PLAYING, LEVEL_CLEAR, GAMEOVER, VICTORY
}

data class BowState(
    var x: Float = 50f,
    var y: Float = 250f,
    var angle: Float = 0f,
    var r: Float = 40f
)

data class Arrow(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var angle: Float,
    var active: Boolean = true
)

data class Balloon(
    var x: Float,
    var y: Float,
    var r: Float,
    var speed: Float,
    var color: Long, // Color Hex (as Long to avoid signed Int annoyances)
    var swaySeed: Float,
    var swayAmp: Float,
    var popped: Boolean = false,
    var escaped: Boolean = false
)

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var r: Float,
    var color: Long,
    var alpha: Float = 1.0f,
    var decay: Float
)

data class LevelData(
    val target: Int,
    val speedMin: Float,
    val speedMax: Float,
    val sway: Float,
    val spawnRate: Float
)

object LevelConfigs {
    val configs = mapOf(
        1 to LevelData(target = 5, speedMin = 1.0f, speedMax = 2.0f, sway = 0f, spawnRate = 0.02f),
        2 to LevelData(target = 8, speedMin = 1.5f, speedMax = 2.5f, sway = 0.5f, spawnRate = 0.025f),
        3 to LevelData(target = 12, speedMin = 2.0f, speedMax = 3.5f, sway = 1.2f, spawnRate = 0.03f),
        4 to LevelData(target = 15, speedMin = 2.5f, speedMax = 4.0f, sway = 2.0f, spawnRate = 0.035f),
        5 to LevelData(target = 20, speedMin = 3.0f, speedMax = 5.0f, sway = 3.0f, spawnRate = 0.04f)
    )
}
