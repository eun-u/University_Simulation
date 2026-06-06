package com.example.university_simulation_ma

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class MainActivity : AppCompatActivity() {
    private val saveName = "semester_survival_save"
    private val events by lazy { buildEvents() }

    private var state = GameState()
    private var lastResult: ChoiceResult? = null
    private var bgmVolume = 45
    private var sfxVolume = 65
    private var bgmPlayer: MediaPlayer? = null
    private lateinit var soundPool: SoundPool
    private var clickSound = 0
    private var nextSound = 0
    private var summarySound = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Colors.void
        window.navigationBarColor = Colors.void
        initAudio()
        loadGame()?.let { state = it }
        renderStart()
    }

    override fun onPause() {
        super.onPause()
        bgmPlayer?.pause()
    }

    override fun onResume() {
        super.onResume()
        if (bgmVolume > 0) bgmPlayer?.start()
    }

    override fun onDestroy() {
        bgmPlayer?.release()
        soundPool.release()
        super.onDestroy()
    }

    private fun initAudio() {
        val prefs = getSharedPreferences(saveName, Context.MODE_PRIVATE)
        bgmVolume = prefs.getInt("bgmVolume", 45)
        sfxVolume = prefs.getInt("sfxVolume", 65)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
        clickSound = soundPool.load(this, R.raw.click, 1)
        nextSound = soundPool.load(this, R.raw.nextlog, 1)
        summarySound = soundPool.load(this, R.raw.weeksummary, 1)

        bgmPlayer = MediaPlayer.create(this, R.raw.background)?.apply {
            isLooping = true
            setVolumePercent(bgmVolume)
            if (bgmVolume > 0) start()
        }
    }

    private fun renderStart() {
        val root = baseRoot().apply { gravity = Gravity.CENTER }
        val card = panel(Colors.purple).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
                it.setMargins(dp(24), 0, dp(24), 0)
            }
        }

        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pixelFrame(Colors.black, Colors.black, stripe = false)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(pixelImage(R.drawable.title_logo, 94, "한 학기만 버텨라"))
            addView(squareButton("⚙") { showSettings() }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).also {
                    it.gravity = Gravity.RIGHT
                    it.setMargins(0, -dp(96), 0, dp(54))
                }
            })
        })
        card.addView(label("대학생 생존 RPG", 23, Colors.white, true).apply {
            setShadowLayer(0f, 4f, 4f, Colors.purple)
            setPadding(0, dp(14), 0, 0)
        })
        card.addView(label("개강부터 성적 확인까지, 학점과 멘탈을 들고 16주를 버텨라.", 12, Colors.lavender, false).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
        })

        card.addView(label("플레이어 이름", 10, Colors.lavender, false))
        val nameInput = input("익명의 대학생", state.playerName.takeIf { it != "익명의 대학생" }.orEmpty())
        card.addView(nameInput)
        card.addView(label("학과", 10, Colors.lavender, false).apply { setPadding(0, dp(10), 0, 0) })
        val deptInput = input("예: 컴퓨터공학과", state.department.takeIf { it != "미정학과" }.orEmpty())
        card.addView(deptInput)

        card.addView(choice("새 학기 시작하기", Colors.gold) {
            state = GameState(
                playerName = nameInput.text.toString().ifBlank { "익명의 대학생" },
                department = deptInput.text.toString().ifBlank { "미정학과" }
            )
            saveGame()
            renderGame()
        })
        card.addView(choice("이어하기") {
            loadGame()?.let {
                state = it
                renderGame()
            }
        }.apply {
            isEnabled = loadGame() != null
            alpha = if (isEnabled) 1f else 0.45f
        })
        card.addView(label("저장은 자동으로 진행됩니다. 선택지는 언제나 대가가 있습니다.", 10, Colors.lavender, false).apply {
            setPadding(0, dp(8), 0, 0)
        })

        root.addView(card)
        setContentView(wrapScroll(root))
    }

    private fun renderGame() {
        if (state.turnIndex >= events.size) return renderFinal()
        val event = events[state.turnIndex]
        val root = baseRoot()
        root.addView(hud())
        root.addView(quickStatusHud())
        root.addView(progress())
        root.addView(eventBanner(event))
        root.addView(chatWindow(event))
        root.addView(choiceGrid(event))
        setContentView(wrapScroll(root))
    }

    private fun renderResult() {
        val result = lastResult ?: return renderGame()
        val root = baseRoot()
        root.addView(hud())
        root.addView(progress())

        val card = panel(Colors.danger)
        card.addView(label("RESULT", 13, Colors.gold, true))
        card.addView(label(result.optionLabel, 20, Colors.white, true).apply {
            setPadding(0, dp(4), 0, dp(6))
        })
        card.addView(label(result.text, 15, Colors.white, false))
        if (result.effects.isNotEmpty()) {
            val chips = GridLayout(this).apply {
                columnCount = 2
                setPadding(0, dp(8), 0, 0)
            }
            result.effects.forEach { effect ->
                chips.addView(effectChip(effect).apply {
                    layoutParams = GridLayout.LayoutParams().also {
                        it.width = 0
                        it.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        it.setMargins(dp(4), dp(4), dp(4), dp(4))
                    }
                })
            }
            card.addView(chips)
        }
        root.addView(card)
        root.addView(choice(if (state.turnIndex >= events.size) "최종 결과 확인" else "다음 이벤트", Colors.gold) {
            if (state.turnIndex >= events.size) {
                playSummary()
                renderFinal()
            } else {
                playNext()
                renderGame()
            }
        })
        setContentView(wrapScroll(root))
    }

    private fun renderFinal() {
        val final = calculateFinal()
        val root = baseRoot()
        root.addView(hud())
        val ending = panel(Colors.danger)
        ending.addView(label("ENDING", 14, Colors.gold, true))
        ending.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(pixelImage(endingBadgeRes(final.ending.category), 88, final.ending.category).apply {
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(104)).also { it.setMargins(0, 0, dp(10), 0) }
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(final.ending.title, 20, Colors.white, true))
                addView(label(final.ending.text, 14, Colors.white, false))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        })
        ending.addView(choice("↻ 다시 하기", Colors.gold, largeText = true) {
            clearSave()
            state = GameState()
            renderStart()
        })
        root.addView(ending)
        root.addView(statusPanel("FINAL STATUS"))
        setContentView(wrapScroll(root))
    }

    private fun hud(): View = panel().apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(pixelImage(R.drawable.avatar_player, 48, "플레이어").apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).also { it.setMargins(0, 0, dp(8), 0) }
        })
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(state.playerName, 15, Colors.white, true))
            addView(label(state.department, 12, Colors.lavender, false))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(smallButton("WEEK ${currentWeekLabel()}") { showWeekDialog() })
        addView(squareButton("⚙") { showSettings() })
    }

    private fun quickStatusHud(): View {
        val grid = GridLayout(this).apply { columnCount = 3 }
        quickItems().forEach { item ->
            grid.addView(quickStatCell(item).apply {
                layoutParams = GridLayout.LayoutParams().also {
                    it.width = 0
                    it.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    it.setMargins(dp(3), dp(3), dp(3), dp(3))
                }
            })
        }
        return panel().apply {
            setPadding(dp(5), dp(5), dp(5), dp(5))
            addView(grid)
        }
    }

    private fun progress(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(2), dp(5), dp(2), dp(5))
        addView(label("PROGRESS ${min(state.turnIndex + 1, events.size)}/${events.size}", 11, Colors.lavender, false))
        addView(SegmentedProgressView(this@MainActivity).apply {
            max = events.size
            value = min(state.turnIndex + 1, events.size)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).also {
                it.setMargins(0, dp(4), 0, 0)
            }
        })
    }

    private fun eventBanner(event: GameEvent): View = panel().apply {
        setPadding(dp(8), dp(8), dp(8), dp(8))
        addView(pixelImage(eventImageRes(event), 82, event.title))
        addView(label("WEEK ${event.week} / ${event.title}", 14, Colors.lavender, false))
    }

    private fun chatWindow(event: GameEvent): View = panel(Colors.purple).apply {
        orientation = LinearLayout.HORIZONTAL
        minimumHeight = dp(196)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = pixelFrame(Colors.panelAlt, Colors.purple)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            addView(pixelImage(chatIconRes(event.speaker), 42, event.speaker).apply {
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).also { it.setMargins(0, 0, 0, dp(14)) }
            })
            addView(pixelImage(chatIconRes(event.avatar), 36, event.avatar).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            })
            layoutParams = LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.MATCH_PARENT).also { it.setMargins(0, 0, dp(8), 0) }
        })
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = pixelFrame(Colors.panelAlt, Colors.purple)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(chatBubble("SYSTEM", "[${event.week}주차] ${event.title}"))
            addView(chatBubble(speakerLabel(event.avatar), event.lines.joinToString("\n")))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        })
    }

    private fun choiceGrid(event: GameEvent): GridLayout = GridLayout(this).apply {
        columnCount = 2
        event.options.forEachIndexed { index, option ->
            addView(choice("${index + 1}. ${option.label}") {
                lastResult = resolveOption(event, option)
                saveGame()
                renderResult()
            }.apply {
                layoutParams = GridLayout.LayoutParams().also {
                    it.width = 0
                    it.height = dp(72)
                    it.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    it.setMargins(dp(5), dp(5), dp(5), dp(5))
                }
            })
        }
    }

    private fun resolveOption(event: GameEvent, option: EventOption): ChoiceResult {
        val picked = option.outcomes?.let { weightedPick(it) }
        val effects = (option.effects + (picked?.effects ?: emptyList())).toMutableList()
        var resultText = picked?.text ?: option.resultText
        option.title?.let { addTitle(it) }
        picked?.title?.let { addTitle(it) }

        if (event.kind == EventKind.Midterm) {
            val bonus = effects.filter { it.target == "midtermBonus" }.sumOf { it.value }
            val score = calculateExamScore(isFinal = false, bonus = bonus)
            state.hidden.midtermScore = score
            effects.add(Effect("midtermScore", score))
            resultText += "\n\n중간고사 점수: ${score}점"
        }
        if (event.kind == EventKind.Final) {
            val bonus = effects.filter { it.target == "finalBonus" }.sumOf { it.value }
            val score = calculateExamScore(isFinal = true, bonus = bonus)
            state.hidden.finalScore = score
            effects.add(Effect("finalScore", score))
            resultText += "\n\n기말고사 점수: ${score}점"
        }

        val visibleEffects = effects.filterNot { it.target.endsWith("Bonus") }
        applyEffects(visibleEffects)
        state.history.add("WEEK ${event.week} ${event.title}: ${option.label}")
        state.turnIndex += 1
        return ChoiceResult(option.label, resultText, visibleEffects)
    }

    private fun applyEffects(effects: List<Effect>) {
        effects.forEach {
            when (it.target) {
                "grade" -> state.stats.grade += it.value
                "mental" -> state.stats.mental += it.value
                "stamina" -> state.stats.stamina += it.value
                "money" -> state.stats.money += it.value
                "social" -> state.stats.social += it.value
                "professorAggro" -> state.stats.professorAggro += it.value
                "attendance" -> state.hidden.attendance += it.value
                "assignment" -> state.hidden.assignment += it.value
                "midtermScore" -> state.hidden.midtermScore = it.value
                "finalScore" -> state.hidden.finalScore = it.value
            }
        }
        state.stats.grade = clamp(state.stats.grade)
        state.stats.mental = clamp(state.stats.mental)
        state.stats.stamina = clamp(state.stats.stamina)
        state.stats.social = clamp(state.stats.social)
        state.stats.professorAggro = clamp(state.stats.professorAggro)
        state.hidden.attendance = clamp(state.hidden.attendance)
        state.hidden.assignment = clamp(state.hidden.assignment)
    }

    private fun calculateExamScore(isFinal: Boolean, bonus: Int): Int {
        val gradeWeight = if (isFinal) 0.60 else 0.65
        val attendanceWeight = if (isFinal) 0.10 else 0.15
        val penalty = (if (state.stats.mental <= 20) 10 else 0) + (if (state.stats.stamina <= 20) 8 else 0)
        return clamp(
            (state.stats.grade * gradeWeight +
                state.hidden.attendance * attendanceWeight +
                state.hidden.assignment * 0.10 +
                bonus +
                Random.nextInt(-8, 9) -
                penalty).toInt()
        )
    }

    private fun calculateFinal(): FinalResult {
        if (state.hidden.midtermScore == null) state.hidden.midtermScore = calculateExamScore(false, 0)
        if (state.hidden.finalScore == null) state.hidden.finalScore = calculateExamScore(true, 0)
        val score = clamp(
            (state.stats.grade * 0.30 +
                state.stats.mental * 0.15 +
                state.stats.stamina * 0.10 +
                state.stats.social * 0.10 +
                normalizeMoney(state.stats.money) * 0.08 +
                state.hidden.attendance * 0.12 +
                state.hidden.assignment * 0.10 +
                (state.hidden.midtermScore ?: 0) * 0.075 +
                (state.hidden.finalScore ?: 0) * 0.075 -
                state.stats.professorAggro * 0.07).toInt()
        )
        return FinalResult(score, determineEnding(score))
    }

    private fun determineEnding(score: Int): Ending = when {
        state.stats.mental <= 10 -> Ending("휴학 고민 엔딩", "danger", "성적보다 중요한 것이 있다는 걸 깨달았다.\n포털보다 휴학 신청 페이지를 더 오래 바라보았다.")
        state.hidden.attendance <= 20 -> Ending("출석부 실종 엔딩", "danger", "수업은 있었고, 당신은 자주 없었다.\n출석부는 생각보다 기억력이 좋았다.")
        state.stats.professorAggro >= 30 -> Ending("교수님 집중 감시 엔딩", "danger", "교수님의 레이더에 포착됐다.\n이제 눈만 마주쳐도 질문이 날아온다.")
        score >= 88 && state.stats.mental <= 30 -> Ending("우수하지만 행복하지 않은 자", "academic", "점수는 높았다.\n당신의 영혼은 재수강 버튼 근처에 있었다.")
        score >= 85 -> Ending("A+ 인간 엔딩", "academic", "공부도 하고 잠도 잤다.\n이론상 이상하지만 아무튼 해냈다.")
        state.stats.social >= 80 -> Ending("인싸 생존 엔딩", "rare", "점수보다 단톡방이 풍성했다.\n이것도 대학생활이다.")
        state.stats.money <= 0 -> Ending("잔고 실종 엔딩", "danger", "학기는 끝났다.\n잔고도 함께 끝났다.")
        state.stats.stamina <= 15 -> Ending("쓰러지기 직전 엔딩", "survival", "한 학기를 버텼다.\n정확히는 몸이 대신 버텼다.")
        score >= 60 -> Ending("평범한 대학생 엔딩", "normal", "엄청나게 성공하지도, 완전히 망하지도 않았다.\n그래서 더 현실적이었다.")
        else -> Ending("재수강의 그림자 엔딩", "danger", "성적표는 조용했다.\n하지만 그 침묵이 모든 것을 말했다.")
    }

    private fun showSettings() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = pixelFrame(Colors.panel, Colors.purple)
            addView(label("SETTINGS", 18, Colors.gold, true))
            addView(volumeRow("BGM", bgmVolume) {
                bgmVolume = it
                bgmPlayer?.setVolumePercent(it)
                if (it <= 0) bgmPlayer?.pause() else if (bgmPlayer?.isPlaying != true) bgmPlayer?.start()
                saveAudioSettings()
            })
            addView(volumeRow("SFX", sfxVolume) {
                sfxVolume = it
                saveAudioSettings()
                playClick()
            })
            addView(choice("STATUS 보기", Colors.mint) { showStatusDialog() })
            addView(choice("홈으로", Colors.gold) { renderStart() })
            addView(choice("↻ 다시 하기", Colors.coral) {
                clearSave()
                state = GameState()
                renderStart()
            })
        }
        AlertDialog.Builder(this)
            .setView(content)
            .create()
            .show()
    }

    private fun showStatusDialog() {
        val dialogContent = ScrollView(this).apply {
            background = GridBackgroundDrawable()
            addView(statusPanel("STATUS"))
        }
        AlertDialog.Builder(this)
            .setView(dialogContent)
            .setPositiveButton("닫기", null)
            .show()
    }

    private fun showWeekDialog() {
        AlertDialog.Builder(this)
            .setTitle("진행 로그")
            .setMessage(state.history.takeLast(8).ifEmpty { listOf("아직 기록이 없습니다.") }.joinToString("\n"))
            .setPositiveButton("확인", null)
            .show()
    }

    private fun statusPanel(title: String): LinearLayout {
        val grid = GridLayout(this).apply { columnCount = 2 }
        statusItems().forEach { item ->
            grid.addView(statCell(item).apply {
                layoutParams = GridLayout.LayoutParams().also {
                    it.width = 0
                    it.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    it.setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            })
        }
        return panel().apply {
            addView(label(title, 14, Colors.gold, true))
            addView(grid)
            addView(titleStrip())
        }
    }

    private fun volumeRow(title: String, value: Int, onChange: (Int) -> Unit): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), 0, dp(8))
        addView(label("$title $value", 12, Colors.white, true))
        addView(SeekBar(this@MainActivity).apply {
            max = 100
            progress = value
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = onChange(progress)
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        })
    }

    private fun saveGame() {
        getSharedPreferences(saveName, Context.MODE_PRIVATE)
            .edit()
            .putString("state", state.toJson().toString())
            .apply()
    }

    private fun loadGame(): GameState? {
        val raw = getSharedPreferences(saveName, Context.MODE_PRIVATE).getString("state", null) ?: return null
        return runCatching { GameState.fromJson(JSONObject(raw)) }.getOrNull()
    }

    private fun clearSave() {
        getSharedPreferences(saveName, Context.MODE_PRIVATE).edit().remove("state").apply()
    }

    private fun baseRoot(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10), statusBarHeight() + dp(8), dp(10), dp(10))
        background = GridBackgroundDrawable()
    }

    private fun wrapScroll(content: View): ScrollView = ScrollView(this).apply {
        background = GridBackgroundDrawable()
        addView(content)
    }

    private fun panel(accent: Int = Colors.black): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = pixelFrame(Colors.panel, accent)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.setMargins(0, dp(4), 0, dp(4))
        }
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = true
        setLineSpacing(0f, 1.05f)
    }

    private fun input(hint: String, value: String): EditText = EditText(this).apply {
        setText(value)
        this.hint = hint
        textSize = 15f
        setTextColor(Colors.white)
        setHintTextColor(Colors.lavender)
        typeface = Typeface.MONOSPACE
        background = pixelFrame(Colors.panelAlt, Colors.purple, stripe = false)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.setMargins(0, dp(6), 0, 0)
        }
    }

    private fun choice(text: String, onClick: () -> Unit): Button = choice(text, Colors.purple, onClick = onClick)

    private fun choice(text: String, color: Int, largeText: Boolean = false, onClick: () -> Unit): Button = Button(this).apply {
        this.text = if (text.startsWith("↻")) text else "▶ $text"
        isAllCaps = false
        textSize = if (largeText) 17f else 12f
        setAutoSizeTextTypeUniformWithConfiguration(if (largeText) 14 else 10, if (largeText) 19 else 13, 1, TypedValue.COMPLEX_UNIT_SP)
        setTextColor(if (color == Colors.gold || color == Colors.mint) Colors.black else Colors.white)
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        gravity = Gravity.CENTER
        minHeight = 0
        minimumHeight = 0
        maxLines = 2
        includeFontPadding = false
        background = pixelFrame(color, Colors.lavender, stripe = false)
        setPadding(dp(6), dp(8), dp(6), dp(8))
        setOnClickListener {
            playClick()
            onClick()
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(if (largeText) 58 else 48)).also {
            it.setMargins(0, dp(6), 0, dp(4))
        }
    }

    private fun smallButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 12f
        typeface = Typeface.MONOSPACE
        setTextColor(Colors.black)
        background = pixelFrame(Colors.gold, Colors.black, stripe = false)
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener {
            playClick()
            onClick()
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).also { it.setMargins(dp(4), 0, 0, 0) }
    }

    private fun squareButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 19f
        setTextColor(Colors.white)
        typeface = Typeface.MONOSPACE
        background = pixelFrame(Colors.coral, Colors.black, stripe = false)
        setPadding(0, 0, 0, 0)
        setOnClickListener {
            playClick()
            onClick()
        }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).also { it.setMargins(dp(4), 0, 0, 0) }
    }

    private fun chatBubble(speaker: String, text: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = pixelFrame(Colors.panel, Colors.danger, stripe = true)
        setPadding(dp(8), dp(7), dp(8), dp(7))
        addView(label(speaker, 10, Colors.gold, true))
        addView(label(text, 13, Colors.white, false))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).also {
            it.setMargins(0, 0, 0, dp(8))
        }
    }

    private fun effectChip(effect: Effect): TextView = label("${displayName(effect.target)} ${signed(effect.value)}", 13, Colors.black, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(6), dp(8), dp(6))
        background = pixelFrame(if (effect.value < 0) Colors.coral else Colors.mint, Colors.black, stripe = false)
    }

    private fun statCell(item: StatusItem): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(6), dp(8), dp(6))
        background = pixelFrame(Colors.panelAlt, Colors.black)
        addView(pixelImage(item.resId, 30, item.name).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).also { it.setMargins(0, 0, dp(8), 0) }
        })
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(item.name, 11, Colors.lavender, true))
            addView(label(item.value, 15, Colors.gold, true))
        })
    }

    private fun quickStatCell(item: StatusItem): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(4), dp(6), dp(4))
        background = pixelFrame(Colors.panelAlt, Colors.black)
        addView(pixelImage(item.resId, 22, item.name).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).also { it.setMargins(0, 0, dp(5), 0) }
        })
        addView(label(item.value, 12, Colors.white, true))
    }

    private fun titleStrip(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(8), 0, 0)
        addView(label("TITLE", 12, Colors.gold, true))
        val titleGrid = GridLayout(this@MainActivity).apply { columnCount = 2 }
        state.titles.takeLast(4).ifEmpty { listOf("아직 획득한 칭호 없음") }.forEach { title ->
            titleGrid.addView(TextView(this@MainActivity).apply {
                text = "🏅 $title"
                textSize = 11f
                setTextColor(Colors.white)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = pixelFrame(Colors.panelAlt, Colors.gold)
                layoutParams = GridLayout.LayoutParams().also {
                    it.width = 0
                    it.height = dp(44)
                    it.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    it.setMargins(dp(4), dp(4), dp(4), dp(4))
                }
            })
        }
        addView(titleGrid)
    }

    private fun pixelImage(resId: Int, heightDp: Int, description: String): ImageView = ImageView(this).apply {
        setImageResource(resId)
        (drawable as? BitmapDrawable)?.isFilterBitmap = false
        contentDescription = description
        adjustViewBounds = true
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)).also {
            it.setMargins(0, dp(4), 0, dp(8))
        }
    }

    private fun pixelFrame(fill: Int, accent: Int, shadow: Int = Colors.black, stripe: Boolean = true): Drawable =
        PixelFrameDrawable(fill, accent, shadow, stripe, resources.displayMetrics.density)

    private fun quickItems() = listOf(
        StatusItem("멘탈", "${state.stats.mental}", R.drawable.stat_mental),
        StatusItem("학점", "${state.stats.grade}", R.drawable.stat_grade),
        StatusItem("지갑", shortMoney(state.stats.money), R.drawable.stat_money),
        StatusItem("체력", "${state.stats.stamina}", R.drawable.stat_stamina),
        StatusItem("관계", "${state.stats.social}", R.drawable.stat_social),
        StatusItem("어그로", "${state.stats.professorAggro}", R.drawable.stat_professor_aggro)
    )

    private fun statusItems() = quickItems() + listOf(
        StatusItem("출석", "${state.hidden.attendance}", R.drawable.event_late_wakeup),
        StatusItem("과제", "${state.hidden.assignment}", R.drawable.event_assignment),
        StatusItem("중간", "${state.hidden.midtermScore ?: "-"}", R.drawable.badge_academic),
        StatusItem("기말", "${state.hidden.finalScore ?: "-"}", R.drawable.badge_survival)
    )

    private fun displayName(target: String): String = when (target) {
        "grade" -> "학점"
        "mental" -> "멘탈"
        "stamina" -> "체력"
        "money" -> "지갑"
        "social" -> "관계"
        "professorAggro" -> "어그로"
        "attendance" -> "출석"
        "assignment" -> "과제"
        "midtermScore" -> "중간"
        "finalScore" -> "기말"
        else -> target
    }

    private fun currentWeekLabel(): String = if (state.turnIndex < events.size) events[state.turnIndex].week.toString().padStart(2, '0') else "16"
    private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString()
    private fun clamp(value: Int): Int = min(100, max(0, value))
    private fun shortMoney(value: Int): String = if (value >= 10000) "${value / 10000}만" else "${value}원"
    private fun normalizeMoney(value: Int): Int = when {
        value >= 60000 -> 100
        value <= 0 -> 0
        else -> (value / 60000.0 * 100).toInt()
    }

    private fun addTitle(title: String) {
        if (!state.titles.contains(title)) state.titles.add(title)
    }

    private fun eventImageRes(event: GameEvent): Int = when {
        event.asset == "week1" -> R.drawable.week_week1_start
        event.asset == "week2" -> R.drawable.week_week2_opening_party
        event.asset == "week3" -> R.drawable.week_week3_mt
        event.asset == "week4" -> R.drawable.week_week4_team_project
        event.asset == "week5" -> R.drawable.week_week5_assignment_pile
        event.asset == "week7" -> R.drawable.week_week7_midterm
        event.asset == "week8" -> R.drawable.week_week8_festival
        event.asset == "week9" -> R.drawable.week_week9_sports_day
        event.asset == "week11" -> R.drawable.week_week11_self_holiday
        event.asset == "week14" -> R.drawable.week_week14_final
        event.asset == "week15" -> R.drawable.week_week15_end
        event.asset == "week16" -> R.drawable.week_week16_grade_check
        event.asset == "lms" -> R.drawable.banner_random_lms
        event.asset == "solo" -> R.drawable.banner_random_solo_meal
        event.asset == "team" -> R.drawable.event_team_project
        else -> R.drawable.banner_random_balance
    }

    private fun chatIconRes(speaker: String): Int = when (speaker.uppercase()) {
        "PROFESSOR" -> R.drawable.avatar_professor
        "LMS", "LMS BOT" -> R.drawable.avatar_lms
        "TEAMMATE" -> R.drawable.avatar_teammate
        "FRIEND" -> R.drawable.avatar_friend
        "SYSTEM" -> R.drawable.avatar_system
        else -> R.drawable.avatar_player
    }

    private fun speakerLabel(avatar: String): String = when (avatar.uppercase()) {
        "PROFESSOR" -> "PROFESSOR"
        "LMS", "LMS BOT" -> "LMS BOT"
        "TEAMMATE" -> "TEAMMATE"
        "FRIEND" -> "FRIEND"
        "SYSTEM" -> "SYSTEM"
        else -> "PLAYER"
    }

    private fun endingBadgeRes(category: String): Int = when (category) {
        "academic" -> R.drawable.badge_academic
        "danger" -> R.drawable.badge_danger
        "rare" -> R.drawable.badge_rare
        "survival" -> R.drawable.badge_survival
        else -> R.drawable.badge_normal
    }

    private fun playSfx(soundId: Int) {
        if (soundId == 0 || sfxVolume <= 0) return
        val volume = sfxVolume / 100f
        soundPool.play(soundId, volume, volume, 1, 0, 1f)
    }

    private fun playClick() = playSfx(clickSound)
    private fun playNext() = playSfx(nextSound)
    private fun playSummary() = playSfx(summarySound)

    private fun MediaPlayer.setVolumePercent(percent: Int) {
        val volume = percent.coerceIn(0, 100) / 100f
        setVolume(volume, volume)
    }

    private fun saveAudioSettings() {
        getSharedPreferences(saveName, Context.MODE_PRIVATE).edit()
            .putInt("bgmVolume", bgmVolume)
            .putInt("sfxVolume", sfxVolume)
            .apply()
    }

    private fun weightedPick(outcomes: List<Outcome>): Outcome {
        val total = outcomes.sumOf { it.weight }
        var roll = Random.nextInt(total)
        outcomes.forEach {
            roll -= it.weight
            if (roll < 0) return it
        }
        return outcomes.last()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun statusBarHeight(): Int {
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
    }

    private fun buildEvents(): List<GameEvent> = listOf(
        event(1, "개강", "SYSTEM", "SYSTEM", "week1", listOf("개강했다.", "방학 동안 다짐했던 “이번 학기는 진짜 열심히”가 등장했다.", "지속 시간은 약 3일로 예상된다."),
            option("첫 수업부터 앞자리에 앉는다", "첫 수업부터 앞자리에 앉았다.\n초심자의 눈빛이 잠깐 빛났다.", listOf(Effect("grade", 8), Effect("mental", -5), Effect("professorAggro", -5)), "초심자 버프"),
            option("적당히 뒷자리에 앉는다", "뒷자리는 안전했다.\n칠판은 멀었지만 마음은 가까스로 살아 있었다.", listOf(Effect("mental", 3), Effect("grade", 2), Effect("stamina", 2))),
            option("수강정정을 노린다", "포털 새로고침은 생각보다 운동이다.", outcomes = listOf(
                Outcome(40, "꿀강을 발견했다.\n포털이 오늘만큼은 인간적이었다.", listOf(Effect("grade", 8), Effect("mental", 5))),
                Outcome(60, "빈자리는 없었다.\n남은 건 월요일 1교시뿐이었다.", listOf(Effect("mental", -8), Effect("stamina", -5)))
            )),
            option("개강을 부정한다", "당신은 개강을 부정했다.\n현실은 출석부를 들고 있었다.", listOf(Effect("mental", 10), Effect("grade", -5)), "개강 3일 천하")
        ),
        event(2, "개총", "FRIEND", "FRIEND", "week2", listOf("학과 단톡방에 공지가 올라왔다.", "“오늘 개총 있습니다! 다들 꼭 참석해주세요~”", "‘꼭’이라는 단어가 수상하다."),
            option("개총에 참석한다", "당신은 개총에 갔다.\n이름은 외웠는지 모르겠지만 얼굴은 몇 개 저장됐다.", listOf(Effect("social", 15), Effect("money", -15000), Effect("stamina", -10))),
            option("밥만 먹고 빠진다", "탈출 루트를 계산했다.", outcomes = listOf(
                Outcome(60, "당신은 밥만 먹고 조용히 빠졌다.\n탈출 루트가 아름다웠다.", listOf(Effect("social", 5), Effect("money", -8000), Effect("mental", 3))),
                Outcome(40, "2차에 끌려갔다.\n‘잠깐’은 대학가에서 가장 위험한 단어다.", listOf(Effect("social", 12), Effect("money", -20000), Effect("stamina", -15)))
            )),
            option("집에 일이 있다고 한다", "집에는 일이 없었다.\n하지만 침대는 있었다.", listOf(Effect("stamina", 5), Effect("mental", 3), Effect("social", -5))),
            option("단톡방을 읽씹한다", "당신은 단톡방을 읽씹했다.\n읽음 표시는 작았지만 존재감은 컸다.", listOf(Effect("mental", 8), Effect("social", -10)), "사회적 은신술")
        ),
        event(3, "MT 가는 날", "TEAMMATE", "TEAMMATE", "week3", listOf("MT 버스가 출발했다.", "당신은 아직도 왜 신청했는지 기억나지 않는다."),
            option("풀참한다", "당신은 MT에 풀참했다.\n박수는 커졌고 체력은 사라졌다.", listOf(Effect("social", 25), Effect("stamina", -25), Effect("money", -20000), Effect("mental", -5)), "MT 이후 기억상실자"),
            option("구석에서 생존한다", "구석은 평화로웠다.\n아무도 당신을 몰랐지만, 아무도 당신을 괴롭히지 않았다.", listOf(Effect("social", 8), Effect("stamina", -10), Effect("mental", 3))),
            option("게임 사회자를 맡는다", "당신은 사회자가 되었다.\n마이크는 무거웠고 모두가 당신을 기억하게 됐다.", listOf(Effect("social", 30), Effect("mental", -15), Effect("stamina", -15)), "학과 광대"),
            option("불참한다", "당신은 불참했다.\n단체 사진 속 빈자리가 당신을 닮았다.", listOf(Effect("stamina", 15), Effect("social", -15), Effect("mental", 5)))
        ),
        simpleEvent(4, "팀 프로젝트", "PROFESSOR", "week4", "교수님이 조별 발표를 선언했다.", listOf(
            "아는 사람과 조를 짠다" to listOf(Effect("social", 5), Effect("grade", 5), Effect("mental", 2)),
            "랜덤 조에 맡긴다" to listOf(Effect("assignment", 4), Effect("mental", -8)),
            "내가 조장을 한다" to listOf(Effect("grade", 10), Effect("mental", -20), Effect("assignment", 8)),
            "존재감을 지운다" to listOf(Effect("mental", 5), Effect("assignment", -10), Effect("social", -5))
        )),
        simpleEvent(5, "첫 과제 더미", "LMS", "week5", "과제가 쌓이기 시작했다. 이 생각이 가장 위험하다.", listOf(
            "주말에 처리한다" to listOf(Effect("assignment", 12), Effect("grade", 5), Effect("mental", -10)),
            "마감 전날의 나를 믿는다" to listOf(Effect("mental", 5), Effect("assignment", -5)),
            "친구와 분담한다" to listOf(Effect("social", 5), Effect("assignment", 6)),
            "과제를 까먹는다" to listOf(Effect("assignment", -15), Effect("professorAggro", 10))
        )),
        simpleEvent(5, "혼밥 이벤트", "PLAYER", "solo", "친구들이 모두 수업이 다르다. 학식당에 혼자 들어섰다.", listOf(
            "당당하게 혼밥한다" to listOf(Effect("mental", 3), Effect("money", -4500)),
            "편의점으로 도망간다" to listOf(Effect("money", -3000), Effect("mental", 5), Effect("stamina", 3)),
            "아는 사람을 찾는 척 걷는다" to listOf(Effect("stamina", -5), Effect("mental", -3), Effect("social", 3)),
            "배고픔을 철학으로 승화한다" to listOf(Effect("stamina", -10), Effect("mental", -5))
        )),
        simpleEvent(6, "중간고사 전야", "SYSTEM", "week7", "중간고사가 3일 남았다. 파일명이 모두 비슷하다.", listOf(
            "밤샘 공부한다" to listOf(Effect("grade", 15), Effect("stamina", -25), Effect("mental", -8)),
            "족보를 구한다" to listOf(Effect("grade", 10), Effect("social", 5), Effect("money", -3000)),
            "요약본만 본다" to listOf(Effect("grade", 5), Effect("mental", 5)),
            "내일의 나에게 맡긴다" to listOf(Effect("mental", 10), Effect("grade", -15))
        )),
        examEvent(7, "중간고사", false),
        simpleEvent(8, "대학 축제", "FRIEND", "week8", "중간고사가 끝났다. 캠퍼스에 푸드트럭과 무대 조명이 들어왔다.", listOf(
            "무대 앞에서 즐긴다" to listOf(Effect("social", 15), Effect("mental", 10), Effect("stamina", -12)),
            "푸드트럭을 돈다" to listOf(Effect("money", -12000), Effect("mental", 8)),
            "학과 부스를 돕는다" to listOf(Effect("social", 12), Effect("stamina", -10), Effect("grade", 3)),
            "축제를 피해 도서관에 간다" to listOf(Effect("grade", 8), Effect("mental", -3), Effect("social", -5))
        )),
        simpleEvent(9, "체육대회", "TEAMMATE", "week9", "구경만 하러 왔는데 명단에 이름이 있다.", listOf(
            "계주에 나간다" to listOf(Effect("social", 15), Effect("stamina", -20)),
            "피구에 끌려간다" to listOf(Effect("social", 10), Effect("stamina", -15)),
            "응원만 한다" to listOf(Effect("social", 8), Effect("mental", 3)),
            "학식 먹으러 탈주한다" to listOf(Effect("mental", 10), Effect("social", -5), Effect("money", -4500))
        )),
        simpleEvent(10, "팀플 중간 점검", "TEAMMATE", "team", "단톡방에 “다들 어디까지 하셨어요?”가 올라왔다. 아무도 대답하지 않았다.", listOf(
            "회의를 주도한다" to listOf(Effect("assignment", 12), Effect("grade", 5), Effect("mental", -15)),
            "역할만 다시 확인한다" to listOf(Effect("assignment", 5), Effect("mental", -5)),
            "조원들을 믿어본다" to listOf(Effect("mental", 5), Effect("assignment", -8)),
            "교수님께 보고한다" to listOf(Effect("grade", 5), Effect("professorAggro", -5), Effect("social", -10))
        )),
        simpleEvent(10, "LMS 알림 폭격", "LMS", "lms", "새 공지, 새 과제, 새 자료, 수정 공지가 한 번에 울렸다. 심장이 먼저 반응했다.", listOf(
            "하나씩 확인한다" to listOf(Effect("assignment", 6), Effect("grade", 3), Effect("mental", -8)),
            "나중에 확인한다" to listOf(Effect("mental", 5), Effect("assignment", -5)),
            "친구에게 요약을 부탁한다" to listOf(Effect("social", 3), Effect("assignment", 2), Effect("mental", -2)),
            "알림을 끈다" to listOf(Effect("mental", 10), Effect("assignment", -10), Effect("professorAggro", 5))
        )),
        simpleEvent(11, "자휴 유혹", "PLAYER", "week11", "수업까지 3분 남았다. 엘리베이터는 만원이다. 운명이 묻는다. “굳이?”", listOf(
            "그래도 간다" to listOf(Effect("attendance", 8), Effect("grade", 4), Effect("mental", -6)),
            "자휴한다" to listOf(Effect("mental", 15), Effect("attendance", -10), Effect("professorAggro", 5)),
            "친구에게 묻는다" to listOf(Effect("mental", -4), Effect("attendance", -4)),
            "건물 앞에서 고민한다" to listOf(Effect("stamina", -3), Effect("mental", -3))
        )),
        simpleEvent(12, "발표 / 레포트 시즌", "TEAMMATE", "team", "발표 하루 전. 조원이 자신이 맡은 부분을 다시 묻는다.", listOf(
            "발표 담당을 맡는다" to listOf(Effect("grade", 12), Effect("assignment", 10), Effect("mental", -18)),
            "PPT 담당을 맡는다" to listOf(Effect("assignment", 10), Effect("stamina", -12), Effect("mental", -10)),
            "자료조사만 한다" to listOf(Effect("assignment", 5), Effect("mental", -5)),
            "최대한 숨어 있는다" to listOf(Effect("mental", 5), Effect("assignment", -10), Effect("social", -5))
        )),
        simpleEvent(13, "기말고사 전야", "SYSTEM", "week14", "중간고사 때 했던 다짐이 다시 등장했다. 유효기간은 짧아 보인다.", listOf(
            "도서관에 간다" to listOf(Effect("grade", 15), Effect("stamina", -10), Effect("mental", -5)),
            "카페에 간다" to listOf(Effect("grade", 8), Effect("money", -6000), Effect("mental", 2)),
            "집에서 공부한다" to listOf(Effect("grade", 5), Effect("stamina", 3)),
            "친구와 스터디한다" to listOf(Effect("grade", 10), Effect("social", 5))
        )),
        examEvent(14, "기말고사", true),
        simpleEvent(15, "종강", "FRIEND", "week15", "자유가 찾아왔다. 하지만 성적 확인이라는 최종 보스가 남아 있다.", listOf(
            "종강 파티에 간다" to listOf(Effect("social", 15), Effect("money", -20000), Effect("mental", 10)),
            "집에서 기절한다" to listOf(Effect("stamina", 20), Effect("mental", 10), Effect("social", -3)),
            "다음 학기 계획을 세운다" to listOf(Effect("mental", 5), Effect("grade", 2)),
            "아무것도 안 한다" to listOf(Effect("mental", 15), Effect("stamina", 5))
        )),
        simpleEvent(16, "성적 확인", "SYSTEM", "week16", "포털 로그인 버튼이 당신을 노려본다. 확인하시겠습니까?", listOf(
            "바로 확인한다" to listOf(Effect("mental", -5)),
            "친구 성적부터 묻는다" to listOf(Effect("social", 2), Effect("mental", -8)),
            "하루 미룬다" to listOf(Effect("mental", 5)),
            "부모님 연락을 차단한다" to listOf(Effect("mental", 3), Effect("social", -2))
        ))
    )

    private fun event(week: Int, title: String, speaker: String, avatar: String, asset: String, lines: List<String>, vararg options: EventOption) =
        GameEvent(week, title, speaker, avatar, asset, lines, EventKind.Normal, options.toList())

    private fun simpleEvent(week: Int, title: String, speaker: String, asset: String, intro: String, options: List<Pair<String, List<Effect>>>) =
        GameEvent(week, title, speaker, speaker, asset, listOf(intro), EventKind.Normal, options.map {
            EventOption(it.first, "${it.first} 선택.\n당신은 선택했고, 상태창은 조용히 숫자를 바꿨다.", it.second)
        })

    private fun examEvent(week: Int, title: String, isFinal: Boolean): GameEvent =
        GameEvent(week, title, "PROFESSOR", "PROFESSOR", if (isFinal) "week14" else "week7", listOf("시험지가 배부되었다.", "분명 배운 내용이다. 하지만 당신은 배운 적 없는 표정이다."), if (isFinal) EventKind.Final else EventKind.Midterm, listOf(
            EventOption("아는 문제부터 푼다", "아는 문제부터 풀었다.\n아는 문제가 있다는 사실이 위로가 됐다.", listOf(Effect(if (isFinal) "finalBonus" else "midtermBonus", 10), Effect("mental", -5))),
            EventOption("찍기의 신에게 기도한다", "기도는 짧고 OMR은 길었다.", outcomes = listOf(
                Outcome(30, "찍기의 신이 응답했다.\n답안지가 잠깐 빛난 것 같았다.", listOf(Effect(if (isFinal) "finalBonus" else "midtermBonus", 15), Effect("mental", 5))),
                Outcome(70, "신은 바빴다.\n당신의 OMR은 혼자였다.", listOf(Effect(if (isFinal) "finalBonus" else "midtermBonus", -5), Effect("mental", -5)))
            )),
            EventOption("교수님의 말투를 떠올린다", "교수님의 말투가 머릿속에 울렸다.\n이게 공부인지 생존 본능인지 모르겠다.", listOf(Effect(if (isFinal) "finalBonus" else "midtermBonus", 8))),
            EventOption("옆 사람 속도를 보고 절망한다", "옆 사람은 벌써 뒷장을 넘겼다.\n당신은 아직 이름을 예쁘게 쓰고 있었다.", listOf(Effect(if (isFinal) "finalBonus" else "midtermBonus", -5), Effect("mental", -15)))
        ))

    private fun option(label: String, result: String, effects: List<Effect> = emptyList(), title: String? = null, outcomes: List<Outcome>? = null) =
        EventOption(label, result, effects, outcomes, title)
}

