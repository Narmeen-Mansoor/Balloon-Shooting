package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.HighScore
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameApp(viewModel: GameViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    // Bind ViewModel callbacks for vibrational feedback
    LaunchedEffect(viewModel) {
        viewModel.onHapticTrigger = {
            try {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            } catch (e: Exception) {
                // Ignore safe fail
            }
        }
    }

    // Capture states
    val state by viewModel.gameState
    val currentLevel by viewModel.currentLevel
    val score by viewModel.score
    val arrowsLeft by viewModel.arrowsLeft
    val poppedThisLevel by viewModel.balloonsPoppedThisLevel
    val targetBalloons by viewModel.targetBalloons
    val scoreHistory by viewModel.highScores.collectAsState()

    // Floating Clouds drifting timer
    var cloudTick by remember { mutableStateOf(0f) }
    LaunchedEffect(state) {
        if (state == GameState.PLAYING) {
            while (isActive) {
                cloudTick += 0.2f
                if (cloudTick > 1000f) cloudTick = 0f
                kotlinx.coroutines.delay(30)
            }
        }
    }

    // High fidelity framerate animation ticker running our physics engine
    var lastTimeNanos by remember { mutableStateOf(0L) }
    LaunchedEffect(state) {
        if (state == GameState.PLAYING) {
            lastTimeNanos = System.nanoTime()
            while (isActive) {
                withFrameNanos { frameTimeNanos ->
                    if (lastTimeNanos != 0L) {
                        val deltaSeconds = (frameTimeNanos - lastTimeNanos) / 1_000_000_000f
                        // Cap delta to prevent giant warping jumps on thread freeze
                        val cappedDelta = deltaSeconds.coerceAtMost(0.04f)
                        viewModel.updateGame(cappedDelta)
                    }
                    lastTimeNanos = frameTimeNanos
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (state == GameState.PLAYING) {
                        IconButton(onClick = { viewModel.gameState.value = GameState.START }) {
                            Icon(Icons.Default.Home, contentDescription = "Main Menu")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp)
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0F172A)), // Space Slate deep background
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                GameState.START -> StartScreen(
                    scoreHistory = scoreHistory,
                    onPlayClick = { viewModel.startGame() },
                    onClearScores = { viewModel.clearHistory() }
                )
                GameState.PLAYING, GameState.LEVEL_CLEAR, GameState.GAMEOVER, GameState.VICTORY -> {
                    // Play layout with dynamic overlays
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            // High score + Current level HUD at top of game
                            GameHeaderHud(
                                level = currentLevel,
                                score = score,
                                targetPopped = poppedThisLevel,
                                targetTotal = targetBalloons,
                                remainingArrows = arrowsLeft
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // Sealed Vector Canvas (Center Play Box)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .shadow(elevation = 6.dp)
                                    .background(Color(0xFF74B9FF))
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                viewModel.startAiming(offset.x, offset.y)
                                            },
                                            onDragEnd = {
                                                viewModel.releaseAimAndShoot()
                                            },
                                            onDragCancel = {
                                                viewModel.aimX.value = null
                                                viewModel.aimY.value = null
                                            },
                                            onDrag = { change, dragAmount ->
                                                viewModel.updateAiming(change.position.x, change.position.y)
                                            }
                                        )
                                    }
                            ) {
                                // Full real-time virtual scale coordinate system (800x500 virtual screen size)
                                Canvas(modifier = Modifier.fillMaxSize().testTag("game_canvas")) {
                                    val virtualW = 800f
                                    val virtualH = 500f

                                    // Fit uniform scaling factor
                                    val scale = min(size.width / virtualW, size.height / virtualH)
                                    val offsetX = (size.width - virtualW * scale) / 2f
                                    val offsetY = (size.height - virtualH * scale) / 2f

                                    translate(left = offsetX, top = offsetY) {
                                        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero) {

                                            // Draw beautiful vertical sky backdrop
                                            val skyBrush = Brush.verticalGradient(
                                                colors = listOf(Color(0xFF74B9FF), Color(0xFFBBE1FA))
                                            )
                                            drawRect(brush = skyBrush, size = Size(virtualW, virtualH))

                                            // Draw drifting soft clouds
                                            drawSoftDriftingClouds(cloudTick)

                                            // Draw Predictive Trajectory Dot Indicators
                                            drawAimingIndicator(
                                                viewModel.aimX.value,
                                                viewModel.aimY.value,
                                                viewModel.bow.value,
                                                scale,
                                                offsetX,
                                                offsetY
                                            )

                                            // Draw Flying Active Arrows
                                            drawFiredArrows(viewModel.arrows)

                                            // Draw Rising Colorful Balloons
                                            drawRisingBalloons(viewModel.balloons)

                                            // Draw Particle Explosion Bursts
                                            drawExplosionParticles(viewModel.particles)

                                            // Draw Bow Wooden Body & String
                                            drawArcheryBow(viewModel.bow.value)
                                        }
                                    }
                                }

                                // Interactive HUD: Tap overlay tip
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 12.dp)
                                        .background(Color(0x7F000000), RoundedCornerShape(20.dp))
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "⚡ Drag anywhere to aiming bow, release to shoot arrow!",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Overlay handlers based on level status
                        AnimatedVisibility(
                            visible = state == GameState.LEVEL_CLEAR,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            LevelClearOverlay(nextLevel = currentLevel + 1)
                        }

                        AnimatedVisibility(
                            visible = state == GameState.GAMEOVER,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            GameOverOverlay(
                                score = score,
                                level = currentLevel,
                                onTryAgain = { viewModel.retryLevel() },
                                onMainMenu = { viewModel.gameState.value = GameState.START }
                            )
                        }

                        AnimatedVisibility(
                            visible = state == GameState.VICTORY,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            VictoryOverlay(
                                score = score,
                                onRestart = { viewModel.restartWholeGame() }
                            )
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------
// DRAW HELPERS FOR CANVAS
// -------------------------------------------------------------

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSoftDriftingClouds(tick: Float) {
    val leftFloat = (tick * 0.4f) % 950f - 150f
    val rightFloat = ((tick * 0.25f) + 400f) % 950f - 150f

    // Cloud 1
    drawCircle(color = Color(0x7FDFF9FB), radius = 35f, center = Offset(leftFloat, 95f))
    drawCircle(color = Color(0x7FDFF9FB), radius = 45f, center = Offset(leftFloat + 35f, 85f))
    drawCircle(color = Color(0x7FDFF9FB), radius = 35f, center = Offset(leftFloat + 70f, 95f))

    // Cloud 2
    drawCircle(color = Color(0x7FDFF9FB), radius = 30f, center = Offset(rightFloat, 160f))
    drawCircle(color = Color(0x7FDFF9FB), radius = 40f, center = Offset(rightFloat + 30f, 150f))
    drawCircle(color = Color(0x7FDFF9FB), radius = 30f, center = Offset(rightFloat + 60f, 160f))
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAimingIndicator(
    aimX: Float?,
    aimY: Float?,
    bow: BowState,
    scale: Float,
    offsetX: Float,
    offsetY: Float
) {
    if (aimX != null && aimY != null) {
        val angle = bow.angle
        // Draw 7 dots pointing along flight vector
        for (i in 1..7) {
            val distFactor = i * 40f
            val dotX = bow.x + cos(angle) * distFactor
            val dotY = bow.y + sin(angle) * distFactor

            // Pulse radius slightly
            val pulseR = if (i % 2 == 0) 3.5f else 2.5f

            drawCircle(
                color = Color(0xE6FF3838),
                radius = pulseR,
                center = Offset(dotX, dotY)
            )
        }
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFiredArrows(arrows: List<Arrow>) {
    arrows.forEach { a ->
        val radDegs = Math.toDegrees(a.angle.toDouble()).toFloat()
        rotate(degrees = radDegs, pivot = Offset(a.x, a.y)) {
            // Shaft
            drawLine(
                color = Color(0xFF2C3E50),
                start = Offset(a.x - 26f, a.y),
                end = Offset(a.x, a.y),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )

            // Arrow Triangular Head
            val headPath = Path().apply {
                moveTo(a.x, a.y)
                lineTo(a.x - 7f, a.y - 4.5f)
                lineTo(a.x - 7f, a.y + 4.5f)
                close()
            }
            drawPath(path = headPath, color = Color(0xFF7F8C8D))

            // Arrow Red Feathers
            drawRect(
                color = Color(0xFFE74C3C),
                topLeft = Offset(a.x - 25f, a.y - 3f),
                size = Size(5f, 2f)
            )
            drawRect(
                color = Color(0xFFE74C3C),
                topLeft = Offset(a.x - 25f, a.y + 1f),
                size = Size(5f, 2f)
            )
        }
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRisingBalloons(balloons: List<Balloon>) {
    balloons.forEach { b ->
        val col = Color(b.color)

        // Draw Balloon Elliptic Body
        drawOval(
            color = col,
            topLeft = Offset(b.x - b.r * 0.82f, b.y - b.r),
            size = Size(b.r * 1.64f, b.r * 2f)
        )

        // Balloon bottom triangle tie (Knot)
        val knot = Path().apply {
            moveTo(b.x, b.y + b.r)
            lineTo(b.x - 4f, b.y + b.r + 5f)
            lineTo(b.x + 4f, b.y + b.r + 5f)
            close()
        }
        drawPath(path = knot, color = col)

        // Wavey white hanging string
        val stringPath = Path().apply {
            moveTo(b.x, b.y + b.r + 5f)
            quadraticTo(b.x - 4f, b.y + b.r + 18f, b.x, b.y + b.r + 32f)
        }
        drawPath(path = stringPath, color = Color(0xCCFFFFFF), style = Stroke(width = 1.2f))

        // Cute top left light highlight
        drawCircle(
            color = Color(0x60FFFFFF),
            radius = b.r * 0.18f,
            center = Offset(b.x - b.r * 0.28f, b.y - b.r * 0.45f)
        )
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawExplosionParticles(particles: List<Particle>) {
    particles.forEach { p ->
        drawCircle(
            color = Color(p.color).copy(alpha = p.alpha),
            radius = p.r,
            center = Offset(p.x, p.y)
        )
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArcheryBow(bow: BowState) {
    val radDegs = Math.toDegrees(bow.angle.toDouble()).toFloat()
    rotate(degrees = radDegs, pivot = Offset(bow.x, bow.y)) {
        // Wooden frame arc (radius bow.r, shifted -15)
        drawArc(
            color = Color(0xFFC0392B), // Deep Mahogany Rich Red
            startAngle = -82f,
            sweepAngle = 164f,
            useCenter = false,
            topLeft = Offset(bow.x - 15f - bow.r, bow.y - bow.r),
            size = Size(bow.r * 2f, bow.r * 2f),
            style = Stroke(width = 5.5f, cap = StrokeCap.Round)
        )

        // Bow string endpoints (exact arc edges)
        val bLimitY = bow.r * sin(Math.PI / 2.2f).toFloat()
        val bLimitX = -15f - bow.r * cos(Math.PI / 2.2f).toFloat()

        // Draw Bow string
        drawLine(
            color = Color(0xFFECF0F1),
            start = Offset(bow.x + bLimitX, bow.y - bLimitY),
            end = Offset(bow.x + bLimitX, bow.y + bLimitY),
            strokeWidth = 1.5f,
            cap = StrokeCap.Round
        )

        // Little gold guide notch inside bow string
        drawCircle(
            color = Color(0xFFF1C40F),
            radius = 2f,
            center = Offset(bow.x + bLimitX, bow.y)
        )
    }
}

// -------------------------------------------------------------
// USER INTERFACE OVERLAYS & VIEWS
// -------------------------------------------------------------

@Composable
fun GameHeaderHud(
    level: Int,
    score: Int,
    targetPopped: Int,
    targetTotal: Int,
    remainingArrows: Int
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .shadow(4.dp, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Level badge info
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = "LEVEL",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "$level / 5",
                    fontSize = 18.sp,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // Balloons Popped Progression Tracker
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "BALLOONS POPPED",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "$targetPopped / $targetTotal",
                    fontSize = 18.sp,
                    color = Color(0xFF55EFC4),
                    fontWeight = FontWeight.Bold
                )
            }

            // Score Counter Badge
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "SCORE",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "$score",
                    fontSize = 18.sp,
                    color = Color(0xFFFFEAA7),
                    fontWeight = FontWeight.Bold
                )
            }

            // Arrows Remaining Warning Badge
            val warningColor = if (remainingArrows <= 3) Color(0xFFFF7675) else Color.White
            val warningScale = if (remainingArrows <= 3) 1.15f else 1.0f

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "ARROWS LEFT",
                    fontSize = 10.sp,
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = warningColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = "$remainingArrows",
                        fontSize = 18.sp,
                        color = warningColor,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
fun StartScreen(
    scoreHistory: List<HighScore>,
    onPlayClick: () -> Unit,
    onClearScores: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("start_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            // High fidelity arcade style Title card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .shadow(10.dp, RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Floating dynamic title
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "BALLOON ARCADE",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFFFFD700),
                            letterSpacing = 1.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        text = "Archery Balloon Pop",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE2E8F0),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Aim by dragging your finger. Angle your bow. Release to fire critical shots! Advance across 5 magical speeds to claim the Grand Champion title.",
                        fontSize = 13.sp,
                        color = Color(0xFF94A3B8),
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Leaderboard scoreboard list
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .weight(1.3f)
                    .shadow(4.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = Color(0xFF55EFC4),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "LEADERBOARD CHAMPIONS",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        if (scoreHistory.isNotEmpty()) {
                            Text(
                                text = "Clear",
                                fontSize = 12.sp,
                                color = Color(0xFFFF7675),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { onClearScores() }
                                    .padding(4.dp)
                            )
                        }
                    }

                    Divider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFF334155))

                    if (scoreHistory.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No matches saved. Play your first archery run!",
                                color = Color(0xFF64748B),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(scoreHistory) { scoreItem ->
                                HighScoreItemRow(scoreItem)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Large Play Button at bottom
        Button(
            onClick = onPlayClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("play_game_button"),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0984E3)),
            shape = RoundedCornerShape(28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "PLAY CHALLENGE",
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp,
                    color = Color.White,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
fun HighScoreItemRow(item: HighScore) {
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    val timeLabel = formatter.format(Date(item.timestamp))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0F172A)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "L${item.levelReached}",
                    color = Color(0xFF55EFC4),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = item.playerName,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = timeLabel,
                    color = Color(0xFF64748B),
                    fontSize = 10.sp
                )
            }
        }

        Text(
            text = "${item.score} pts",
            color = Color(0xFFFFEAA7),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp
        )
    }
}

@Composable
fun LevelClearOverlay(nextLevel: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD90F172A)), // Semi-translucent Space Slate
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(40.dp))
                    .background(Color(0x3355EFC4)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color(0xFF55EFC4),
                    modifier = Modifier.size(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "Level Cleared!",
                color = Color(0xFF55EFC4),
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Incredible shooting! Loading next stage...",
                color = Color(0xFFDFF9FB),
                fontSize = 16.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun GameOverOverlay(
    score: Int,
    level: Int,
    onTryAgain: () -> Unit,
    onMainMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE0F172A)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .padding(20.dp)
                .shadow(12.dp, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFFF7675),
                    modifier = Modifier.size(60.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "GAME OVER",
                    color = Color(0xFFFF7675),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "You ran out of arrows!",
                    color = Color(0xFFDFF9FB),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Divider(color = Color(0xFF334155))

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "FINAL SCORE", fontSize = 11.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                        Text(text = "$score", fontSize = 24.sp, color = Color(0xFFFFEAA7), fontWeight = FontWeight.Black)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "LEVELS REACHED", fontSize = 11.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                        Text(text = "$level", fontSize = 24.sp, color = Color.White, fontWeight = FontWeight.Black)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onTryAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0984E3)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp).testTag("retry_button")
                ) {
                    Text(text = "TRY AGAIN", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onMainMenu,
                    border = BorderStroke(1.5.dp, Color(0xFF475569)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(text = "MAIN MENU", color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun VictoryOverlay(
    score: Int,
    onRestart: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFA0F172A)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(20.dp)
                .shadow(16.dp, RoundedCornerShape(20.dp)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Shiny award star crown
                Box(
                    modifier = Modifier
                        .size(90.dp)
                        .clip(RoundedCornerShape(45.dp))
                        .background(Color(0x33FFEAA7)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Star, // Star matches Champion feel perfectly
                        contentDescription = null,
                        tint = Color(0xFFFFD700),
                        modifier = Modifier.size(52.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "🎉 GRAND CHAMPION 🎉",
                    color = Color(0xFFFFEAA7),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Incredible shooting! You've successfully completed all levels and popped every single balloon!",
                    color = Color(0xFFE2E8F0),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(20.dp))

                Divider(color = Color(0xFF334155))

                Spacer(modifier = Modifier.height(16.dp))

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "ULTIMATE RECORD SCORE", fontSize = 11.sp, color = Color(0xFF94A3B8), fontWeight = FontWeight.Bold)
                    Text(text = "$score PTS", fontSize = 34.sp, color = Color(0xFFFFD700), fontWeight = FontWeight.Black)
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onRestart,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00B894)),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("play_again_button")
                ) {
                    Text(text = "PLAY AGAIN", fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                }
            }
        }
    }
}
