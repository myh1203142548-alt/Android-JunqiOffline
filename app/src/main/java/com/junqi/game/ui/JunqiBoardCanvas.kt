package com.junqi.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import com.junqi.game.engine.AiDifficulty
import com.junqi.game.engine.Army
import com.junqi.game.engine.BoardPos
import com.junqi.game.engine.BoardTopology
import com.junqi.game.engine.CombatOutcome
import com.junqi.game.engine.GameMode
import com.junqi.game.engine.GamePhase
import com.junqi.game.engine.GameState
import com.junqi.game.engine.JunqiEngine
import com.junqi.game.engine.LandmineRule
import com.junqi.game.engine.Move
import com.junqi.game.engine.MoveGenerator
import com.junqi.game.engine.NodeType
import com.junqi.game.engine.OpponentType
import com.junqi.game.engine.Piece
import com.junqi.game.engine.PieceType
import com.junqi.game.engine.SetupFormations
import com.junqi.game.ui.theme.JunqiColors
import com.junqi.game.ui.theme.JunqiTheme
import com.junqi.game.viewmodel.AnimatingMoveState
import com.junqi.game.viewmodel.ClashEffectState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class BoardMetrics(
    val originX: Float,
    val originY: Float,
    val cellW: Float,
    val cellH: Float,
    val frontlineGap: Float,
    val flipped: Boolean = false
) {
    fun centerOf(pos: BoardPos): Offset {
        val vRow = if (flipped) BoardTopology.ROWS - 1 - pos.row else pos.row
        val vCol = if (flipped) BoardTopology.COLS - 1 - pos.col else pos.col
        val gap = if (vRow >= 6) frontlineGap else 0f
        return Offset(
            x = originX + (vCol + 0.5f) * cellW,
            y = originY + (vRow + 0.5f) * cellH + gap
        )
    }

    fun boardWidth(): Float = BoardTopology.COLS * cellW
    fun boardHeight(): Float = BoardTopology.ROWS * cellH + frontlineGap
}

