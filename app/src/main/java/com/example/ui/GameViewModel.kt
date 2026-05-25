package com.example.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.HighScore
import com.example.data.GameRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class GameViewModel(private val repository: GameRepository) : ViewModel() {

    // Persistent High Scores from database
    val highScores: StateFlow<List<HighScore>> = repository.topScores
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Game Core States
    var gameState = mutableStateOf(GameState.START)
    var currentLevel = mutableStateOf(1)
    var score = mutableStateOf(0)
    var arrowsLeft = mutableStateOf(0)
    var balloonsPoppedThisLevel = mutableStateOf(0)
    var targetBalloons = mutableStateOf(0)

    // Active entities inside virtual coordinates (800x500)
    val arrows = mutableStateListOf<Arrow>()
    val balloons = mutableStateListOf<Balloon>()
    val particles = mutableStateListOf<Particle>()
    val bow = mutableStateOf(BowState())

    // Tracks current aiming coordinates
    var aimX = mutableStateOf<Float?>(null)
    var aimY = mutableStateOf<Float?>(null)

    // Haptic Callback to notify the UI to trigger standard ripple/haptic reactions
    var onHapticTrigger: (() -> Unit)? = null

    init {
        // Prepare initial states
        resetStats()
    }

    private fun resetStats() {
        score.value = 0
        currentLevel.value = 1
        resetEntities()
    }

    private fun resetEntities() {
        arrows.clear()
        balloons.clear()
        particles.clear()
        bow.value = BowState(x = 50f, y = 250f, angle = 0f, r = 40f)
        aimX.value = null
        aimY.value = null
    }

    fun startGame() {
        resetStats()
        initLevel()
    }

    fun retryLevel() {
        initLevel()
    }

    fun restartWholeGame() {
        startGame()
    }

    private fun initLevel() {
        resetEntities()
        gameState.value = GameState.PLAYING

        val config = LevelConfigs.configs[currentLevel.value] ?: LevelConfigs.configs[1]!!
        targetBalloons.value = config.target
        arrowsLeft.value = config.target + 4 // Generous extra arrows
        balloonsPoppedThisLevel.value = 0

        // Spawn immediate initial batch of balloons (4 balloons in right half)
        for (i in 0 until 4) {
            spawnInitialBalloon()
        }
    }

    private val balloonColors = listOf(
        0xFFFF7675L, // Coral Red
        0xFF74B9FFL, // Sky Blue
        0xFFFFEAA7L, // Lemon Yellow
        0xFF55EFC4L, // Mint Green
        0xFFA29BFEL, // Soft Purple
        0xFFFD79A8L  // Soft Pink
    )

    private fun spawnInitialBalloon() {
        val config = LevelConfigs.configs[currentLevel.value] ?: LevelConfigs.configs[1]!!
        val radius = Random.nextFloat() * 8f + 16f // 16 to 24
        val randomX = Random.nextFloat() * 550f + 200f // 200 to 750
        val randomY = Random.nextFloat() * 200f + 250f // Distribute randomly inside canvas height vertically

        balloons.add(
            Balloon(
                x = randomX,
                y = randomY,
                r = radius,
                speed = Random.nextFloat() * (config.speedMax - config.speedMin) + config.speedMin,
                color = balloonColors.random(),
                swaySeed = Random.nextFloat() * 100f,
                swayAmp = config.sway
            )
        )
    }

    fun spawnBalloon() {
        val config = LevelConfigs.configs[currentLevel.value] ?: LevelConfigs.configs[1]!!
        val radius = Random.nextFloat() * 8f + 16f
        val randomX = Random.nextFloat() * 550f + 200f
        // Start rising from just below virtual canvas height (500f)
        val startY = 500f + 50f

        balloons.add(
            Balloon(
                x = randomX,
                y = startY,
                r = radius,
                speed = Random.nextFloat() * (config.speedMax - config.speedMin) + config.speedMin,
                color = balloonColors.random(),
                swaySeed = Random.nextFloat() * 100f,
                swayAmp = config.sway
            )
        )
    }

    fun startAiming(touchX: Float, touchY: Float) {
        if (gameState.value != GameState.PLAYING) return
        aimX.value = touchX
        aimY.value = touchY
        updateBowAngle(touchX, touchY)
    }

    fun updateAiming(touchX: Float, touchY: Float) {
        if (gameState.value != GameState.PLAYING) return
        aimX.value = touchX
        aimY.value = touchY
        updateBowAngle(touchX, touchY)
    }

    private fun updateBowAngle(tx: Float, ty: Float) {
        val currentBow = bow.value
        var computedAngle = atan2(ty - currentBow.y, tx - currentBow.x)
        
        // Cap the bow angle so it points rightwards (upward and downward limits)
        val maxAngle = Math.PI.toFloat() / 2.5f // ~72 degrees
        if (computedAngle < -maxAngle) computedAngle = -maxAngle
        if (computedAngle > maxAngle) computedAngle = maxAngle

        bow.value = currentBow.copy(angle = computedAngle)
    }

    fun releaseAimAndShoot() {
        if (gameState.value != GameState.PLAYING) return
        aimX.value = null
        aimY.value = null

        if (arrowsLeft.value > 0) {
            val currentBow = bow.value
            val angle = currentBow.angle

            // Shoot! Start offset from bow point
            val startX = currentBow.x + cos(angle) * 20f
            val startY = currentBow.y + sin(angle) * 20f
            // Base speed is 10 units per frame (assumed 60FPS)
            val launchVx = cos(angle) * 11f
            val launchVy = sin(angle) * 11f

            arrows.add(
                Arrow(
                    x = startX,
                    y = startY,
                    vx = launchVx,
                    vy = launchVy,
                    angle = angle
                )
            )
            arrowsLeft.value--
            onHapticTrigger?.invoke()
        }
    }

    fun createExplosion(x: Float, y: Float, color: Long) {
        for (i in 0 until 12) {
            val angle = Random.nextFloat() * Math.PI.toFloat() * 2f
            val speed = Random.nextFloat() * 4f + 2f
            particles.add(
                Particle(
                    x = x,
                    y = y,
                    vx = cos(angle) * speed,
                    vy = sin(angle) * speed,
                    r = Random.nextFloat() * 3f + 2f,
                    color = color,
                    alpha = 1.0f,
                    decay = Random.nextFloat() * 0.03f + 0.02f
                )
            )
        }
    }

    fun updateGame(dt: Float) {
        if (gameState.value != GameState.PLAYING) return

        // 60FPS tick ratio matching original HTML speeds
        val speedMultiplier = dt * 60f

        // 1. Spawning balloons dynamically
        val config = LevelConfigs.configs[currentLevel.value] ?: LevelConfigs.configs[1]!!
        if (Random.nextFloat() < (config.spawnRate * speedMultiplier) && balloons.size < 10) {
            spawnBalloon()
        }

        // 2. Clear out unused and step arrows
        val currentArrows = ArrayList(arrows)
        for (arrow in currentArrows) {
            arrow.x += arrow.vx * speedMultiplier
            arrow.y += arrow.vy * speedMultiplier

            // Deactivate if out of bounds (with a safety breathing frame)
            if (arrow.x > 820f || arrow.y < -30f || arrow.y > 530f || arrow.x < -30f) {
                arrow.active = false
            }
        }
        arrows.removeAll { !it.active }

        // 3. Move balloons, apply sinesway and check arrow collisions
        val currentBalloons = ArrayList(balloons)
        for (balloon in currentBalloons) {
            balloon.y -= balloon.speed * speedMultiplier

            if (balloon.swayAmp > 0f) {
                balloon.x += sin(balloon.y * 0.02f + balloon.swaySeed) * (balloon.swayAmp * 0.4f) * speedMultiplier
            }

            // Test collisions with active arrows
            for (arrow in arrows) {
                val dx = arrow.x - balloon.x
                val dy = arrow.y - balloon.y
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                // 2.5f bullet buffer zone
                if (dist < (balloon.r + 3.5f)) {
                    balloon.popped = true
                    arrow.active = false
                    score.value += 10
                    balloonsPoppedThisLevel.value++
                    createExplosion(balloon.x, balloon.y, balloon.color)
                    onHapticTrigger?.invoke()
                }
            }

            // Checked if balloon escaped off the top of game canvas
            if (balloon.y < -balloon.r) {
                balloon.escaped = true
            }
        }
        balloons.removeAll { it.popped || it.escaped }

        // 4. Update particles
        val currentParticles = ArrayList(particles)
        for (p in currentParticles) {
            p.x += p.vx * speedMultiplier
            p.y += p.vy * speedMultiplier
            p.alpha -= p.decay * speedMultiplier
        }
        particles.removeAll { it.alpha <= 0f }

        // 5. Check game end thresholds
        verifyLevelConditions()
    }

    private fun verifyLevelConditions() {
        val currentCount = balloonsPoppedThisLevel.value
        val goalCount = targetBalloons.value

        if (currentCount >= goalCount) {
            triggerLevelCleared()
        } else if (arrowsLeft.value == 0 && arrows.isEmpty() && currentCount < goalCount) {
            triggerGameOver()
        }
    }

    private fun triggerLevelCleared() {
        gameState.value = GameState.LEVEL_CLEAR

        viewModelScope.launch {
            delay(2000)
            if (currentLevel.value < 5) {
                currentLevel.value++
                initLevel()
            } else {
                gameState.value = GameState.VICTORY
                // Automatically save score into local history
                saveScoreEntry("Grand Champion")
            }
        }
    }

    private fun triggerGameOver() {
        gameState.value = GameState.GAMEOVER
        // Auto save highscore
        saveScoreEntry("Challenger")
    }

    fun saveScoreEntry(playerName: String) {
        val rawName = playerName.trim().ifEmpty { "Challenger" }
        viewModelScope.launch {
            repository.saveScore(score.value, currentLevel.value, rawName)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearScores()
        }
    }
}

class GameViewModelFactory(private val repository: GameRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(GameViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return GameViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
