package kr.team4.smishing

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kr.team4.smishing.Ui.add
import kr.team4.smishing.Ui.addFill

/**
 * 문자 속 링크를 누르면 가장 먼저 열리는 화면(디자인: KoK 앱 UI 리디자인 v3).
 * 공식 도메인 → 알림 카드 후 바로 열기 / 그 외 → '검사 중' 시트 → 서버 판정
 *   안전 → 시트에서 '여는 중' 후 열기, 주의 → 열지 묻는 시트, 위험 → 경고 화면,
 *   판단 불가·서버 응답 없음 → '확인하지 못했습니다' 화면 (검사 없이 그냥 열지 않는다)
 */
class LinkActivity : Activity() {
    private lateinit var root: FrameLayout
    private val main = Handler(Looper.getMainLooper())
    private var request = 0  // 다시 검사할 때 이전 요청 결과를 무시하기 위한 번호
    private var onShown: (() -> Unit)? = null  // 창이 화면에 나타났을 때 한 번 실행
    private var enterDone = false  // 창이 열리는 애니메이션이 끝났는지

    // 검사 중 시트(안전 판정이 나면 같은 시트를 '안전한 링크입니다'로 바꾼다)
    private var sheetImage: ImageView? = null
    private var sheetTitle: TextView? = null
    private var sheetSub: TextView? = null
    private var sheetFooter: LinearLayout? = null

    companion object {
        private val STEPS = listOf(
            "단축 주소 풀기" to R.drawable.ic_l_gem,
            "알려진 피싱 목록 확인" to R.drawable.ic_l_list,
            "AI 위험 점수 계산" to R.drawable.ic_l_sparkles,
        )
        private const val STEP_MS = 450L  // 단계 표시 간격(최소 표시 시간 = 3단계 + 0.25초)
        private const val CARD_MS = 900L   // 알림 카드를 보여 주는 시간
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** 창이 열리는 애니메이션이 끝나 화면에 완전히 보이게 된 때 */
    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        enterDone = true
        onShown?.let { onShown = null; it() }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        val url = intent?.data?.toString()
        if (url.isNullOrBlank()) { finish(); return }
        check(url)
    }

    private fun check(url: String) {
        val host = Uri.parse(url).host.orEmpty()
        if (Whitelist(this).isOfficial(host)) {  // 휴대폰 안에서 바로 통과(서버로 보내지 않음)
            History.add(this, defang(url), Verdict.OFFICIAL, null, "공식 기관·기업 주소입니다.", "휴대폰에서 확인")
            root.removeAllViews()
            root.setBackgroundColor(0)
            showCard(officialIcon(), "공식 기관 주소입니다", "바로 열었어요", inkCircle(R.drawable.ic_l_shield))
            main.postDelayed({ openAndFinish(url) }, CARD_MS)
            return
        }
        val my = ++request
        val steps = showChecking(url)
        // 시간은 시트가 실제로 화면에 그려진 뒤부터 센다(첫 화면이 늦게 뜨는 휴대폰에서도 단계가 보이도록)
        var shownAt = 0L
        var result: Pair<CheckResult?, Boolean>? = null
        val finishIfReady = {
            val got = result
            if (got != null && shownAt > 0 && my == request && !isFinishing) {
                val wait = (STEP_MS * 3 + 250) - (System.currentTimeMillis() - shownAt)
                main.postDelayed({ if (my == request && !isFinishing) onResult(url, got.first) }, maxOf(0, wait))
            }
        }
        // 창이 열리는 애니메이션이 끝난 뒤부터 단계를 진행한다.
        // 시스템이 창을 띄우는 동안(전환 애니메이션) 시간을 세면 검사 화면이 안 보이고 바로 결과로 넘어간다
        var started = false
        val start = {
            if (!started && my == request) {
                started = true
                shownAt = System.currentTimeMillis()
                for (i in 1..3) main.postDelayed({ if (my == request) steps(i) }, STEP_MS * i)
                finishIfReady()
            }
        }
        onShown = { main.postDelayed({ start() }, 150) }
        if (enterDone) onShown?.let { onShown = null; it() }  // 이미 떠 있는 창에서 다시 검사할 때
        main.postDelayed({ start() }, 3000)  // 알림이 오지 않아도 3초 뒤에는 진행
        Thread {
            val r = Api.check(this, url)
            main.post { result = r to true; finishIfReady() }
        }.start()
    }