@Composable
fun JunqiBoardCanvas(
    state: GameState,
    selectedPos: BoardPos?,
    legalDestinations: Map<BoardPos, Move>,
    animatingMove: AnimatingMoveState?,
    clashEffect: ClashEffectState?,
    onCellTapped: (BoardPos) -> Unit,
    modifier: Modifier = Modifier,
    flipBoardPerspective: Boolean = false,
    viewerArmyOverride: Army? = null
) {
    val textMeasurer = rememberTextMeasurer()
    var lastMetrics by remember { mutableStateOf<BoardMetrics?>(null) }

    val clashAnim = remember { Animatable(0f) }
    LaunchedEffect(clashEffect?.id) {
        if (clashEffect != null) {
            clashAnim.snapTo(0f)
            clashAnim.animateTo(1f, animationSpec = tween(durationMillis = 480))
        }
    }

    val viewerArmy = viewerArmyOverride ?: when {
        state.phase == GamePhase.SETUP_BLUE -> Army.BLUE
        state.phase == GamePhase.SETUP_RED -> Army.RED
        state.opponentType == OpponentType.LOCAL_2P && state.mode == GameMode.STANDARD_DARK -> state.currentTurn
        else -> state.humanArmy
    }

    val enemyFlagLocked = if (state.mode == GameMode.FLIP && state.flipArmiesAssigned) {
        !MoveGenerator.canCaptureFlag(state, viewerArmy.opponent())
    } else {
        false
    }

    val selectedSetupPiece = if (
        (state.phase == GamePhase.SETUP_RED || state.phase == GamePhase.SETUP_BLUE) && selectedPos != null
    ) {
        state.board[selectedPos]
    } else {
        null
    }

    val currentOnCellTapped by rememberUpdatedState(onCellTapped)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val metrics = lastMetrics ?: return@detectTapGestures
                    val hit = hitTestBoard(offset, metrics) ?: return@detectTapGestures
                    currentOnCellTapped(hit)
                }
            }
    ) {
        val metrics = computeMetrics(size, flipped = flipBoardPerspective)
        lastMetrics = metrics

        // 1. Parchment Board Backdrop
        drawBoardFrame(metrics)

        // 2. Frontline Mountain Boundary (山界)
        drawMountainFrontline(metrics, textMeasurer)

        // 3. Road & Railway Networks
        drawRoadAndRailEdges(metrics)

        // 4. Stations, Camps, Headquarters
        drawBoardNodes(metrics, textMeasurer)

        // 5. Last Move Highlight Brackets
        val lastEvent = state.lastEvent
        if (lastEvent != null && state.phase == GamePhase.PLAYING) {
            drawLastMoveHighlight(metrics, lastEvent.from, lastEvent.to)
        }

        // 6. Setup Phase Swap Guides
        if (selectedSetupPiece != null && selectedPos != null) {
            val activeArmy = selectedSetupPiece.army
            for ((pos, other) in state.board) {
                if (other.army == activeArmy && pos != selectedPos) {
                    val validSwap = SetupFormations.canSwapSetup(
                        activeArmy,
                        selectedPos,
                        selectedSetupPiece.type,
                        pos,
                        other.type
                    ) == null
                    if (validSwap) {
                        val c = metrics.centerOf(pos)
                        drawRoundRect(
                            color = JunqiColors.EmeraldTarget.copy(alpha = 0.5f),
                            topLeft = Offset(c.x - metrics.cellW * 0.45f, c.y - metrics.cellH * 0.42f),
                            size = Size(metrics.cellW * 0.90f, metrics.cellH * 0.84f),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = 2.2f)
                        )
                    }
                }
            }
        }

        // 7. Pieces
        val animatingOrigin = animatingMove?.path?.firstOrNull()
        for ((pos, piece) in state.board) {
            if (pos == animatingOrigin) continue
            val isSelected = pos == selectedPos
            val showFace = shouldShowPieceFace(state, piece, viewerArmy)
            val isLockedFlag = enemyFlagLocked && piece.army != viewerArmy && piece.type == PieceType.FLAG && piece.isFaceUp
            drawPiece(
                metrics = metrics,
                center = metrics.centerOf(pos),
                piece = piece,
                showFace = showFace,
                isSelected = isSelected,
                isLockedFlag = isLockedFlag,
                textMeasurer = textMeasurer
            )
        }

        // 8. Legal Move & Attack Targets
        for ((dest, _) in legalDestinations) {
            val c = metrics.centerOf(dest)
            val hasEnemy = state.board[dest] != null
            if (hasEnemy) {
                drawAttackTargetReticle(c, metrics.cellW * 0.46f, metrics.cellH * 0.43f)
            } else {
                drawCircle(
                    color = JunqiColors.EmeraldTarget.copy(alpha = 0.25f),
                    radius = min(metrics.cellW, metrics.cellH) * 0.25f,
                    center = c
                )
                drawCircle(
                    color = JunqiColors.EmeraldTarget,
                    radius = min(metrics.cellW, metrics.cellH) * 0.14f,
                    center = c
                )
            }
        }

        // 9. Animated Moving Piece
        if (animatingMove != null && animatingMove.path.size >= 2) {
            val interpCenter = interpolateAlongPath(metrics, animatingMove.path, animatingMove.progress)
            val showFace = shouldShowPieceFace(state, animatingMove.piece, viewerArmy)
            drawPiece(
                metrics = metrics,
                center = interpCenter,
                piece = animatingMove.piece,
                showFace = showFace,
                isSelected = true,
                isLockedFlag = false,
                textMeasurer = textMeasurer
            )
        }

        // 10. Clash Impact Effect
        if (clashEffect != null && clashAnim.value < 0.99f) {
            val c = metrics.centerOf(clashEffect.position)
            drawClashBurst(c, metrics.cellW, clashEffect.outcome, clashAnim.value)
        }
    }
}

private fun shouldShowPieceFace(state: GameState, piece: Piece, viewerArmy: Army): Boolean {
    if (!piece.isFaceUp) return false
    if (state.phase == GamePhase.GAME_OVER) return true
    if (state.mode != GameMode.STANDARD_DARK) return true
    return piece.army == viewerArmy || piece.isRevealedToOpponent
}