private enum class EventKind { Normal, Midterm, Final }

private data class GameState(
    var playerName: String = "익명의 대학생",
    var department: String = "미정학과",
    var turnIndex: Int = 0,
    var stats: Stats = Stats(),
    var hidden: HiddenStats = HiddenStats(),
    var titles: MutableList<String> = mutableListOf(),
    var history: MutableList<String> = mutableListOf()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("playerName", playerName)
        put("department", department)
        put("turnIndex", turnIndex)
        put("stats", stats.toJson())
        put("hidden", hidden.toJson())
        put("titles", JSONArray(titles))
        put("history", JSONArray(history))
    }

    companion object {
        fun fromJson(json: JSONObject): GameState = GameState(
            playerName = json.optString("playerName", "익명의 대학생"),
            department = json.optString("department", "미정학과"),
            turnIndex = json.optInt("turnIndex", 0),
            stats = Stats.fromJson(json.optJSONObject("stats") ?: JSONObject()),
            hidden = HiddenStats.fromJson(json.optJSONObject("hidden") ?: JSONObject()),
            titles = json.optJSONArray("titles").toStringList(),
            history = json.optJSONArray("history").toStringList()
        )
    }
}

private data class Stats(
    var grade: Int = 50,
    var mental: Int = 70,
    var stamina: Int = 70,
    var money: Int = 60000,
    var social: Int = 35,
    var professorAggro: Int = 10
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("grade", grade)
        put("mental", mental)
        put("stamina", stamina)
        put("money", money)
        put("social", social)
        put("professorAggro", professorAggro)
    }

    companion object {
        fun fromJson(json: JSONObject): Stats = Stats(
            grade = json.optInt("grade", 50),
            mental = json.optInt("mental", 70),
            stamina = json.optInt("stamina", 70),
            money = json.optInt("money", 60000),
            social = json.optInt("social", 35),
            professorAggro = json.optInt("professorAggro", 10)
        )
    }
}