    private fun onResult(url: String, r: CheckResult?) {
        val v = if (r == null) Verdict.UNKNOWN else Verdict.of(r.verdict)
        val reason = when {
            r == null -> "검사 서버가 응답하지 않았습니다."
            r.reasons.isNotEmpty() -> r.reasons.first()
            else -> "AI 위험 점수 ${r.score ?: 0}점 · 특이한 점이 없습니다."
        }
        History.add(this, defang(url), v, r?.score, reason, if (r == null) "서버 응답 없음" else sourceLabel(r.source, v))
        when (v) {
            Verdict.SAFE, Verdict.OFFICIAL -> showSafe(url, r!!)
            Verdict.CAUTION -> showCaution(url, r!!)  // 바로 열지 않고 이유를 보여 준 뒤 사용자가 고르게 한다
            Verdict.DANGER -> showDanger(url, r!!)
            Verdict.UNKNOWN -> showUnknown(url, r)
        }
    }

    private fun openAndFinish(url: String) {
        if (!Browser.open(this, url)) toast("링크를 열 브라우저가 없습니다. Chrome을 설치해 주세요.", long = true)
        finish()
    }

    private fun closeSafely() {
        root.removeAllViews()
        root.setBackgroundColor(0)
        showCard(inkCircle(R.drawable.ic_l_shield, 48), "링크를 열지 않았어요", "위험한 링크를 열기 전에 막았어요", null)
        main.postDelayed({ finish() }, CARD_MS)
    }

    private fun browserName() = Browser.pick(this)?.let { Browser.label(this, it) } ?: "브라우저"

    private fun toast(s: String, long: Boolean = false) =
        Toast.makeText(applicationContext, s, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun lightStatusBar(light: Boolean) {
        window.insetsController?.setSystemBarsAppearance(
            if (light) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
    }

    /** 상태 표시줄·내비게이션 막대 높이만큼 위·아래 여백을 더한다 */
    private fun insets(top: View?, bottom: View?) {
        val t0 = top?.paddingTop ?: 0
        val b0 = bottom?.paddingBottom ?: 0
        root.setOnApplyWindowInsetsListener { _, ins ->
            val bars = ins.getInsets(WindowInsets.Type.systemBars())
            top?.setPadding(top.paddingLeft, t0 + bars.top, top.paddingRight, top.paddingBottom)
            bottom?.setPadding(bottom.paddingLeft, bottom.paddingTop, bottom.paddingRight, b0 + bars.bottom)
            ins
        }
        root.requestApplyInsets()
    }

    private fun dp(v: Number) = Ui.dp(this, v)

    // ---------- 알림 카드(안전·공식으로 열 때, 열지 않았을 때) ----------

    private fun showCard(lead: View, title: String, sub: String, trail: View?) {
        val card = Ui.row(this, 14).apply {
            background = Ui.rounded(context, C.WHITE, 26)
            elevation = dp(10).toFloat()
            outlineSpotShadowColor = 0x66305BFF
            Ui.pad(this, 14, 14, 18, 14)
        }
        card.addView(lead)
        val t = Ui.col(this, 2)
        t.add(Ui.text(this, title, 17, C.INK, 800))
        t.add(Ui.text(this, sub, 14, C.G500))
        card.add(t, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        if (trail != null) card.addView(trail)
        val wrap = FrameLayout(this).apply { Ui.pad(this, 16, 12, 16, 0) }
        wrap.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(wrap, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        insets(wrap, null)
        card.translationY = -dp(120).toFloat()
        card.alpha = 0f
        card.animate().translationY(0f).alpha(1f).setDuration(260).start()
    }

    private fun checkCircle(sizeDp: Int = 26) = FrameLayout(this).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.BLUE) }
        addView(Ui.icon(context, R.drawable.ic_l_check, sizeDp * 11 / 20, C.WHITE).apply {
            layoutParams = FrameLayout.LayoutParams(dp(sizeDp * 11 / 20), dp(sizeDp * 11 / 20), Gravity.CENTER)
        })
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun inkCircle(icon: Int, sizeDp: Int = 30) = FrameLayout(this).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.INK) }
        addView(Ui.icon(context, icon, sizeDp / 2, C.WHITE).apply {
            layoutParams = FrameLayout.LayoutParams(dp(sizeDp / 2), dp(sizeDp / 2), Gravity.CENTER)
        })
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun officialIcon() = Ui.image(this, R.drawable.kok_toast_icon, 52, 52)
    private fun otterFace() = Ui.image(this, R.drawable.kok_toast_face, 52, 52)