private fun computeMetrics(size: Size, flipped: Boolean): BoardMetrics {
    val padX = size.width * 0.03f
    val padY = size.height * 0.02f
    val availW = (size.width - 2f * padX).coerceAtLeast(100f)
    val availH = (size.height - 2f * padY).coerceAtLeast(100f)

    // 12 rows + 0.56 gap; piece station aspect ~ 1.48 : 1 (height = 0.675 * width)
    val aspect = 0.675f
    val gapRatio = 0.58f
    val effectiveRowUnits = BoardTopology.ROWS + gapRatio
    val cellW = min(availW / BoardTopology.COLS, availH / (effectiveRowUnits * aspect))
    val cellH = cellW * aspect
    val gap = cellH * gapRatio

    val totalW = BoardTopology.COLS * cellW
    val totalH = BoardTopology.ROWS * cellH + gap
    val originX = (size.width - totalW) / 2f
    val originY = (size.height - totalH) / 2f

    return BoardMetrics(originX, originY, cellW, cellH, gap, flipped)
}

private fun hitTestBoard(offset: Offset, metrics: BoardMetrics): BoardPos? {
    val relX = offset.x - metrics.originX
    val relY = offset.y - metrics.originY
    if (relX < -metrics.cellW * 0.25f || relX > metrics.boardWidth() + metrics.cellW * 0.25f) return null
    if (relY < -metrics.cellH * 0.25f || relY > metrics.boardHeight() + metrics.cellH * 0.25f) return null

    val vCol = (relX / metrics.cellW).toInt().coerceIn(0, BoardTopology.COLS - 1)
    val splitY = 6f * metrics.cellH + metrics.frontlineGap * 0.5f
    val vRow = if (relY < splitY) {
        (relY / metrics.cellH).toInt().coerceIn(0, 5)
    } else {
        ((relY - metrics.frontlineGap) / metrics.cellH).toInt().coerceIn(6, BoardTopology.ROWS - 1)
    }

    val logicalPos = BoardPos(
        row = if (metrics.flipped) BoardTopology.ROWS - 1 - vRow else vRow,
        col = if (metrics.flipped) BoardTopology.COLS - 1 - vCol else vCol
    )
    val center = metrics.centerOf(logicalPos)
    val dx = abs(offset.x - center.x)
    val dy = abs(offset.y - center.y)
    return if (dx <= metrics.cellW * 0.55f && dy <= metrics.cellH * 0.56f) {
        logicalPos
    } else {
        null
    }
}

private fun DrawScope.drawBoardFrame(metrics: BoardMetrics) {
    val margin = metrics.cellW * 0.16f
    val topLeft = Offset(metrics.originX - margin, metrics.originY - margin)
    val frameSize = Size(metrics.boardWidth() + margin * 2f, metrics.boardHeight() + margin * 2f)

    // Outer drop shadow
    drawRoundRect(
        color = Color(0x66000000),
        topLeft = Offset(topLeft.x + 4f, topLeft.y + 6f),
        size = frameSize,
        cornerRadius = CornerRadius(18f, 18f)
    )

    // Parchment surface
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(JunqiColors.Parchment, JunqiColors.ParchmentDark, JunqiColors.Parchment)
        ),
        topLeft = topLeft,
        size = frameSize,
        cornerRadius = CornerRadius(16f, 16f)
    )

    // Outer brass & inner ink border
    drawRoundRect(
        color = JunqiColors.BrassDark,
        topLeft = topLeft,
        size = frameSize,
        cornerRadius = CornerRadius(16f, 16f),
        style = Stroke(width = 3.5f)
    )
    drawRoundRect(
        color = JunqiColors.InkSepia.copy(alpha = 0.45f),
        topLeft = Offset(topLeft.x + 5f, topLeft.y + 5f),
        size = Size(frameSize.width - 10f, frameSize.height - 10f),
        cornerRadius = CornerRadius(12f, 12f),
        style = Stroke(width = 1.2f)
    )
}

