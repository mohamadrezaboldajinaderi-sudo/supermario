package com.coinrush.adventure

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Self-contained landscape game. All artwork is drawn with Canvas so no remote
 * images, external assets, or network permissions are needed.
 */
class CoinGameView(
    context: Context,
    private val requestExit: () -> Unit
) : View(context) {

    private data class Coin(var x: Float, var y: Float, val radius: Float, var spin: Float)
    private data class Spark(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float)

    private val prefs = context.getSharedPreferences("coin_quest_data", Context.MODE_PRIVATE)
    private val random = Random.Default
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val coins = mutableListOf<Coin>()
    private val sparks = mutableListOf<Spark>()

    private val worldW = 900f
    private val worldH = 500f
    private var scaleFactor = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    private var gameState = MENU
    private var score = 0
    private var bestScore = prefs.getInt("best_score", 0)
    private var level = 1
    private var playerX = 450f
    private val playerY = 388f
    private var moveDirection = 0f
    private var lastFrameNanos = 0L
    private var elapsed = 0f
    private var cloudDrift = 0f
    private var collectedFlash = 0f
    private var soundlessPulse = 0f
    private var backgroundStars = 0f

    init {
        isFocusable = true
        resetCoins()
    }

    fun pauseGame() {
        lastFrameNanos = 0L
    }

    fun resumeGame() {
        lastFrameNanos = 0L
        invalidate()
    }

    private fun startGame() {
        score = 0
        level = 1
        playerX = worldW / 2f
        moveDirection = 0f
        elapsed = 0f
        sparks.clear()
        resetCoins()
        gameState = PLAYING
        lastFrameNanos = 0L
        invalidate()
    }

    private fun resetCoins() {
        coins.clear()
        repeat(6) { index ->
            coins.add(
                Coin(
                    x = random.nextFloat() * (worldW - 90f) + 45f,
                    y = -random.nextFloat() * 650f - index * 75f,
                    radius = random.nextFloat() * 5f + 13f,
                    spin = random.nextFloat() * 6.28f
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val sx = width / worldW
        val sy = height / worldH
        scaleFactor = min(sx, sy)
        offsetX = (width - worldW * scaleFactor) / 2f
        offsetY = (height - worldH * scaleFactor) / 2f

        val save = canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scaleFactor, scaleFactor)

        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 0f else ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.035f)
        lastFrameNanos = now

        drawBackground(canvas, dt)
        when (gameState) {
            MENU -> drawMenu(canvas)
            PLAYING -> {
                updateGame(dt)
                drawCoins(canvas)
                drawPlayer(canvas)
                drawHud(canvas)
                drawSparks(canvas, dt)
            }
            GAME_OVER -> {
                drawCoins(canvas)
                drawPlayer(canvas)
                drawGameOver(canvas)
            }
        }

        canvas.restoreToCount(save)
        postInvalidateOnAnimation()
    }

    private fun updateGame(dt: Float) {
        if (dt <= 0f) return
        elapsed += dt
        val speed = 145f + (level - 1) * 32f
        playerX = (playerX + moveDirection * 405f * dt).coerceIn(43f, worldW - 43f)

        val playerLeft = playerX - 24f
        val playerRight = playerX + 24f
        val playerTop = playerY - 61f
        val playerBottom = playerY + 1f

        for (coin in coins) {
            coin.y += (speed + level * 4f) * dt
            coin.spin += dt * (2.4f + level * 0.17f)
            if (coin.y > worldH + 30f) respawn(coin)

            val closeX = coin.x + coin.radius > playerLeft && coin.x - coin.radius < playerRight
            val closeY = coin.y + coin.radius > playerTop && coin.y - coin.radius < playerBottom
            if (closeX && closeY) {
                score += 1
                level = score / 10 + 1
                collectedFlash = 0.18f
                soundlessPulse = 1f
                burst(coin.x, coin.y)
                if (score > bestScore) {
                    bestScore = score
                    prefs.edit().putInt("best_score", bestScore).apply()
                }
                respawn(coin)
            }
        }
        collectedFlash = max(0f, collectedFlash - dt)
        soundlessPulse = max(0f, soundlessPulse - dt * 3f)
        backgroundStars += dt
    }

    private fun respawn(coin: Coin) {
        coin.x = random.nextFloat() * (worldW - 95f) + 47f
        coin.y = -random.nextFloat() * 220f - 35f
        coin.spin = random.nextFloat() * 6.28f
    }

    private fun burst(x: Float, y: Float) {
        repeat(9) {
            val angle = random.nextFloat() * 6.283f
            val velocity = random.nextFloat() * 115f + 35f
            sparks.add(
                Spark(
                    x, y,
                    kotlin.math.cos(angle) * velocity,
                    kotlin.math.sin(angle) * velocity,
                    0.55f
                )
            )
        }
    }

    private fun drawBackground(canvas: Canvas, dt: Float) {
        cloudDrift += dt * 13f
        paint.shader = LinearGradient(
            0f, 0f, 0f, worldH,
            intArrayOf(Color.rgb(85, 177, 235), Color.rgb(174, 226, 246), Color.rgb(238, 246, 202)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, worldW, worldH, paint)
        paint.shader = null

        // Warm sun and soft atmospheric rings.
        paint.color = Color.argb(38, 255, 247, 179)
        canvas.drawCircle(735f, 102f, 66f, paint)
        paint.color = Color.rgb(255, 236, 142)
        canvas.drawCircle(735f, 102f, 43f, paint)

        drawCloud(canvas, 100f + (cloudDrift % 1040f), 91f, 0.9f)
        drawCloud(canvas, 510f - (cloudDrift * 0.55f % 1100f), 145f, 0.65f)
        drawCloud(canvas, 850f - (cloudDrift * 0.32f % 1100f), 62f, 0.72f)

        // Layered distant mountains.
        val far = Path().apply {
            moveTo(0f, 315f); lineTo(130f, 188f); lineTo(245f, 315f)
            lineTo(385f, 205f); lineTo(555f, 325f); lineTo(700f, 194f)
            lineTo(900f, 326f); lineTo(900f, 500f); lineTo(0f, 500f); close()
        }
        paint.color = Color.rgb(113, 175, 166)
        canvas.drawPath(far, paint)
        val near = Path().apply {
            moveTo(0f, 342f); lineTo(180f, 253f); lineTo(330f, 350f)
            lineTo(500f, 250f); lineTo(675f, 350f); lineTo(820f, 265f)
            lineTo(900f, 320f); lineTo(900f, 500f); lineTo(0f, 500f); close()
        }
        paint.color = Color.rgb(91, 157, 118)
        canvas.drawPath(near, paint)

        // Foreground rolling hills.
        paint.color = Color.rgb(62, 139, 94)
        canvas.drawOval(-95f, 322f, 445f, 515f, paint)
        paint.color = Color.rgb(72, 154, 97)
        canvas.drawOval(310f, 330f, 1010f, 530f, paint)

        // Little distant trees.
        for (i in 0..10) {
            val x = i * 96f + 14f
            val y = 337f + (i % 3) * 10f
            paint.color = Color.rgb(88, 112, 76)
            canvas.drawRoundRect(x - 5f, y - 28f, x + 5f, y + 9f, 3f, 3f, paint)
            paint.color = if (i % 2 == 0) Color.rgb(41, 118, 80) else Color.rgb(54, 133, 86)
            canvas.drawCircle(x, y - 35f, 19f, paint)
            canvas.drawCircle(x - 10f, y - 26f, 12f, paint)
        }

        // Ground strip and repeating tiny flowers.
        paint.color = Color.rgb(105, 69, 49)
        canvas.drawRect(0f, 432f, worldW, worldH, paint)
        paint.color = Color.rgb(67, 158, 82)
        canvas.drawRoundRect(0f, 421f, worldW, 448f, 10f, 10f, paint)
        paint.color = Color.rgb(151, 218, 112)
        canvas.drawRect(0f, 421f, worldW, 427f, paint)
        for (i in 0..22) {
            val x = i * 42f + 12f
            paint.color = if (i % 2 == 0) Color.rgb(252, 224, 105) else Color.rgb(255, 246, 202)
            canvas.drawCircle(x, 436f + (i % 3) * 8f, 2.6f, paint)
        }

        // Floating stepping-stone ledges add depth to the scene.
        drawPlatform(canvas, 72f, 304f, 150f)
        drawPlatform(canvas, 686f, 284f, 132f)
        drawPlatform(canvas, 386f, 345f, 110f)
    }

    private fun drawCloud(canvas: Canvas, x: Float, y: Float, scale: Float) {
        if (x < -180f || x > 1080f) return
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        paint.color = Color.argb(205, 255, 255, 255)
        canvas.drawRoundRect(-42f, -5f, 48f, 18f, 13f, 13f, paint)
        canvas.drawCircle(-19f, -8f, 19f, paint)
        canvas.drawCircle(4f, -19f, 24f, paint)
        canvas.drawCircle(27f, -7f, 17f, paint)
        canvas.restoreToCount(save)
    }

    private fun drawPlatform(canvas: Canvas, x: Float, y: Float, w: Float) {
        paint.color = Color.rgb(115, 78, 54)
        canvas.drawRoundRect(x, y + 7f, x + w, y + 24f, 8f, 8f, paint)
        paint.color = Color.rgb(79, 159, 78)
        canvas.drawRoundRect(x, y, x + w, y + 12f, 7f, 7f, paint)
        paint.color = Color.rgb(163, 216, 112)
        canvas.drawRoundRect(x + 8f, y + 2f, x + w - 8f, y + 5f, 3f, 3f, paint)
    }

    private fun drawCoins(canvas: Canvas) {
        coins.forEach { coin ->
            val squeeze = abs(kotlin.math.cos(coin.spin)).coerceAtLeast(0.18f)
            paint.color = Color.argb(70, 32, 54, 48)
            canvas.drawOval(
                coin.x - coin.radius * 0.9f, coin.y + coin.radius * 0.72f,
                coin.x + coin.radius * 0.9f, coin.y + coin.radius * 1.12f, paint
            )
            paint.color = Color.rgb(205, 133, 27)
            canvas.drawOval(
                coin.x - coin.radius * squeeze, coin.y - coin.radius,
                coin.x + coin.radius * squeeze, coin.y + coin.radius, paint
            )
            paint.color = Color.rgb(255, 204, 54)
            canvas.drawOval(
                coin.x - coin.radius * 0.72f * squeeze, coin.y - coin.radius * 0.82f,
                coin.x + coin.radius * 0.72f * squeeze, coin.y + coin.radius * 0.82f, paint
            )
            paint.color = Color.rgb(255, 237, 139)
            canvas.drawCircle(coin.x - coin.radius * 0.24f, coin.y - coin.radius * 0.42f, 2.6f, paint)
            paint.color = Color.rgb(191, 119, 18)
            canvas.drawCircle(coin.x, coin.y, coin.radius * 0.28f, paint)
            paint.color = Color.rgb(255, 220, 91)
            canvas.drawCircle(coin.x, coin.y, coin.radius * 0.14f, paint)
        }
    }

    /** Original little forest courier mascot: teal hood, gold scarf, and charcoal gear. */
    private fun drawPlayer(canvas: Canvas) {
        val x = playerX
        val y = playerY
        paint.color = Color.argb(58, 24, 48, 36)
        canvas.drawOval(x - 31f, y + 5f, x + 31f, y + 14f, paint)

        // Boots and legs.
        paint.color = Color.rgb(39, 49, 59)
        canvas.drawRoundRect(x - 20f, y - 16f, x - 3f, y + 5f, 5f, 5f, paint)
        canvas.drawRoundRect(x + 3f, y - 16f, x + 20f, y + 5f, 5f, 5f, paint)
        paint.color = Color.rgb(80, 52, 40)
        canvas.drawRoundRect(x - 23f, y - 1f, x - 2f, y + 8f, 4f, 4f, paint)
        canvas.drawRoundRect(x + 2f, y - 1f, x + 23f, y + 8f, 4f, 4f, paint)

        // Teal jacket and sleeves.
        paint.color = Color.rgb(22, 111, 111)
        canvas.drawRoundRect(x - 23f, y - 48f, x + 23f, y - 13f, 9f, 9f, paint)
        canvas.drawRoundRect(x - 31f, y - 43f, x - 19f, y - 19f, 6f, 6f, paint)
        canvas.drawRoundRect(x + 19f, y - 43f, x + 31f, y - 19f, 6f, 6f, paint)
        paint.color = Color.rgb(74, 190, 160)
        canvas.drawRoundRect(x - 17f, y - 44f, x - 9f, y - 21f, 4f, 4f, paint)

        // Gold scarf is the mascot's signature detail.
        paint.color = Color.rgb(249, 191, 58)
        canvas.drawRoundRect(x - 17f, y - 48f, x + 17f, y - 39f, 4f, 4f, paint)
        canvas.drawRoundRect(x + 7f, y - 42f, x + 17f, y - 24f, 4f, 4f, paint)

        // Face, hair, and hood.
        paint.color = Color.rgb(50, 73, 71)
        canvas.drawRoundRect(x - 19f, y - 77f, x + 19f, y - 43f, 13f, 13f, paint)
        paint.color = Color.rgb(224, 163, 117)
        canvas.drawRoundRect(x - 13f, y - 69f, x + 13f, y - 45f, 8f, 8f, paint)
        paint.color = Color.rgb(45, 50, 46)
        canvas.drawRoundRect(x - 15f, y - 72f, x + 12f, y - 64f, 5f, 5f, paint)
        paint.color = Color.rgb(39, 47, 43)
        canvas.drawCircle(x - 5f, y - 57f, 2f, paint)
        canvas.drawCircle(x + 6f, y - 57f, 2f, paint)
        paint.color = Color.rgb(255, 226, 197)
        canvas.drawCircle(x - 8f, y - 63f, 2.3f, paint)

        // Backpack and a small gold buckle.
        paint.color = Color.rgb(136, 91, 49)
        canvas.drawRoundRect(x - 27f, y - 42f, x - 20f, y - 17f, 4f, 4f, paint)
        paint.color = Color.rgb(255, 221, 100)
        canvas.drawCircle(x, y - 32f, 3.2f, paint)
    }

    private fun drawHud(canvas: Canvas) {
        drawPill(canvas, 22f, 18f, 190f, 58f, Color.argb(220, 23, 49, 70))
        drawPill(canvas, 222f, 18f, 157f, 58f, Color.argb(220, 23, 49, 70))
        drawPill(canvas, 389f, 18f, 173f, 58f, Color.argb(220, 23, 49, 70))
        drawText(canvas, "COINS", 42f, 39f, 12f, Color.rgb(175, 224, 231), true)
        drawText(canvas, score.toString(), 42f, 63f, 24f, Color.WHITE, true)
        drawText(canvas, "LEVEL", 243f, 39f, 12f, Color.rgb(175, 224, 231), true)
        drawText(canvas, level.toString(), 243f, 63f, 24f, Color.WHITE, true)
        drawText(canvas, "BEST", 410f, 39f, 12f, Color.rgb(175, 224, 231), true)
        drawText(canvas, bestScore.toString(), 410f, 63f, 24f, Color.WHITE, true)
        drawPill(canvas, 786f, 18f, 92f, 48f, Color.rgb(176, 65, 60))
        drawText(canvas, "EXIT", 832f, 48f, 16f, Color.WHITE, true, center = true)

        // Level progress bar; each ten coins fills one complete level.
        drawPill(canvas, 598f, 30f, 164f, 18f, Color.argb(135, 23, 49, 70))
        val progress = (score % 10) / 10f
        paint.color = Color.rgb(255, 203, 70)
        canvas.drawRoundRect(602f, 34f, 602f + 156f * progress, 44f, 6f, 6f, paint)
    }

    private fun drawMenu(canvas: Canvas) {
        // Slight dim vignette behind the title card.
        paint.color = Color.argb(35, 18, 40, 56)
        canvas.drawRect(0f, 0f, worldW, worldH, paint)

        drawPill(canvas, 176f, 40f, 548f, 405f, Color.argb(226, 20, 49, 65))
        paint.color = Color.argb(90, 255, 255, 255)
        canvas.drawRoundRect(184f, 48f, 716f, 437f, 26f, 26f, paint)

        drawText(canvas, "COIN QUEST", 450f, 120f, 46f, Color.rgb(255, 211, 78), true, center = true)
        drawText(canvas, "THE LITTLE COURIER'S ADVENTURE", 450f, 151f, 15f, Color.WHITE, true, center = true)

        val oldX = playerX
        playerX = 450f
        drawPlayer(canvas)
        playerX = oldX
        drawCoinAt(canvas, 550f, 226f, 19f)
        drawCoinAt(canvas, 610f, 264f, 13f)
        drawCoinAt(canvas, 530f, 294f, 15f)

        drawText(canvas, "HOLD LEFT OR RIGHT TO MOVE", 450f, 315f, 16f, Color.rgb(226, 244, 241), true, center = true)
        drawText(canvas, "Collect 10 coins to reach the next, faster level.", 450f, 341f, 13f, Color.rgb(190, 218, 218), false, center = true)

        drawPill(canvas, 342f, 365f, 216f, 55f, Color.rgb(244, 177, 48))
        drawText(canvas, "START GAME", 450f, 400f, 20f, Color.rgb(46, 54, 49), true, center = true)
        drawText(canvas, "BEST SCORE  $bestScore", 450f, 432f, 12f, Color.rgb(231, 231, 207), true, center = true)
        drawPill(canvas, 790f, 18f, 88f, 46f, Color.rgb(176, 65, 60))
        drawText(canvas, "EXIT", 834f, 47f, 15f, Color.WHITE, true, center = true)
    }

    private fun drawGameOver(canvas: Canvas) {
        paint.color = Color.argb(135, 14, 33, 48)
        canvas.drawRect(0f, 0f, worldW, worldH, paint)
        drawPill(canvas, 242f, 85f, 416f, 325f, Color.rgb(24, 53, 69))
        drawText(canvas, "ADVENTURE PAUSED", 450f, 145f, 31f, Color.rgb(255, 211, 78), true, center = true)
        drawText(canvas, "Coins collected:  $score", 450f, 198f, 20f, Color.WHITE, true, center = true)
        drawText(canvas, "Best score:  $bestScore     •     Level:  $level", 450f, 232f, 15f, Color.rgb(198, 226, 221), false, center = true)
        drawPill(canvas, 342f, 270f, 216f, 56f, Color.rgb(244, 177, 48))
        drawText(canvas, "PLAY AGAIN", 450f, 306f, 19f, Color.rgb(46, 54, 49), true, center = true)
        drawPill(canvas, 385f, 340f, 130f, 43f, Color.rgb(176, 65, 60))
        drawText(canvas, "EXIT", 450f, 368f, 16f, Color.WHITE, true, center = true)
    }

    private fun drawCoinAt(canvas: Canvas, x: Float, y: Float, r: Float) {
        paint.color = Color.rgb(192, 119, 21)
        canvas.drawCircle(x, y, r, paint)
        paint.color = Color.rgb(255, 205, 57)
        canvas.drawCircle(x, y, r - 3f, paint)
        paint.color = Color.rgb(255, 239, 154)
        canvas.drawCircle(x - 4f, y - 5f, 3f, paint)
        paint.color = Color.rgb(193, 124, 19)
        canvas.drawCircle(x, y, r * 0.28f, paint)
    }

    private fun drawSparks(canvas: Canvas, dt: Float) {
        val iterator = sparks.iterator()
        while (iterator.hasNext()) {
            val spark = iterator.next()
            spark.life -= dt
            spark.x += spark.vx * dt
            spark.y += spark.vy * dt
            spark.vy += 170f * dt
            if (spark.life <= 0f) {
                iterator.remove()
            } else {
                paint.color = Color.argb((spark.life / 0.55f * 255f).toInt().coerceIn(0, 255), 255, 220, 93)
                canvas.drawCircle(spark.x, spark.y, 3.5f * spark.life / 0.55f, paint)
            }
        }
    }

    private fun drawPill(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        paint.color = Color.argb(42, 17, 34, 39)
        canvas.drawRoundRect(left, top + 4f, right, bottom + 4f, 15f, 15f, paint)
        paint.color = color
        canvas.drawRoundRect(left, top, right, bottom, 15f, 15f, paint)
    }

    private fun drawText(
        canvas: Canvas,
        text: String,
        x: Float,
        baseline: Float,
        size: Float,
        color: Int,
        bold: Boolean,
        center: Boolean = false
    ) {
        paint.color = color
        paint.textSize = size
        paint.typeface = if (bold) android.graphics.Typeface.create("sans-serif-rounded", android.graphics.Typeface.BOLD)
        else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        paint.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        paint.style = Paint.Style.FILL
        canvas.drawText(text, x, baseline, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = (event.x - offsetX) / scaleFactor
        val y = (event.y - offsetY) / scaleFactor

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN && x > 775f && y < 78f) {
                    requestExit()
                    moveDirection = 0f
                    return true
                }
                when (gameState) {
                    MENU -> {
                        if (event.actionMasked == MotionEvent.ACTION_DOWN && x in 325f..575f && y in 350f..435f) {
                            startGame()
                        }
                    }
                    PLAYING -> {
                        moveDirection = if (x < worldW / 2f) -1f else 1f
                    }
                    GAME_OVER -> {
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            if (x in 325f..575f && y in 255f..330f) startGame()
                            else if (x in 370f..530f && y in 330f..395f) requestExit()
                        }
                    }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                moveDirection = 0f
                invalidate()
                return true
            }
        }
        return true
    }

    companion object {
        private const val MENU = 0
        private const val PLAYING = 1
        private const val GAME_OVER = 2
    }
}