private data class HiddenStats(
    var attendance: Int = 80,
    var assignment: Int = 50,
    var midtermScore: Int? = null,
    var finalScore: Int? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("attendance", attendance)
        put("assignment", assignment)
        put("midtermScore", midtermScore)
        put("finalScore", finalScore)
    }

    companion object {
        fun fromJson(json: JSONObject): HiddenStats = HiddenStats(
            attendance = json.optInt("attendance", 80),
            assignment = json.optInt("assignment", 50),
            midtermScore = json.optNullableInt("midtermScore"),
            finalScore = json.optNullableInt("finalScore")
        )
    }
}

private data class GameEvent(
    val week: Int,
    val title: String,
    val speaker: String,
    val avatar: String,
    val asset: String,
    val lines: List<String>,
    val kind: EventKind,
    val options: List<EventOption>
)

private data class EventOption(
    val label: String,
    val resultText: String,
    val effects: List<Effect> = emptyList(),
    val outcomes: List<Outcome>? = null,
    val title: String? = null
)

private data class Outcome(val weight: Int, val text: String, val effects: List<Effect>, val title: String? = null)
private data class Effect(val target: String, val value: Int)
private data class StatusItem(val name: String, val value: String, val resId: Int)
private data class ChoiceResult(val optionLabel: String, val text: String, val effects: List<Effect>)
private data class Ending(val title: String, val category: String, val text: String)
private data class FinalResult(val score: Int, val ending: Ending)