private fun DrawScope.drawMountainFrontline(metrics: BoardMetrics, textMeasurer: TextMeasurer) {
    val bandTop = metrics.originY + 5.72f * metrics.cellH
    val bandHeight = metrics.frontlineGap + 0.56f * metrics.cellH
    val bandLeft = metrics.originX + metrics.cellW * 0.12f
    val bandWidth = metrics.boardWidth() - metrics.cellW * 0.24f

    drawRoundRect(
        color = Color(0x285B4A2F),
        topLeft = Offset(bandLeft, bandTop),
        size = Size(bandWidth, bandHeight),
        cornerRadius = CornerRadius(8f, 8f)
    )

    // Two Mountain Barriers at cols 1 and 3
    for (col in listOf(1, 3)) {
        val cx = metrics.originX + (col + 0.5f) * metrics.cellW
        val cy = metrics.originY + 6f * metrics.cellH + metrics.frontlineGap * 0.5f
        val peakW = metrics.cellW * 0.56f
        val peakH = metrics.frontlineGap * 0.58f

        val mountainPath = Path().apply {
            moveTo(cx - peakW * 0.5f, cy + peakH * 0.35f)
            lineTo(cx - peakW * 0.18f, cy - peakH * 0.38f)
            lineTo(cx + peakW * 0.04f, cy + peakH * 0.02f)
            lineTo(cx + peakW * 0.24f, cy - peakH * 0.28f)
            lineTo(cx + peakW * 0.5f, cy + peakH * 0.35f)
            close()
        }
        drawPath(mountainPath, color = Color(0xFF6B5B45).copy(alpha = 0.42f))
        drawPath(mountainPath, color = JunqiColors.InkSepia.copy(alpha = 0.7f), style = Stroke(width = 1.6f))

        val labelStyle = TextStyle(
            fontSize = (metrics.cellH * 0.22f).coerceIn(8f, 12f).sp,
            fontWeight = FontWeight.Bold,
            color = JunqiColors.InkSepia.copy(alpha = 0.75f)
        )
        val measured = textMeasurer.measure("山界", labelStyle)
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(cx - measured.size.width / 2f, cy - measured.size.height / 2f + peakH * 0.05f)
        )
    }
}

private fun DrawScope.drawRoadAndRailEdges(metrics: BoardMetrics) {
    val drawnRoads = mutableSetOf<Pair<BoardPos, BoardPos>>()
    val roadStroke = (metrics.cellW * 0.036f).coerceIn(1.8f, 3.2f)

    for (pos in BoardTopology.allPositions) {
        val p1 = metrics.centerOf(pos)
        for (neighbor in BoardTopology.roadNeighbors[pos].orEmpty()) {
            val key = if (pos.row < neighbor.row || (pos.row == neighbor.row && pos.col < neighbor.col)) {
                pos to neighbor
            } else {
                neighbor to pos
            }
            if (!drawnRoads.add(key)) continue
            val p2 = metrics.centerOf(neighbor)
            drawLine(
                color = JunqiColors.InkSepia.copy(alpha = 0.72f),
                start = p1,
                end = p2,
                strokeWidth = roadStroke,
                cap = StrokeCap.Round
            )
        }
    }

    val drawnRails = mutableSetOf<Pair<BoardPos, BoardPos>>()
    val railBaseWidth = (metrics.cellW * 0.092f).coerceIn(4.5f, 8f)
    val railDashWidth = (railBaseWidth * 0.52f).coerceIn(2.2f, 4.2f)
    val dashLen = (metrics.cellW * 0.14f).coerceIn(7f, 14f)

    for (pos in BoardTopology.allPositions) {
        val p1 = metrics.centerOf(pos)
        for (neighbor in BoardTopology.railwayNeighbors[pos].orEmpty()) {
            val key = if (pos.row < neighbor.row || (pos.row == neighbor.row && pos.col < neighbor.col)) {
                pos to neighbor
            } else {
                neighbor to pos
            }
            if (!drawnRails.add(key)) continue
            val p2 = metrics.centerOf(neighbor)
            // Dark iron rail base
            drawLine(
                color = JunqiColors.RailSteel,
                start = p1,
                end = p2,
                strokeWidth = railBaseWidth,
                cap = StrokeCap.Round
            )
            // Crisp alternating white sleepers
            drawLine(
                color = Color(0xFFF4EFE0),
                start = p1,
                end = p2,
                strokeWidth = railDashWidth,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, dashLen), 0f)
            )
        }
    }
}