    // ---------- ① 검사 중 (아래에서 올라오는 시트) ----------

    private fun showChecking(url: String): (Int) -> Unit {
        root.removeAllViews()
        root.setBackgroundColor(C.SCRIM)
        lightStatusBar(false)
        val sheet = Ui.col(this, 14).apply { background = Ui.topRounded(context, C.WHITE, 30) }
        Ui.pad(sheet, 20, 12, 20, 24)
        sheet.addView(handleBar())  // add()는 크기를 덮어써 막대가 화면 전체로 늘어난다
        val img = Ui.image(this, R.drawable.kok_checking, 210)
        sheet.add(img, ViewGroup.LayoutParams.MATCH_PARENT)
        (img.layoutParams as LinearLayout.LayoutParams).height = dp(150)
        sheetImage = img
        sheetTitle = Ui.text(this, "링크를 검사하고 있어요", 21, C.INK, 800, center = true)
        sheet.add(sheetTitle!!)
        sheetSub = Ui.text(this, "", 14, C.G500, 600, center = true).apply { visibility = View.GONE }
        sheet.add(sheetSub!!)
        sheet.add(urlPill(url), ViewGroup.LayoutParams.WRAP_CONTENT).also {
            (it.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
        }

        val list = Ui.col(this, 10)
        val rows = STEPS.map { (name, ic) ->
            val row = Ui.row(this, 12)
            Ui.pad(row, 12, 10, 14, 10)
            row.minimumHeight = dp(54)
            val tile = Ui.iconTile(this, ic, 34, 18, C.WHITE, 10, C.BLUE)
            val label = Ui.text(this, name, 16, C.INK, 700)
            val status = Ui.text(this, "", 13, C.BLUE, 700)
            val end = FrameLayout(this)
            row.addView(tile)
            row.add(label, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.add(status, ViewGroup.LayoutParams.WRAP_CONTENT)
            row.addView(end, LinearLayout.LayoutParams(dp(26), dp(26)))
            list.add(row)
            StepRow(row, tile, label, status, end)
        }
        sheet.add(list)
        val footer = Ui.row(this, 6).apply { gravity = Gravity.CENTER }
        footer.addView(Ui.icon(this, R.drawable.ic_l_eye_off, 16, C.G500))
        footer.add(Ui.text(this, "페이지를 열지 않고 주소만 확인합니다", 14, C.G500), ViewGroup.LayoutParams.WRAP_CONTENT)
        sheetFooter = Ui.col(this, 8).apply { add(footer) }
        sheet.add(sheetFooter!!)
        root.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        insets(null, sheet)
        sheet.translationY = dp(400).toFloat()
        sheet.animate().translationY(0f).setDuration(260).start()

        val update = { step: Int -> rows.forEachIndexed { i, r -> r.set(if (step > i) 2 else if (step == i) 1 else 0, step > 2) } }
        update(0)
        return update
    }

    /** 검사 단계 한 줄. state 0 대기 / 1 확인 중 / 2 완료 */
    private inner class StepRow(val row: LinearLayout, val tile: FrameLayout, val label: TextView,
                                val status: TextView, val end: FrameLayout) {
        fun set(state: Int, allDone: Boolean) {
            end.removeAllViews()
            when (state) {
                2 -> {
                    row.background = Ui.rounded(this@LinkActivity, C.ROW, 16)
                    tile.background = Ui.rounded(this@LinkActivity, C.BLUE_SOFT, 10)
                    (tile.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(C.BLUE)
                    label.setTextColor(C.INK)
                    status.text = if (allDone) "" else "완료"
                    end.addView(checkCircle(24), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
                }
                1 -> {
                    row.background = Ui.rounded(this@LinkActivity, C.WHITE, 16, C.BLUE, 1.5)
                    tile.background = Ui.rounded(this@LinkActivity, C.BLUE, 10)
                    (tile.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(C.WHITE)
                    label.setTextColor(C.INK)
                    status.text = "확인 중"
                    end.addView(ProgressBar(this@LinkActivity).apply {
                        isIndeterminate = true
                        indeterminateTintList = android.content.res.ColorStateList.valueOf(C.BLUE)
                    }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
                }
                else -> {
                    row.background = Ui.rounded(this@LinkActivity, C.ROW, 16)
                    tile.background = Ui.rounded(this@LinkActivity, C.ROW, 10)
                    (tile.getChildAt(0) as ImageView).imageTintList = android.content.res.ColorStateList.valueOf(C.G400)
                    label.setTextColor(C.G500)
                    status.text = ""
                    end.addView(Ui.text(this@LinkActivity, "•••", 13, C.G300, 800, center = true),
                        FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
                }
            }
        }
    }

    private fun handleBar() = View(this).apply {
        background = Ui.rounded(context, C.G200, 3)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL }
    }

    private fun urlPill(url: String) = Ui.ellipsize(Ui.text(this, defang(url), 13, C.G500, mono = true)).apply {
        background = Ui.rounded(context, C.ROW, 10)
        Ui.pad(this, 14, 8, 14, 8)
    }

    // ---------- ①-1 안전: 같은 시트에서 '여는 중' 후 열기 ----------

    private fun showSafe(url: String, r: CheckResult) {
        sheetImage?.setImageResource(R.drawable.kok_safe)
        sheetTitle?.text = "안전한 링크입니다"
        val head = "AI 위험 점수 ${r.score ?: 0}점"
        val tail = r.reasons.firstOrNull()?.let { " · $it" } ?: " · 특이한 점이 없습니다."
        sheetSub?.apply { text = Ui.span(head + tail, head, C.BLUE); visibility = View.VISIBLE }
        val footer = sheetFooter ?: return openAndFinish(url)
        footer.removeAllViews()
        val line = Ui.row(this, 6)
        line.addView(Ui.icon(this, R.drawable.ic_l_globe, 16, C.G600))
        line.add(Ui.text(this, "${browserName()}에서 여는 중…", 14, C.G600, 600), ViewGroup.LayoutParams.WRAP_CONTENT)
        footer.add(line)
        val track = FrameLayout(this).apply { background = Ui.rounded(context, C.BLUE_SOFT, 3) }
        val fill = View(this).apply { background = Ui.rounded(context, C.BLUE, 3) }
        track.addView(fill, FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        footer.add(track, ViewGroup.LayoutParams.MATCH_PARENT, dp(6))
        track.post {
            ValueAnimator.ofInt(0, track.width).apply {
                duration = 700
                addUpdateListener { fill.layoutParams.width = it.animatedValue as Int; fill.requestLayout() }
                start()
            }
        }
        main.postDelayed({
            if (isFinishing) return@postDelayed
            root.removeAllViews()
            root.setBackgroundColor(0)
            showCard(otterFace(), "안전한 링크입니다", "${browserName()}에서 열었어요", checkCircle(30))
            main.postDelayed({ openAndFinish(url) }, 650)
        }, 800)
    }

    // ---------- ②-1 주의 (아래에서 올라오는 확인 창) ----------

    private fun showCaution(url: String, r: CheckResult) {
        root.removeAllViews()
        root.setBackgroundColor(C.SCRIM)
        lightStatusBar(false)
        val score = r.score ?: 45
        val page = Ui.col(this).apply { gravity = Gravity.BOTTOM }

        // 시트 위: 말풍선 + 빼꼼 내다보는 수달
        val top = FrameLayout(this)
        top.addView(Ui.bubble(this, "보낸 사람부터\n확인해 봐요!"), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
            marginEnd = dp(128); topMargin = dp(4)
        })
        top.addView(Ui.image(this, R.drawable.kok_caution, 114), FrameLayout.LayoutParams(
            dp(114), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM).apply { marginEnd = dp(10) })
        page.add(top)

        val sheet = Ui.col(this, 16).apply { background = Ui.topRounded(context, C.WHITE, 30) }
        Ui.pad(sheet, 22, 12, 22, 22)
        sheet.addView(handleBar())  // add()는 크기를 덮어써 막대가 화면 전체로 늘어난다
        val head = Ui.row(this, 14)
        head.addView(Ui.iconTile(this, R.drawable.ic_l_caution, 54, 28, C.AMBER_SOFT, 16, C.AMBER))
        val titles = Ui.col(this, 4)
        titles.add(Ui.text(this, "주의가 필요한 링크예요", 21, C.INK, 800))
        titles.add(Ui.text(this, "위험 점수 $score · 아직 열지 않았어요", 15, C.AMBER, 700))
        head.add(titles, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        sheet.add(head)
        sheet.add(gauge(score))

        val why = Ui.col(this, 10)
        why.add(Ui.text(this, "주의할 점", 14, C.G500, 700))
        val reasons = r.reasons.take(3).ifEmpty { listOf("AI가 의심스러운 주소 형태라고 판단했습니다.") }
        reasons.forEach { why.add(reasonRow(it, C.AMBER, C.AMBER_SOFT)) }
        sheet.add(why)
        sheet.add(urlBox(url))
        sheet.add(Ui.text(this, "보낸 사람이 확실하지 않다면 열지 마세요. 열더라도 개인정보나 결제 정보는 입력하지 마세요.",
            14, C.G600, lineSpacing = 1.3f))

        val grid = Ui.row(this, 10)
        grid.add(Ui.outlineButton(this, "확인하고 열기") { openAnyway(url, danger = false, caution = true) },
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        grid.add(Ui.primaryButton(this, "열지 않기", size = 17, bg = C.INK) { closeSafely() },
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        sheet.add(grid)
        sheet.add(reportLink(url, Verdict.CAUTION, r.score))

        page.add(ScrollView(this).apply { addView(sheet); isVerticalScrollBarEnabled = false })
        root.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        insets(null, sheet)
        page.translationY = dp(500).toFloat()
        page.animate().translationY(0f).setDuration(280).start()
    }

    /** 안전·주의·위험 막대 + 현재 점수 표시 */
    private fun gauge(score: Int): View {
        val box = Ui.col(this, 8)
        val bar = FrameLayout(this)
        val segs = Ui.row(this, 4)
        listOf(40 to 0xFFDCE4F7.toInt(), 30 to C.AMBER_LINE, 30 to C.RED_LINE).forEach { (w, color) ->
            segs.add(View(this).apply { background = Ui.rounded(context, color, 4) }, 0, dp(8), w.toFloat())
        }
        bar.addView(segs, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8), Gravity.CENTER_VERTICAL))
        val knob = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.WHITE); setStroke(dp(4), C.AMBER) }
        }
        bar.addView(knob, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER_VERTICAL))
        bar.post { knob.translationX = (bar.width - dp(24)) * score.coerceIn(0, 100) / 100f }
        box.add(bar, ViewGroup.LayoutParams.MATCH_PARENT, dp(26))
        val labels = Ui.row(this)
        labels.add(Ui.text(this, "안전", 13, C.G500), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        labels.add(Ui.text(this, "주의", 13, C.AMBER, 700, center = true), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        labels.add(Ui.text(this, "위험", 13, C.G500).apply { gravity = Gravity.END }, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        box.add(labels)
        return box
    }

    // ---------- ② 위험 경고 ----------

    private fun showDanger(url: String, r: CheckResult) {
        val score = r.score ?: 100
        val header = FrameLayout(this).apply { setBackgroundColor(C.RED); clipChildren = false }
        // 배경 장식: 오른쪽 위 큰 원, 수달 뒤 옅은 고리
        header.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(C.RED_LIGHT) } },
            FrameLayout.LayoutParams(dp(300), dp(300), Gravity.END or Gravity.TOP).apply { topMargin = -dp(110); marginEnd = -dp(90) })
        header.addView(View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0); setStroke(dp(1), 0x40FFFFFF) }
        }, FrameLayout.LayoutParams(dp(250), dp(250), Gravity.END or Gravity.BOTTOM).apply { bottomMargin = -dp(90); marginEnd = -dp(20) })

        val info = Ui.col(this, 10)
        Ui.pad(info, 22, 24, 22, 26)
        info.addView(Ui.iconTile(this, R.drawable.ic_l_danger, 48, 26, 0x33FFFFFF, 14, C.WHITE))
        info.add(Ui.text(this, "이 링크는 위험합니다.\n여시겠습니까?", 28, C.WHITE, 800, lineSpacing = 1.2f))
        info.add(Ui.text(this, "위험 점수", 14, C.WHITE, 700).apply { setPadding(0, dp(6), 0, 0) })
        val big = Ui.row(this, 6).apply { gravity = Gravity.BOTTOM }
        big.add(Ui.text(this, "$score", 46, C.WHITE, 800), ViewGroup.LayoutParams.WRAP_CONTENT)
        big.add(Ui.text(this, "/ 100", 17, C.WHITE, 600).apply { setPadding(0, 0, 0, dp(6)) }, ViewGroup.LayoutParams.WRAP_CONTENT)
        info.add(big)
        val pills = Ui.row(this, 4)
        val on = (score.coerceIn(0, 100) + 9) / 10
        repeat(10) { i ->
            pills.add(View(this).apply { background = Ui.rounded(context, if (i < on) C.WHITE else 0x4DFFFFFF, 4) },
                dp(21), dp(9))
        }
        info.add(pills)
        header.addView(info, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val body = Ui.col(this, 18)
        Ui.pad(body, 22, 22, 22, 22)
        val why = Ui.col(this, 12)
        why.add(Ui.text(this, "위험한 이유", 14, C.G500, 700))
        r.reasons.take(3).ifEmpty { listOf("AI가 피싱 주소와 비슷하다고 판단했습니다.") }
            .forEach { why.add(reasonRow(it, C.RED, C.RED_SOFT)) }
        body.add(why)
        body.add(urlBox(url))
        body.add(afterAccordion())
        body.add(reportLink(url, Verdict.DANGER, r.score))

        val footer = Ui.col(this, 4)
        Ui.pad(footer, 22, 12, 22, 16)
        footer.add(Ui.primaryButton(this, "닫기 (안전)", bg = C.INK, iconRes = R.drawable.ic_l_shield, iconTint = C.BLUE_LIGHT) { closeSafely() })
        footer.add(Ui.linkButton(this, "그래도 열기") { openAnyway(url, danger = true) })
        fullScreen(header, body, footer, Ui.image(this, R.drawable.kok_danger, 186), 2)
    }

    /** '이미 눌렀다면 이렇게 하세요' 펼침 카드 */
    private fun afterAccordion(): View {
        val card = Ui.col(this, 12).apply { background = Ui.rounded(context, C.WHITE, 18, C.G200, 1.5) }
        Ui.pad(card, 16, 14, 16, 14)
        val arrow = Ui.icon(this, R.drawable.ic_l_down, 22, C.G600)
        val head = Ui.row(this, 10).apply { minimumHeight = dp(32) }
        head.addView(Ui.icon(this, R.drawable.ic_l_lifebuoy, 22, C.RED))
        head.add(Ui.text(this, "이미 눌렀다면 이렇게 하세요", 16, C.INK, 800), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(arrow)
        card.add(head)
        val steps = Ui.col(this, 8).apply { visibility = View.GONE }
        listOf("모르는 앱이 설치됐다면 바로 삭제하세요", "입력한 비밀번호는 바로 바꾸세요", "금융 정보를 입력했다면 은행에 지급 정지를 요청하세요")
            .forEachIndexed { i, s ->
                steps.add(Ui.row(this, 10, center = false).apply {
                    addView(Ui.numDot(context, "${i + 1}", C.RED_SOFT, C.RED, 24))
                    add(Ui.text(context, s, 15, C.G700, lineSpacing = 1.25f), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
        steps.add(Ui.outlineButton(this, "118 상담 전화하기", 46, 15, R.drawable.ic_l_phone) { dial118() })
        card.add(steps)
        card.setOnClickListener {
            val show = steps.visibility != View.VISIBLE
            steps.visibility = if (show) View.VISIBLE else View.GONE
            arrow.rotation = if (show) 180f else 0f
        }
        return card
    }

    // ---------- ③ 확인 못 함 ----------

    private fun showUnknown(url: String, r: CheckResult?) {
        val header = FrameLayout(this).apply { setBackgroundColor(C.INK); clipChildren = false }
        header.addView(View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0); setStroke(dp(1), 0x33FFFFFF) }
        }, FrameLayout.LayoutParams(dp(250), dp(250), Gravity.END or Gravity.BOTTOM).apply { bottomMargin = -dp(90); marginEnd = -dp(20) })
        val info = Ui.col(this, 12)
        Ui.pad(info, 22, 24, 22, 34)
        info.addView(Ui.iconTile(this, R.drawable.ic_l_help, 48, 26, 0x29FFFFFF, 14, C.WHITE))
        info.add(Ui.text(this, "이 링크를\n확인하지 못했습니다", 28, C.WHITE, 800, lineSpacing = 1.2f))
        info.add(Ui.text(this, "안전한지 알 수 없어\n열지 않았어요.", 16, C.BLUE_LIGHT, 600, lineSpacing = 1.3f))
        header.addView(info, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val body = Ui.col(this, 18)
        Ui.pad(body, 22, 22, 22, 22)
        val why = Ui.col(this, 12)
        why.add(Ui.text(this, "확인하지 못한 이유", 14, C.G500, 700))
        val reason = if (r == null) "검사 서버가 응답하지 않았습니다. 인터넷 연결을 확인해 주세요."
                     else "단축 주소가 실제로 어디로 가는지 알아내지 못했습니다."
        why.add(reasonRow(reason, C.G700, C.G100, if (r == null) R.drawable.ic_l_globe else R.drawable.ic_l_gem))
        body.add(why)
        body.add(urlBox(url))
        val tip = Ui.row(this, 12, center = false).apply {
            background = GradientDrawable().apply {
                setColor(C.WHITE); cornerRadius = dp(18).toFloat()
                setStroke(dp(1.5), C.G300, dp(6).toFloat(), dp(4).toFloat())
            }
            Ui.pad(this, 16, 16, 16, 16)
        }
        tip.addView(Ui.icon(this, R.drawable.ic_l_phone, 20, C.G600))
        tip.add(Ui.text(this, "보낸 사람을 모르거나 급하게 무언가를 요구하는 문자라면 열지 마세요. 아는 사람이라면 전화로 먼저 확인해 보세요.",
            15, C.G600, lineSpacing = 1.35f), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        body.add(tip)
        if (r != null) body.add(reportLink(url, Verdict.UNKNOWN, r.score))  // 서버가 응답 안 했으면 신고할 곳도 없음

        val footer = Ui.col(this, 4)
        Ui.pad(footer, 22, 12, 22, 16)
        val grid = Ui.row(this, 10)
        grid.add(Ui.outlineButton(this, "다시 검사", iconRes = R.drawable.ic_l_refresh) { check(url) }, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        grid.add(Ui.primaryButton(this, "닫기", size = 17, bg = C.INK) { finish() }, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        footer.add(grid)
        footer.add(Ui.linkButton(this, "그래도 열기") { openAnyway(url, danger = false) })
        fullScreen(header, body, footer, Ui.image(this, R.drawable.kok_unknown, 176), 4)
    }

    // ---------- 공통 ----------

    /** 헤더 · 스크롤 본문 · 아래 버튼. 수달은 헤더 아래로 44dp 걸치도록 맨 위에 따로 얹는다 */
    private fun fullScreen(header: View, body: View, footer: View, otter: View? = null, otterEndDp: Int = 0) {
        root.removeAllViews()
        root.setBackgroundColor(C.WHITE)
        lightStatusBar(false)
        val page = Ui.col(this)
        page.add(header)
        page.add(ScrollView(this).apply { addView(body); clipToPadding = false }, ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        page.add(footer)
        root.addFill(page)
        if (otter != null) {
            root.addView(otter, FrameLayout.LayoutParams(otter.layoutParams.width, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP).apply { marginEnd = dp(otterEndDp) })
            otter.visibility = View.INVISIBLE
            header.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ ->
                otter.post {
                    otter.translationY = (bottom + dp(44) - otter.height).toFloat()
                    otter.visibility = View.VISIBLE
                }
            }
        }
        insets(header, footer)
    }

    /**
     * 이유 한 줄. 서버 문장 끝의 '(…)'는 따로 떼어
     *  출처(KISA·PhishTank)는 옅은 글씨로, 주소 조각(1ogistics, .top)은 빨간 칩으로 보여 준다
     */
    private fun reasonRow(s: String, tone: Int, soft: Int, iconOverride: Int? = null): View {
        val m = Regex("""^(.*?)\s*\(([^()]+)\)\s*$""").find(s)
        val main = m?.groupValues?.get(1) ?: s
        val extra = m?.groupValues?.get(2)
        val icon = iconOverride ?: when {
            "신고" in main -> R.drawable.ic_l_flag
            "흉내" in main || "이름을 넣" in main -> R.drawable.ic_l_copy
            "주소 끝" in main || "등록되지" in main || "IP" in main -> R.drawable.ic_l_globe
            "단축" in main -> R.drawable.ic_l_gem
            "새로 만든" in main -> R.drawable.ic_l_sparkles
            else -> R.drawable.ic_l_caution
        }
        val row = Ui.row(this, 12, center = false)
        row.addView(Ui.iconTile(this, icon, 34, 18, soft, 10, tone))
        val t = Ui.col(this, 6).apply { setPadding(0, dp(6), 0, 0) }
        val isSource = extra != null && ("KISA" in extra || "PhishTank" in extra)
        if (extra == null) {
            t.add(Ui.text(this, main, 16, C.INK, lineSpacing = 1.3f))
        } else if (isSource) {
            t.add(Ui.text(this, Ui.span("$main  $extra", extra, C.G500), 16, C.INK, lineSpacing = 1.3f))
        } else if (extra.startsWith(".")) {   // 주소 끝(.top)은 같은 줄에
            val line = Ui.row(this, 8)
            line.add(Ui.text(this, main, 16, C.INK, lineSpacing = 1.3f), ViewGroup.LayoutParams.WRAP_CONTENT)
            line.addView(chip(extra, tone, soft))
            t.add(line)
        } else {
            t.add(Ui.text(this, main, 16, C.INK, lineSpacing = 1.3f))
            val line = Ui.row(this, 8)
            line.addView(chip(extra, tone, soft))
            lookalikeHint(extra)?.let { hint ->
                line.addView(Ui.text(this, hint, 12, C.WHITE, 700).apply {
                    background = Ui.rounded(context, C.INK, 12)
                    Ui.pad(this, 10, 5, 10, 5)
                })
            }
            t.add(line)
        }
        row.add(t, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        return row
    }

    private fun chip(s: String, tone: Int, soft: Int) = Ui.text(this, s, 14, tone, mono = true).apply {
        background = Ui.rounded(context, soft, 6)
        Ui.pad(this, 7, 3, 7, 3)
    }

    /** 숫자를 비슷한 영문자로 바꿔 쓴 경우 알려 준다(1ogistics → '숫자 1이 영문 l처럼 보여요') */
    private fun lookalikeHint(token: String): String? = when {
        Regex("[a-z]1|1[a-z]").containsMatchIn(token) -> "숫자 1이 영문 l처럼 보여요"
        Regex("[a-z]0|0[a-z]").containsMatchIn(token) -> "숫자 0이 영문 o처럼 보여요"
        Regex("[a-z]3|3[a-z]").containsMatchIn(token) -> "숫자 3이 영문 e처럼 보여요"
        else -> null
    }

    private fun urlBox(url: String) = Ui.col(this, 4).apply {
        background = Ui.rounded(context, C.ROW, 16)
        Ui.pad(this, 18, 14, 18, 14)
        add(Ui.text(context, "누른 주소", 13, C.G500, 600))
        add(Ui.text(context, Ui.hostPart(defang(url)), 19, C.INK, 800))
        add(Ui.text(context, defang(url), 14, C.G600, mono = true).apply { setTextIsSelectable(false) })
    }

    private fun openAnyway(url: String, danger: Boolean, caution: Boolean = false) {
        toast(when {
            danger -> "위험한 링크를 열었습니다. 아무것도 입력하거나 설치하지 마세요."
            caution -> "주의가 필요한 링크입니다. 개인정보 입력에 주의하세요."
            else -> "확인하지 못한 링크입니다. 개인정보 입력에 주의하세요."
        }, long = true)
        openAndFinish(url)
    }

    /** 오판 신고: 이 링크를 안전하다고 생각하면 검토용으로 주소만 보낸다 */
    private fun reportLink(url: String, v: Verdict, score: Int?) =
        Ui.linkButton(this, "판정이 틀렸나요? 신고하기") { Report.ask(this, url, v, score) }.apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }

    private fun dial118() {
        try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:118"))) } catch (e: Exception) { }
    }
}