private class SegmentedProgressView(context: Context) : View(context) {
    var max: Int = 18
        set(value) {
            field = value.coerceAtLeast(1)
            invalidate()
        }
    var value: Int = 0
        set(value) {
            field = value.coerceIn(0, max)
            invalidate()
        }

    private val paint = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }

    override fun onDraw(canvas: Canvas) {
        val h = height.coerceAtLeast(1)
        paint.color = Colors.black
        canvas.drawRect(0f, 0f, width.toFloat(), h.toFloat(), paint)
        paint.color = Colors.panelAlt
        canvas.drawRect(3f, 3f, (width - 3).toFloat(), (h - 3).toFloat(), paint)
        val gap = 2f
        val usable = width - 8f
        val segmentWidth = ((usable - gap * (max - 1)) / max).coerceAtLeast(2f)
        var x = 4f
        for (i in 1..max) {
            paint.color = if (i <= value) Colors.mint else Color.argb(72, 189, 182, 255)
            canvas.drawRect(x, 3f, x + segmentWidth, (h - 3).toFloat(), paint)
            x += segmentWidth + gap
        }
    }
}

private class GridBackgroundDrawable : Drawable() {
    private val fill = Paint().apply { color = Colors.void; style = Paint.Style.FILL; isAntiAlias = false }
    private val grid = Paint().apply { color = Color.argb(46, 105, 87, 190); strokeWidth = 1f; isAntiAlias = false }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRect(b, fill)
        var x = b.left
        while (x <= b.right) {
            canvas.drawLine(x.toFloat(), b.top.toFloat(), x.toFloat(), b.bottom.toFloat(), grid)
            x += 24
        }
        var y = b.top
        while (y <= b.bottom) {
            canvas.drawLine(b.left.toFloat(), y.toFloat(), b.right.toFloat(), y.toFloat(), grid)
            y += 24
        }
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; grid.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { fill.colorFilter = colorFilter; grid.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

private class PixelFrameDrawable(
    private val fill: Int,
    private val accent: Int,
    private val shadow: Int,
    private val stripe: Boolean,
    density: Float
) : Drawable() {
    private val shadowOffset = (5 * density).toInt().coerceAtLeast(4)
    private val border = (3 * density).toInt().coerceAtLeast(3)
    private val inner = (2 * density).toInt().coerceAtLeast(2)
    private val stripeStep = (8 * density).toInt().coerceAtLeast(6)
    private val paint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = false }
    private val strokePaint = Paint().apply { style = Paint.Style.STROKE; isAntiAlias = false }

    override fun draw(canvas: Canvas) {
        val b = Rect(bounds)
        if (b.width() <= shadowOffset || b.height() <= shadowOffset) return
        paint.color = shadow
        canvas.drawRect((b.left + shadowOffset).toFloat(), (b.top + shadowOffset).toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
        val frame = Rect(b.left, b.top, b.right - shadowOffset, b.bottom - shadowOffset)
        paint.color = fill
        canvas.drawRect(frame, paint)
        strokePaint.strokeWidth = border.toFloat()
        strokePaint.color = Colors.black
        canvas.drawRect(frame, strokePaint)
        val accentRect = Rect(frame.left + border, frame.top + border, frame.right - border, frame.bottom - border)
        strokePaint.strokeWidth = inner.toFloat()
        strokePaint.color = accent
        canvas.drawRect(accentRect, strokePaint)
        if (stripe) {
            paint.color = Color.argb(28, 189, 182, 255)
            var x = accentRect.left + stripeStep
            while (x < accentRect.right) {
                canvas.drawRect(x.toFloat(), (accentRect.top + inner).toFloat(), (x + 1).toFloat(), (accentRect.bottom - inner).toFloat(), paint)
                x += stripeStep
            }
            paint.color = Color.argb(24, 0, 0, 0)
            var y = accentRect.top + stripeStep
            while (y < accentRect.bottom) {
                canvas.drawRect((accentRect.left + inner).toFloat(), y.toFloat(), (accentRect.right - inner).toFloat(), (y + 1).toFloat(), paint)
                y += stripeStep
            }
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; strokePaint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter; strokePaint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}

private fun JSONArray?.toStringList(): MutableList<String> {
    if (this == null) return mutableListOf()
    return MutableList(length()) { index -> optString(index) }
}

private fun JSONObject.optNullableInt(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null

private object Colors {
    val void = Color.rgb(5, 8, 28)
    val panel = Color.rgb(29, 20, 72)
    val panelAlt = Color.rgb(15, 18, 48)
    val purple = Color.rgb(91, 61, 245)
    val gold = Color.rgb(255, 207, 77)
    val mint = Color.rgb(102, 230, 230)
    val coral = Color.rgb(255, 105, 155)
    val danger = Color.rgb(255, 80, 118)
    val lavender = Color.rgb(189, 182, 255)
    val white = Color.rgb(245, 245, 255)
    val black = Color.rgb(0, 0, 0)
}