private fun DrawScope.drawBoardNodes(metrics: BoardMetrics, textMeasurer: TextMeasurer) {
    val labelSizeSp = (metrics.cellH * 0.22f).coerceIn(8f, 12f).sp
    for (pos in BoardTopology.allPositions) {
        val c = metrics.centerOf(pos)
        when (BoardTopology.nodeType(pos)) {
            NodeType.STATION -> {
                val w = metrics.cellW * 0.72f
                val h = metrics.cellH * 0.64f
                val topLeft = Offset(c.x - w / 2f, c.y - h / 2f)
                drawRoundRect(
                    color = Color(0xFFF7EEDB),
                    topLeft = topLeft,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = JunqiColors.InkSepia.copy(alpha = 0.65f),
                    topLeft = topLeft,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = 1.6f)
                )
            }
            NodeType.CAMP -> {
                val radius = min(metrics.cellW, metrics.cellH) * 0.42f
                drawCircle(
                    color = Color(0xFFE7D8B6),
                    radius = radius,
                    center = c
                )
                drawCircle(
                    color = JunqiColors.InkSepia.copy(alpha = 0.75f),
                    radius = radius,
                    center = c,
                    style = Stroke(width = 2.0f)
                )
                drawCircle(
                    color = JunqiColors.InkSepia.copy(alpha = 0.4f),
                    radius = radius * 0.78f,
                    center = c,
                    style = Stroke(width = 1.2f)
                )
                val measured = textMeasurer.measure(
                    "行营",
                    TextStyle(
                        fontSize = labelSizeSp,
                        fontWeight = FontWeight.SemiBold,
                        color = JunqiColors.InkSepia.copy(alpha = 0.55f)
                    )
                )
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(c.x - measured.size.width / 2f, c.y - measured.size.height / 2f)
                )
            }
            NodeType.HEADQUARTERS -> {
                val w = metrics.cellW * 0.80f
                val h = metrics.cellH * 0.72f
                val topLeft = Offset(c.x - w / 2f, c.y - h / 2f)
                drawRoundRect(
                    color = Color(0xFFE3C88B),
                    topLeft = topLeft,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = JunqiColors.BrassDark,
                    topLeft = topLeft,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = Stroke(width = 2.4f)
                )
                val measured = textMeasurer.measure(
                    "大本营",
                    TextStyle(
                        fontSize = (metrics.cellH * 0.19f).coerceIn(7.5f, 11f).sp,
                        fontWeight = FontWeight.Bold,
                        color = JunqiColors.InkSepia.copy(alpha = 0.7f)
                    )
                )
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(c.x - measured.size.width / 2f, c.y - measured.size.height / 2f)
                )
            }
        }
    }
}

private fun DrawScope.drawLastMoveHighlight(metrics: BoardMetrics, from: BoardPos, to: BoardPos) {
    for (pos in listOf(from, to)) {
        val c = metrics.centerOf(pos)
        val w = metrics.cellW * 0.90f
        val h = metrics.cellH * 0.84f
        drawRoundRect(
            color = JunqiColors.AmberHighlight.copy(alpha = 0.6f),
            topLeft = Offset(c.x - w / 2f, c.y - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = 2.4f)
        )
    }
}

