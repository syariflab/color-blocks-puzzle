package com.syariflab.colorblockspuzzle

import android.app.Activity
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.min
import kotlin.random.Random

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(12, 16, 27)
        window.navigationBarColor = android.graphics.Color.rgb(12, 16, 27)
        window.decorView.systemUiVisibility = 0
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        setContentView(GameView())
    }

    inner class GameView : View(this) {
        private val prefs = getSharedPreferences("color_blocks_save", MODE_PRIVATE)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bg = 0xFF0C101B.toInt()
        private val panel = 0xFF171E2D.toInt()
        private val muted = 0xFF8994A8.toInt()
        private val white = 0xFFF4F6FA.toInt()
        private val accent = 0xFF7C9CFF.toInt()
        private val palette = intArrayOf(0xFFEF5350.toInt(),0xFF4385F5.toInt(),0xFF35B878.toInt(),0xFFF2C94C.toInt(),0xFF9B72E8.toInt(),0xFFFF914D.toInt(),0xFF32C5D2.toInt(),0xFFEC75B7.toInt())
        private var screen = "home"
        private var level = prefs.getInt("level", 1).coerceAtLeast(1)
        private var unlocked = prefs.getInt("unlocked", 1).coerceAtLeast(1)
        private var board: MutableList<MutableList<Int>> = mutableListOf()
        private var initial: List<List<Int>> = emptyList()
        private val history = mutableListOf<List<List<Int>>>()
        private var selected = -1
        private var moves = 0
        private var totalMoves = prefs.getInt("total_moves", prefs.getInt("moves", 0)).coerceAtLeast(0)
        private var totalPlayMs = prefs.getLong("total_play_ms", 0L).coerceAtLeast(0L)
        private var levelStartedAt = prefs.getLong("level_started_at", System.currentTimeMillis())
        private var levelCompletionRecorded = prefs.getBoolean("level_completion_recorded", false)
        private var dark = prefs.getBoolean("dark", true)
        private var sound = prefs.getBoolean("sound", false)
        private var dragStart = -1
        private var dragX = 0f
        private var dragY = 0f
        private var dragging = false
        private var winShown = false
        private var animatingSlot = -1
        private var moveProgress = 1f
        private var moveAnimator: ValueAnimator? = null
        private var touchDownX = 0f
        private var touchDownY = 0f
        private val activeTracks = mutableSetOf<AudioTrack>()
        private val slotRects = mutableListOf<RectF>()
        private val buttonRects = mutableMapOf<String, RectF>()
        private val boardViewport = RectF()
        private var gameScrollOffset = 0f
        private var gameBoardTouch = false
        private var gameScrolling = false
        private var gameLastTouchY = 0f
        private var scale = 1f
        private var logicalW = 400f
        private var logicalH = 800f
        private var levelsScrollOffset = 0f
        private var lastTouchY = 0f
        private var levelScrolling = false

        init {
            loadSavedBoard()

        }

        private fun playWood(kind: String) {
            if (!sound) return
            val sampleRate = 22050
            val duration = if (kind == "win") 0.48 else if (kind == "move") 0.22 else 0.16
            val count = (sampleRate * duration).toInt()
            val pcm = ShortArray(count)
            val base = when (kind) {
                "select" -> 245.0
                "move" -> 165.0
                "invalid" -> 115.0
                "undo" -> 205.0
                "win" -> 290.0
                else -> 220.0
            }
            val decay = if (kind == "win") 0.19 else if (kind == "move") 0.075 else 0.085
            var seed = System.nanoTime()
            for (i in 0 until count) {
                val t = i.toDouble() / sampleRate
                seed = seed xor (seed shl 13)
                seed = seed xor (seed ushr 7)
                seed = seed xor (seed shl 17)
                val noise = ((seed and 0xFFFF).toDouble() / 32767.5) - 1.0
                val envelope = kotlin.math.exp(-t / decay)
                val attack = 1.0 - kotlin.math.exp(-t * 900.0)
                val body = kotlin.math.sin(2.0 * Math.PI * base * t) * 0.52 +
                    kotlin.math.sin(2.0 * Math.PI * base * 1.73 * t + 0.4) * 0.27 +
                    kotlin.math.sin(2.0 * Math.PI * base * 2.41 * t + 1.1) * 0.13 +
                    kotlin.math.sin(2.0 * Math.PI * 82.0 * t) * 0.18
                val transient = noise * kotlin.math.exp(-t / 0.009) * 0.16
                pcm[i] = ((body * envelope + transient) * attack * 10500.0)
                    .coerceIn(-32767.0, 32767.0).toInt().toShort()
            }
            try {
                val track = AudioTrack(AudioManager.STREAM_MUSIC, sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    pcm.size * 2, AudioTrack.MODE_STATIC)
                synchronized(activeTracks) { activeTracks.add(track) }
                track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(player: AudioTrack) {
                        try { player.release() } catch (_: Exception) {}
                        synchronized(activeTracks) { activeTracks.remove(player) }
                    }
                    override fun onPeriodicNotification(player: AudioTrack) {}
                })
                track.write(pcm, 0, pcm.size)
                track.setNotificationMarkerPosition(pcm.size)
                track.play()
            } catch (_: Exception) {}
        }

        private fun animateMove(slot: Int) {
            moveAnimator?.cancel()
            animatingSlot = slot
            moveProgress = 0f
            moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 170L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    moveProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            moveAnimator?.cancel()
            synchronized(activeTracks) {
                activeTracks.forEach { try { it.stop(); it.release() } catch (_: Exception) {} }
                activeTracks.clear()
            }
            super.onDetachedFromWindow()
        }

        private fun colorBg() = if (dark) bg else 0xFFF1F3F7.toInt()
        private fun colorPanel() = if (dark) panel else 0xFFFFFFFF.toInt()
        private fun colorText() = if (dark) white else 0xFF202638.toInt()
        private fun colorMuted() = if (dark) muted else 0xFF687287.toInt()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            scale = resources.displayMetrics.density
            logicalW = width / scale
            logicalH = height / scale
            canvas.save()
            canvas.scale(scale, scale)
            canvas.drawColor(colorBg())
            buttonRects.clear()
            when (screen) {
                "home" -> drawHome(canvas)
                "game" -> drawGame(canvas)
                "pause" -> { drawGame(canvas); drawOverlay(canvas, "PAUSED", listOf("Resume","Restart","Home")) }
                "win" -> { drawGame(canvas); drawOverlay(canvas, "LEVEL COMPLETE", listOf("Next Level","Replay","Home")) }
                "final" -> drawFinal(canvas)
                "levels" -> drawLevels(canvas)
                "settings" -> drawSettings(canvas)
            }
            canvas.restore()
        }

        private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
            p.color = color; p.textSize = size; p.typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL); p.textAlign = align
            p.style = Paint.Style.FILL; c.drawText(s, x, y, p)
        }
        private fun round(c: Canvas, r: RectF, color: Int, radius: Float = 16f, stroke: Int? = null) {
            p.color = color; p.style = Paint.Style.FILL; c.drawRoundRect(r, radius, radius, p)
            if (stroke != null) { p.color = stroke; p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f; c.drawRoundRect(r, radius, radius, p); p.style = Paint.Style.FILL }
        }
        private fun button(c: Canvas, id: String, label: String, x: Float, y: Float, w: Float, h: Float, primary: Boolean = false) {
            val r = RectF(x,y,x+w,y+h); buttonRects[id] = r
            round(c,r, if(primary) accent else colorPanel(),14f, if(primary) null else if(dark) 0xFF293449.toInt() else 0xFFDCE1EA.toInt())
            text(c,label,x+w/2,y+h/2+5,14f,if(primary) 0xFF10182A.toInt() else colorText(),true,Paint.Align.CENTER)
        }
        private fun drawHome(c: Canvas) {
            text(c,"COLOR",logicalW/2,logicalH*0.23f,18f,accent,true,Paint.Align.CENTER)
            text(c,"BLOCKS",logicalW/2,logicalH*0.23f+48,42f,colorText(),true,Paint.Align.CENTER)
            text(c,"PUZZLE",logicalW/2,logicalH*0.23f+78,13f,colorMuted(),true,Paint.Align.CENTER)
            drawMiniBlocks(c,logicalW/2,logicalH*0.43f)
            button(c,"play","PLAY",logicalW*0.15f,logicalH*0.58f,logicalW*0.7f,54f,true)
            button(c,"levels","LEVELS",logicalW*0.15f,logicalH*0.58f+68,logicalW*0.7f,48f)
            button(c,"settings","SETTINGS",logicalW*0.15f,logicalH*0.58f+128,logicalW*0.7f,48f)
            text(c,"OFFLINE  •  NO ADS",logicalW/2,logicalH-34,11f,colorMuted(),true,Paint.Align.CENTER)
        }
        private fun drawMiniBlocks(c: Canvas,cx:Float,cy:Float) {
            val cols = palette.take(4)
            for (i in 0..3) { val x=cx-88+i*46; val y=cy+(i%2)*10
                round(c,RectF(x,y,x+38,y+38),cols[i],9f)
                round(c,RectF(x+7,y+7,x+31,y+31),0x22FFFFFF,5f)
            }
        }
        private fun drawGame(c: Canvas) {
            text(c,"COLOR BLOCKS",20f,36f,13f,accent,true)
            text(c,"LEVEL $level",logicalW/2,78f,23f,colorText(),true,Paint.Align.CENTER)
            text(c,difficultyName(level),logicalW/2,119f,10f,accent,true,Paint.Align.CENTER)
            text(c,"$moves MOVES",logicalW/2,101f,11f,colorMuted(),true,Paint.Align.CENTER)
            button(c,"pause","Ⅱ",logicalW-64f,18f,44f,38f)

            // The action bar stays fixed while the board scrolls independently.
            val controlsY=logicalH-112f
            val controlGap=18f
            val buttonW=(logicalW-40f-controlGap)/2f
            button(c,"undo","UNDO",20f,controlsY,buttonW,48f)
            button(c,"restart","RESTART",20f+buttonW+controlGap,controlsY,buttonW,48f)
            text(c,"Tap a stack, then tap a destination  •  Drag also works",
                logicalW/2,logicalH-30f,10f,colorMuted(),false,Paint.Align.CENTER)

            val count=board.size.coerceAtLeast(1)
            val gap=10f
            val columns=(((logicalW-36f+gap)/(58f+gap)).toInt()).coerceAtLeast(3)
            val rows=(count+columns-1)/columns
            val slotW=((logicalW-36f-gap*(columns-1))/columns).coerceAtLeast(48f)
            val blockH=26f
            val slotH=capacityForLevel(level)*blockH+16f
            val rowGap=22f
            val contentHeight=rows*slotH+(rows-1)*rowGap
            val viewportTop=132f
            val viewportBottom=(controlsY-18f).coerceAtLeast(viewportTop+80f)
            boardViewport.set(12f,viewportTop,logicalW-12f,viewportBottom)
            val maxScroll=(contentHeight-boardViewport.height()).coerceAtLeast(0f)
            gameScrollOffset=gameScrollOffset.coerceIn(0f,maxScroll)
            // Center the complete board vertically whenever it fits.
            // When it exceeds the viewport, start at the top and allow scrolling.
            val contentTop=if(maxScroll<=0f)
                viewportTop+(boardViewport.height()-contentHeight)/2f
            else viewportTop-gameScrollOffset

            slotRects.clear()
            c.save()
            c.clipRect(boardViewport)
            for(i in board.indices) {
                val row=i/columns
                val col=i%columns
                val firstIndex=row*columns
                val itemsInRow=min(columns,board.size-firstIndex)
                val rowWidth=itemsInRow*slotW+(itemsInRow-1)*gap
                val rowStartX=(logicalW-rowWidth)/2f
                val x=rowStartX+col*(slotW+gap)
                val y=contentTop+row*(slotH+rowGap)
                val r=RectF(x,y,x+slotW,y+slotH)
                slotRects.add(r)
                round(c,r,if(selected==i) (if(dark) 0xFF263858.toInt() else 0xFFDCE7FF.toInt()) else colorPanel(),
                    12f,if(selected==i) accent else if(dark) 0xFF2A3549.toInt() else 0xFFD8DEE8.toInt())
                val stack=board[i]
                for(j in stack.indices) {
                    val baseY=y+slotH-8f-(j+1)*blockH
                    val lift=if(i==animatingSlot) (1f-moveProgress)*5f else 0f
                    val block=RectF(x+5f,baseY+3f-lift,x+slotW-5f,baseY+blockH-2f-lift)
                    p.alpha=if(i==animatingSlot) (150+105*moveProgress).toInt() else 255
                    round(c,block,palette[stack[j]%palette.size],6f)
                    p.color=0x28FFFFFF
                    p.style=Paint.Style.STROKE
                    p.strokeWidth=1f
                    c.drawRoundRect(block,6f,6f,p)
                    p.style=Paint.Style.FILL
                    p.alpha=255
                }
                if(stack.isEmpty()) text(c,"+",x+slotW/2,y+slotH/2+5,20f,colorMuted(),false,Paint.Align.CENTER)
            }
            c.restore()

            if(contentHeight>boardViewport.height()) {
                val track=RectF(logicalW-7f,boardViewport.top,logicalW-4f,boardViewport.bottom)
                round(c,track,if(dark) 0xFF293449.toInt() else 0xFFDCE1EA.toInt(),3f)
                val thumbH=(boardViewport.height()*boardViewport.height()/contentHeight).coerceAtLeast(34f)
                val travel=boardViewport.height()-thumbH
                val thumbY=boardViewport.top+(if(maxScroll>0f) gameScrollOffset/maxScroll else 0f)*travel
                round(c,RectF(track.left,thumbY,track.right,thumbY+thumbH),accent,3f)
            }
            if(dragging && dragStart in board.indices)
                drawFloating(c,dragX,dragY,board[dragStart].lastOrNull())
        }
        private fun drawFloating(c:Canvas,x:Float,y:Float,col:Int?) { if(col==null)return; round(c,RectF(x-22,y-22,x+22,y+22),palette[col%palette.size],8f) }
        private fun drawOverlay(c:Canvas,title:String,labels:List<String>) {
            p.color=0xB9000000.toInt(); c.drawRect(0f,0f,logicalW,logicalH,p)
            val w=logicalW-52f; val h=250f; val x=26f; val y=(logicalH-h)/2f
            round(c,RectF(x,y,x+w,y+h),colorPanel(),22f)
            text(c,title,logicalW/2,y+48,20f,colorText(),true,Paint.Align.CENTER)
            labels.forEachIndexed { i,s -> button(c,"overlay$i",s,x+22,y+75+i*55,w-44,44f,i==0) }
        }
        private fun drawLevels(c:Canvas) {
            text(c,"SELECT LEVEL",logicalW/2,58f,22f,colorText(),true,Paint.Align.CENTER)
            button(c,"back","BACK",18f,18f,66f,36f)
            val cols=4
            val cell=(logicalW-52f)/4
            val totalRows=(min(unlocked,100)+cols-1)/cols
            val contentHeight=100f+totalRows*62f
            val maxScroll=(contentHeight-(logicalH-24f)).coerceAtLeast(0f)
            levelsScrollOffset=levelsScrollOffset.coerceIn(0f,maxScroll)
            c.save()
            c.clipRect(0f,82f,logicalW,logicalH-12f)
            for(i in 1..min(unlocked,100)) {
                val n=i-1
                val x=18f+(n%cols)*cell
                val y=100f+(n/cols)*62f-levelsScrollOffset
                if(y+48f<82f || y>logicalH-12f) continue
                val r=RectF(x,y,x+cell-8,y+48)
                round(c,r,if(i==level) accent else colorPanel(),10f)
                text(c,i.toString(),r.centerX(),r.centerY()+5,14f,if(i==level) 0xFF10182A.toInt() else colorText(),true,Paint.Align.CENTER)
                buttonRects["level$i"]=r
            }
            c.restore()
        }
        private fun drawSettings(c:Canvas) {
            text(c,"SETTINGS",logicalW/2,70f,24f,colorText(),true,Paint.Align.CENTER)
            button(c,"back","BACK",18f,18f,66f,36f)
            button(c,"theme","THEME: "+if(dark)"DARK" else "LIGHT",30f,150f,logicalW-60,54f)
            button(c,"sound","SOUND: "+if(sound)"ON" else "OFF",30f,220f,logicalW-60,54f)
            button(c,"reset","RESET PROGRESS",30f,310f,logicalW-60,54f)
            text(c,"No ads. No account. No internet required.",logicalW/2,logicalH-50,11f,colorMuted(),false,Paint.Align.CENTER)
        }
        private fun drawOverlayDummy() {}

        // Capacity and color count deliberately vary inside each difficulty band.
        // This prevents every level in a stage from sharing one identical board profile.
        private fun capacityForLevel(n:Int):Int = when(n) {
            in 1..20 -> 4
            in 21..40 -> 5
            in 41..60 -> if(n%3==0) 6 else 5
            in 61..80 -> if(n%5==0) 5 else 6
            else -> if(n%7==0) 5 else 6
        }

        private fun colorsForLevel(n:Int):Int = when(n) {
            in 1..5 -> 2
            in 6..20 -> 3
            in 21..30 -> if(n%3==0) 4 else 3
            in 31..40 -> if(n%4==0) 5 else 4
            in 41..50 -> if(n%3==0) 5 else 4
            in 51..60 -> if(n%3==0) 6 else 5
            in 61..70 -> if(n%4==0) 6 else 5
            in 71..80 -> if(n%3==0) 7 else 6
            in 81..90 -> if(n%3==0) 7 else 6
            else -> if(n%4==0) 8 else 7
        }

        private fun difficultyName(n:Int):String = when(n) {
            in 1..20 -> "EASY"
            in 21..40 -> "MEDIUM"
            in 41..60 -> "HARD"
            in 61..80 -> "VERY HARD"
            in 81..99 -> "EXTREME"
            else -> "FINAL CHALLENGE"
        }

        private fun formatDuration(ms:Long):String {
            val seconds=ms.coerceAtLeast(0L)/1000L
            val hours=seconds/3600L
            val minutes=(seconds%3600L)/60L
            val secs=seconds%60L
            return if(hours>0) "%02d:%02d:%02d".format(hours,minutes,secs)
                else "%02d:%02d".format(minutes,secs)
        }

        private fun completeCurrentLevel() {
            if(levelCompletionRecorded) return
            totalPlayMs+=(System.currentTimeMillis()-levelStartedAt).coerceAtLeast(0L)
            levelCompletionRecorded=true
            save()
        }

        private fun drawFinal(c:Canvas) {
            text(c,"COLOR BLOCKS",logicalW/2,logicalH*0.17f,14f,accent,true,Paint.Align.CENTER)
            text(c,"GAME",logicalW/2,logicalH*0.25f,27f,colorText(),true,Paint.Align.CENTER)
            text(c,"COMPLETED",logicalW/2,logicalH*0.25f+38f,27f,colorText(),true,Paint.Align.CENTER)
            text(c,"You conquered all 100 levels.",logicalW/2,logicalH*0.25f+76f,13f,colorMuted(),false,Paint.Align.CENTER)
            val card=RectF(28f,logicalH*0.43f,logicalW-28f,logicalH*0.61f)
            round(c,card,colorPanel(),18f,if(dark) 0xFF293449.toInt() else 0xFFDCE1EA.toInt())
            text(c,"TOTAL MOVES",logicalW/2,card.top+34f,11f,colorMuted(),true,Paint.Align.CENTER)
            text(c,totalMoves.toString(),logicalW/2,card.top+68f,25f,colorText(),true,Paint.Align.CENTER)
            text(c,"TOTAL PLAY TIME  "+formatDuration(totalPlayMs),logicalW/2,card.top+98f,12f,colorMuted(),true,Paint.Align.CENTER)
            button(c,"finalReplay","REPLAY LEVEL 100",30f,logicalH*0.68f,logicalW-60f,48f,true)
            button(c,"finalLevels","SELECT LEVEL",30f,logicalH*0.68f+62f,logicalW-60f,46f)
            button(c,"finalHome","HOME",30f,logicalH*0.68f+120f,logicalW-60f,46f)
        }

        private fun isWonBoard(state:List<List<Int>>, capacity:Int=capacityForLevel(level)):Boolean =
            state.all { stack -> stack.isEmpty() || (stack.size==capacity && stack.all { it==stack.first() }) }

        private fun isBoardValid(state:List<List<Int>>, colors:Int, capacity:Int=capacityForLevel(level)):Boolean {
            if(state.size!=colors+1 || state.any { it.size>capacity }) return false
            if(state.flatten().any { it !in 0 until colors }) return false
            return (0 until colors).all { color -> state.sumOf { stack -> stack.count { it==color } }==capacity }
        }

        private fun generateSolvableBoard(n:Int):MutableList<MutableList<Int>> {
            val colors=colorsForLevel(n)
            val capacity=capacityForLevel(n)
            val totalBlocks=colors*capacity
            val minSteps=(totalBlocks*1.7f).toInt().coerceAtLeast(colors*4)
            val maxSteps=(totalBlocks*3.1f).toInt().coerceAtLeast(minSteps+1)
            var bestBoard:MutableList<MutableList<Int>>?=null
            var bestScore=Int.MIN_VALUE

            // A fresh seed makes every newly generated/replayed level a different puzzle.
            val rng=Random(System.nanoTime() xor (System.currentTimeMillis() shl 17) xor (n.toLong()*104729L))
            repeat(256) {
                val stacks=MutableList(colors+1) { mutableListOf<Int>() }
                for(color in 0 until colors) repeat(capacity) { stacks[color].add(color) }
                val reverseMoves=mutableListOf<Triple<Int,Int,Int>>()
                val targetSteps=rng.nextInt(minSteps,maxSteps+1)
                var previousFrom=-1
                var previousTo=-1
                var guard=0

                // Reverse-scramble from a solved board. Any contiguous top group may move,
                // including groups exposed on already mixed stacks.
                while(reverseMoves.size<targetSteps && guard<targetSteps*12) {
                    guard++
                    data class Candidate(val from:Int,val to:Int,val amount:Int,val weight:Int)
                    val options=mutableListOf<Candidate>()
                    for(from in stacks.indices) {
                        val source=stacks[from]
                        if(source.isEmpty()) continue
                        val color=source.last()
                        val group=source.asReversed().takeWhile { it==color }.size
                        for(to in stacks.indices) {
                            if(to==from || (from==previousTo && to==previousFrom)) continue
                            val destination=stacks[to]
                            val free=capacity-destination.size
                            if(free<=0 || (destination.isNotEmpty() && destination.last()==color)) continue
                            var maxAmount=min(group,free)
                            // If a different color sits below this group, leave at least
                            // one block of the current color behind. Otherwise the inverse
                            // move would land on a mismatching color and become illegal.
                            if(group<source.size) maxAmount=min(maxAmount,group-1)
                            if(maxAmount<=0) continue
                            // Partial transfers fragment color runs and create misleading
                            // stacks. Full transfers are still allowed when they empty a
                            // monochrome source stack.
                            val amount=rng.nextInt(1,maxAmount+1)
                            val weight=1+destination.size*3+min(group,3)*2+
                                if(destination.isEmpty()) 0 else 5
                            options.add(Candidate(from,to,amount,weight))
                        }
                    }
                    if(options.isEmpty()) break
                    val totalWeight=options.sumOf { it.weight }
                    var pick=rng.nextInt(totalWeight)
                    val chosen=options.first { candidate ->
                        pick-=candidate.weight
                        pick<0
                    }
                    repeat(chosen.amount) {
                        stacks[chosen.to].add(stacks[chosen.from].removeAt(stacks[chosen.from].lastIndex))
                    }
                    reverseMoves.add(Triple(chosen.from,chosen.to,chosen.amount))
                    previousFrom=chosen.from
                    previousTo=chosen.to
                }

                // Verify the exact reverse path using legal group transfers.
                val proof=stacks.map { it.toMutableList() }.toMutableList()
                var proofValid=reverseMoves.isNotEmpty()
                for((originalSource,originalDestination,amount) in reverseMoves.asReversed()) {
                    val source=proof[originalDestination]
                    val destination=proof[originalSource]
                    if(source.size<amount || destination.size+amount>capacity) {
                        proofValid=false
                        break
                    }
                    val color=source.last()
                    if(destination.isNotEmpty() && destination.last()!=color) {
                        proofValid=false
                        break
                    }
                    if(source.asReversed().takeWhile { it==color }.size<amount) {
                        proofValid=false
                        break
                    }
                    repeat(amount) { destination.add(source.removeAt(source.lastIndex)) }
                }

                if(proofValid && isWonBoard(proof,capacity) &&
                    isBoardValid(stacks,colors,capacity) && !isWonBoard(stacks,capacity)) {
                    val mixedStacks=stacks.count { it.distinct().size>1 }
                    val transitions=stacks.sumOf { stack ->
                        (1 until stack.size).count { stack[it]!=stack[it-1] }
                    }
                    val splitColors=(0 until colors).count { color ->
                        stacks.count { color in it }>=2
                    }
                    val buriedGroups=stacks.sumOf { stack ->
                        stack.indices.count { index ->
                            index<stack.lastIndex && stack[index]!=stack[index+1]
                        }
                    }
                    val occupied=stacks.count { it.isNotEmpty() }
                    val score=reverseMoves.size*100 + mixedStacks*90 +
                        transitions*45 + splitColors*65 + buriedGroups*30 + occupied*8
                    if(score>bestScore) {
                        bestBoard=stacks.map { it.toMutableList() }.toMutableList()
                        bestScore=score
                    }
                }
            }

            if(bestBoard!=null) return bestBoard!!
            // Safe fallback: retain a valid, solvable board if an extreme profile fails.
            val fallback=MutableList(colors+1) { mutableListOf<Int>() }
            for(color in 0 until colors) repeat(capacity) { fallback[color].add(color) }
            repeat(capacity-1) {
                val from=rng.nextInt(colors)
                val to=(from+1+rng.nextInt(colors))%colors
                if(fallback[from].isNotEmpty() && fallback[to].size<capacity &&
                    (fallback[to].isEmpty() || fallback[to].last()!=fallback[from].last())) {
                    fallback[to].add(fallback[from].removeAt(fallback[from].lastIndex))
                }
            }
            return fallback
        }

        private fun newLevel(n:Int) {
            level=n.coerceIn(1,100)
            board=generateSolvableBoard(level)
            levelStartedAt=System.currentTimeMillis()
            levelCompletionRecorded=false
            gameScrollOffset=0f
            gameScrolling=false
            initial=board.map { it.toList() }
            history.clear()
            selected=-1
            moves=0
            screen="game"
            save()
            invalidate()
        }
        private fun save() {
            val encoded=board.joinToString(";"){it.joinToString(",")}
            val initialEncoded=initial.joinToString(";"){it.joinToString(",")}
            prefs.edit().putInt("save_version",2).putInt("level",level).putInt("unlocked",unlocked)
                .putString("board",encoded).putString("initial",initialEncoded).putInt("moves",moves)
                .putInt("total_moves",totalMoves).putLong("total_play_ms",totalPlayMs)
                .putLong("level_started_at",levelStartedAt).putBoolean("level_completion_recorded",levelCompletionRecorded)
                .putBoolean("dark",dark).putBoolean("sound",sound).apply()
        }
        private fun parseBoard(raw:String):MutableList<MutableList<Int>> =
            raw.split(";").map { part ->
                if(part.isBlank()) mutableListOf()
                else part.split(",").mapNotNull { it.toIntOrNull() }.toMutableList()
            }.toMutableList()

        private fun loadSavedBoard() {
            val colors=colorsForLevel(level)
            val raw=prefs.getString("board",null)
            val savedInitial=prefs.getString("initial",null)
            val version=prefs.getInt("save_version",0)
            if(version!=2 || raw.isNullOrBlank() || savedInitial.isNullOrBlank()) {
                newLevel(level)
                screen="home"
                return
            }
            val loaded=parseBoard(raw)
            val loadedInitial=parseBoard(savedInitial)
            if(!isBoardValid(loaded,colors) || !isBoardValid(loadedInitial,colors) ||
                !isWonBoard(loadedInitial) || loadedInitial.size!=loaded.size) {
                newLevel(level)
                screen="home"
                return
            }
            board=loaded
            initial=loadedInitial.map { it.toList() }
            moves=prefs.getInt("moves",0).coerceAtLeast(0)
            totalMoves=prefs.getInt("total_moves",moves).coerceAtLeast(0)
            totalPlayMs=prefs.getLong("total_play_ms",0L).coerceAtLeast(0L)
            levelStartedAt=prefs.getLong("level_started_at",System.currentTimeMillis())
            levelCompletionRecorded=prefs.getBoolean("level_completion_recorded",false)
            screen="home"
        }
        private fun snapshot()=board.map{it.toList()}
        private fun restore(s:List<List<Int>>) { board=s.map{it.toMutableList()}.toMutableList() }
        private fun moveGroup(from:Int,to:Int):Boolean {
            if(from !in board.indices || to !in board.indices || from==to) return false
            val src=board[from]; val dst=board[to]
            val capacity=capacityForLevel(level)
            if(src.isEmpty() || dst.size>=capacity) return false
            val col=src.last()
            if(dst.isNotEmpty() && dst.last()!=col) return false
            val group=src.asReversed().takeWhile{it==col}.size
            val amount=min(group,capacity-dst.size)
            if(amount<=0) return false
            history.add(snapshot())
            repeat(amount){dst.add(src.removeAt(src.lastIndex))}
            moves++; totalMoves++; selected=-1; save()
            animateMove(to)
            if(isWon()) {
                playWood("win")
                completeCurrentLevel()
                if(level==100) screen="final" else screen="win"
                unlocked=maxOf(unlocked,level+1).coerceAtMost(100)
                prefs.edit().putInt("unlocked",unlocked).apply()
                save()
            } else playWood("move")
            invalidate(); return true
        }
        private fun isWon():Boolean = isWonBoard(board)
        private fun undo() { if(history.isNotEmpty()) { restore(history.removeAt(history.lastIndex)); moves=(moves-1).coerceAtLeast(0); selected=-1; playWood("undo"); save(); invalidate() } }
        private fun restart() { restore(initial); history.clear(); moves=0; selected=-1; screen="game"; save(); invalidate() }
        private fun startSaved() {
            if(board.isEmpty()) newLevel(level)
            else {
                selected=-1
                if(isWon()) {
                    completeCurrentLevel()
                    unlocked=maxOf(unlocked,level+1).coerceAtMost(100)
                    prefs.edit().putInt("unlocked",unlocked).apply()
                    screen=if(level==100) "final" else "win"
                } else screen="game"
            }
            invalidate()
        }

        override fun onTouchEvent(e:MotionEvent):Boolean {
            val x=e.x/resources.displayMetrics.density; val y=e.y/resources.displayMetrics.density
            when(e.action) {
                MotionEvent.ACTION_DOWN -> { touchDownX=x; touchDownY=y; lastTouchY=y; gameLastTouchY=y; dragX=x; dragY=y; dragStart=slotAt(x,y); dragging=false; levelScrolling=false; gameScrolling=false; gameBoardTouch=screen=="game" && boardViewport.contains(x,y); return true }
                MotionEvent.ACTION_MOVE -> {
                    if(screen=="levels") {
                        if(kotlin.math.abs(y-touchDownY)>12f) levelScrolling=true
                        if(levelScrolling) {
                            val totalRows=(min(unlocked,100)+3)/4
                            val maxScroll=(100f+totalRows*62f-(logicalH-24f)).coerceAtLeast(0f)
                            levelsScrollOffset=(levelsScrollOffset+lastTouchY-y).coerceIn(0f,maxScroll)
                            lastTouchY=y
                            invalidate()
                        }
                        return true
                    }
                    if(screen=="game" && gameBoardTouch &&
                        kotlin.math.abs(y-touchDownY)>12f &&
                        kotlin.math.abs(y-touchDownY)>kotlin.math.abs(x-touchDownX)) {
                        gameScrolling=true
                    }
                    if(gameScrolling) {
                        val cols=(((logicalW-36f+10f)/(58f+10f)).toInt()).coerceAtLeast(3)
                        val rows=(board.size+cols-1)/cols
                        val contentHeight=rows*(capacityForLevel(level)*26f+16f)+(rows-1)*22f
                        val maxScroll=(contentHeight-boardViewport.height()).coerceAtLeast(0f)
                        gameScrollOffset=(gameScrollOffset+gameLastTouchY-y).coerceIn(0f,maxScroll)
                        gameLastTouchY=y
                        invalidate()
                        return true
                    }
                    if(dragStart>=0 && (kotlin.math.abs(x-touchDownX)>12 || kotlin.math.abs(y-touchDownY)>12)) dragging=true
                    dragX=x; dragY=y
                    if(dragging)invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if(levelScrolling) { levelScrolling=false; return true }
                    if(gameScrolling) { gameScrolling=false; gameBoardTouch=false; dragging=false; invalidate(); return true }
                    val target=buttonRects.entries.firstOrNull{it.value.contains(x,y)}?.key
                    if(target!=null) { handleButton(target); dragging=false; return true }
                    if(screen=="game") {
                        val dest=slotAt(x,y)
                        if(dragging && dragStart>=0 && dest>=0) moveGroup(dragStart,dest)
                        else if(dest>=0) {
                            if(selected<0) { if(board[dest].isNotEmpty()) { selected=dest; playWood("select") } }
                            else if(selected==dest) selected=-1
                            else if(moveGroup(selected,dest)) selected=-1
                            else { playWood("invalid"); if(board[dest].isNotEmpty()) selected=dest }
                        }
                    }
                    dragging=false; invalidate(); return true
                }
            }
            return true
        }
        private fun slotAt(x:Float,y:Float):Int = if(!boardViewport.contains(x,y)) -1 else slotRects.indexOfFirst{it.contains(x,y)}
        private fun handleButton(id:String) {
            when(id) {
                "play"->{playWood("select");startSaved()}
                "levels"->{levelsScrollOffset=0f;screen="levels"}
                "settings"->{screen="settings"}
                "back"->{screen="home"}
                "pause"->{playWood("select");screen="pause"}
                "undo"->undo()
                "restart"->{playWood("select");restart()}
                "theme"->{dark=!dark;save()}
                "sound"->{sound=!sound;save()}
                "reset"->{prefs.edit().clear().apply();level=1;unlocked=1;totalMoves=0;totalPlayMs=0L;levelCompletionRecorded=false;levelsScrollOffset=0f;newLevel(1);screen="settings"}
                "overlay0"->{if(screen=="pause")screen="game" else if(screen=="win")newLevel((level+1).coerceAtMost(100))}
                "overlay1"->{if(screen=="pause" || screen=="win")restart()}
                "overlay2"->{screen="home"}
                "finalReplay"->{newLevel(100)}
                "finalLevels"->{levelsScrollOffset=0f;screen="levels"}
                "finalHome"->{screen="home"}
                else->if(id.startsWith("level")) { val n=id.removePrefix("level").toIntOrNull()?:1; if(n<=unlocked){level=n;newLevel(n)} }
            }
            invalidate()
        }
    }
}