private fun DrawScope.drawPiece(
    metrics: BoardMetrics,
    center: Offset,
    piece: Piece,
    showFace: Boolean,
    isSelected: Boolean,
    isLockedFlag: Boolean,
    textMeasurer: TextMeasurer
) {
    val lift = if (isSelected) -metrics.cellH * 0.08f else 0f
    val c = Offset(center.x, center.y + lift)
    val w = metrics.cellW * 0.84f
    val h = metrics.cellH * 0.76f
    val topLeft = Offset(c.x - w / 2f, c.y - h / 2f)

    // Drop shadow
    drawRoundRect(
        color = Color(if (isSelected) 0x88000000 else 0x55000000),
        topLeft = Offset(topLeft.x + 2f, topLeft.y + if (isSelected) 6f else 3f),
        size = Size(w, h),
        cornerRadius = CornerRadius(7f, 7f)
    )

    val (topColor, bottomColor) = when {
        !piece.isFaceUp -> JunqiColors.HiddenTile to JunqiColors.HiddenTileDeep
        piece.army == Army.RED -> JunqiColors.RedArmy to JunqiColors.RedArmyDeep
        else -> JunqiColors.BlueArmy to JunqiColors.BlueArmyDeep
    }

    drawRoundRect(
        brush = Brush.verticalGradient(listOf(topColor, bottomColor)),
        topLeft = topLeft,
        size = Size(w, h),
        cornerRadius = CornerRadius(7f, 7f)
    )

    val isSpecialGold = showFace && (piece.type == PieceType.MARSHAL || piece.type == PieceType.FLAG)
    val borderColor = when {
        isSelected -> JunqiColors.BrassLight
        isSpecialGold -> JunqiColors.BrassGold
        !piece.isFaceUp -> Color(0xFF93A888)
        else -> Color(0xFFEBDDC0).copy(alpha = 0.75f)
    }
    val borderWidth = if (isSelected) 3.2f else if (isSpecialGold) 2.2f else 1.5f

    drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = Size(w, h),
        cornerRadius = CornerRadius(7f, 7f),
        style = Stroke(width = borderWidth)
    )

    // Inner bevel frame
    drawRoundRect(
        color = Color.White.copy(alpha = 0.16f),
        topLeft = Offset(topLeft.x + 3f, topLeft.y + 3f),
        size = Size(w - 6f, h - 6f),
        cornerRadius = CornerRadius(5f, 5f),
        style = Stroke(width = 1f)
    )

    if (!piece.isFaceUp) {
        // Unflipped tile emblem in FLIP mode
        drawCircle(
            color = JunqiColors.BrassGold.copy(alpha = 0.35f),
            radius = min(w, h) * 0.28f,
            center = c,
            style = Stroke(width = 1.6f)
        )
        drawFivePointStar(
            center = c,
            outerRadius = min(w, h) * 0.18f,
            color = JunqiColors.BrassLight.copy(alpha = 0.75f)
        )
        return
    }

    if (!showFace) {
        // Hidden enemy piece in STANDARD_DARK
        drawFivePointStar(
            center = c,
            outerRadius = min(w, h) * 0.27f,
            color = JunqiColors.BrassLight.copy(alpha = 0.85f)
        )
        return
    }

    // Face-up piece text
    val textColor = when (piece.type) {
        PieceType.FLAG, PieceType.MARSHAL -> JunqiColors.BrassLight
        PieceType.BOMB -> Color(0xFFFFD8A8)
        else -> Color(0xFFFAF6EC)
    }
    val fontSizeSp = (h * 0.26f).coerceIn(10f, 16f).sp
    val textLayout = textMeasurer.measure(
        text = piece.type.displayName,
        style = TextStyle(
            fontSize = fontSizeSp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            letterSpacing = 0.8.sp
        ),
        constraints = androidx.compose.ui.unit.Constraints(
            maxWidth = (w * 0.92f).toInt().coerceAtLeast(10),
            maxHeight = h.toInt().coerceAtLeast(10)
        )
    )
    drawText(
        textLayoutResult = textLayout,
        topLeft = Offset(
            c.x - textLayout.size.width / 2f,
            c.y - textLayout.size.height / 2f
        )
    )

    if (isLockedFlag) {
        val badgeRadius = min(w, h) * 0.18f
        val badgeCenter = Offset(topLeft.x + w - badgeRadius * 1.1f, topLeft.y + badgeRadius * 1.1f)
        drawCircle(color = Color(0xDD1F2937), radius = badgeRadius, center = badgeCenter)
        drawCircle(color = JunqiColors.BrassGold, radius = badgeRadius, center = badgeCenter, style = Stroke(1.2f))
        val lockText = textMeasurer.measure(
            "雷",
            TextStyle(
                fontSize = (badgeRadius * 0.72f).coerceIn(6f, 10f).sp,
                fontWeight = FontWeight.Bold,
                color = JunqiColors.BrassLight
            )
        )
        drawText(
            textLayoutResult = lockText,
            topLeft = Offset(badgeCenter.x - lockText.size.width / 2f, badgeCenter.y - lockText.size.height / 2f)
        )
    }
}

private fun DrawScope.drawFivePointStar(center: Offset, outerRadius: Float, color: Color) {
    val innerRadius = outerRadius * 0.42f
    val path = Path()
    for (i in 0 until 10) {
        val angle = -PI / 2.0 + i * PI / 5.0
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color)
}

private fun DrawScope.drawAttackTargetReticle(center: Offset, halfW: Float, halfH: Float) {
    val stroke = 4.5f
    val c = JunqiColors.CrimsonTarget
    val arm = min(halfW, halfH) * 0.46f
    val left = center.x - halfW
    val right = center.x + halfW
    val top = center.y - halfH
    val bottom = center.y + halfH

    drawRoundRect(
        color = c.copy(alpha = 0.22f),
        topLeft = Offset(left + 3f, top + 3f),
        size = Size((halfW - 3f) * 2f, (halfH - 3f) * 2f),
        cornerRadius = CornerRadius(7f, 7f)
    )

    // 4 corner brackets
    drawLine(c, Offset(left, top + arm), Offset(left, top), stroke)
    drawLine(c, Offset(left, top), Offset(left + arm, top), stroke)

    drawLine(c, Offset(right - arm, top), Offset(right, top), stroke)
    drawLine(c, Offset(right, top), Offset(right, top + arm), stroke)

    drawLine(c, Offset(left, bottom - arm), Offset(left, bottom), stroke)
    drawLine(c, Offset(left, bottom), Offset(left + arm, bottom), stroke)

    drawLine(c, Offset(right - arm, bottom), Offset(right, bottom), stroke)
    drawLine(c, Offset(right, bottom), Offset(right, bottom - arm), stroke)
}

private fun DrawScope.drawClashBurst(
    center: Offset,
    cellW: Float,
    outcome: CombatOutcome,
    progress: Float
) {
    val alpha = (1f - progress).coerceIn(0f, 1f)
    val baseColor = when (outcome) {
        CombatOutcome.MUTUAL_DESTRUCTION -> Color(0xFFFF7A29)
        CombatOutcome.CAPTURE_FLAG -> JunqiColors.BrassLight
        CombatOutcome.ATTACKER_WINS -> JunqiColors.EmeraldTarget
        CombatOutcome.DEFENDER_WINS -> JunqiColors.CrimsonTarget
        CombatOutcome.MOVE_ONLY -> Color.White
    }
    val radius = cellW * (0.25f + 0.55f * progress)
    drawCircle(
        color = baseColor.copy(alpha = alpha * 0.75f),
        radius = radius,
        center = center,
        style = Stroke(width = 4f * (1f - progress * 0.5f))
    )
    for (i in 0 until 8) {
        val angle = i * PI / 4.0
        val rStart = radius * 0.45f
        val rEnd = radius * 1.15f
        drawLine(
            color = baseColor.copy(alpha = alpha),
            start = Offset(center.x + (rStart * cos(angle)).toFloat(), center.y + (rStart * sin(angle)).toFloat()),
            end = Offset(center.x + (rEnd * cos(angle)).toFloat(), center.y + (rEnd * sin(angle)).toFloat()),
            strokeWidth = 2.6f,
            cap = StrokeCap.Round
        )
    }
}

private fun interpolateAlongPath(
    metrics: BoardMetrics,
    path: List<BoardPos>,
    progress: Float
): Offset {
    if (path.size <= 1) return metrics.centerOf(path.first())
    val segments = path.size - 1
    val scaled = progress.coerceIn(0f, 1f) * segments
    val idx = scaled.toInt().coerceIn(0, segments - 1)
    val localT = scaled - idx
    val p1 = metrics.centerOf(path[idx])
    val p2 = metrics.centerOf(path[idx + 1])
    return Offset(
        x = p1.x + (p2.x - p1.x) * localT,
        y = p1.y + (p2.y - p1.y) * localT
    )
}

@Preview(showBackground = true, widthDp = 380, heightDp = 640)
@Composable
private fun JunqiBoardCanvasPreview() {
    JunqiTheme {
        val previewState = JunqiEngine.createStandardGame(
            mode = GameMode.STANDARD_DARK,
            opponentType = OpponentType.AI,
            aiDifficulty = AiDifficulty.MEDIUM,
            landmineRule = LandmineRule.MINE_SURVIVES
        )
        JunqiBoardCanvas(
            state = previewState,
            selectedPos = BoardPos(7, 0),
            legalDestinations = emptyMap(),
            animatingMove = null,
            clashEffect = null,
            onCellTapped = {}
        )
    }
}
