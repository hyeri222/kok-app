package kr.team4.smishing

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import kr.team4.smishing.Ui.add
import kr.team4.smishing.Ui.addFill

/** 처음 설정 → 홈 · 검사 기록 · 도움말(하단 탭). 디자인: KoK 앱 UI 리디자인 v3 */
class MainActivity : Activity() {
    private enum class Screen { ONBOARD, HOME, HISTORY, HELP }

    private lateinit var root: FrameLayout
    private var screen = Screen.HOME
    private var filter = "all"

    companion object { private const val REQ_ROLE = 1 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        setContentView(root)
        window.insetsController?.setSystemBarsAppearance(
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        screen = if (!Prefs.onboarded(this) && !isProtected(this)) Screen.ONBOARD else Screen.HOME
    }

    override fun onResume() {
        super.onResume()
        Thread { Endpoint.refresh(applicationContext) }.start()  // 시연 서버 주소를 미리 받아 둔다
        render()  // 기록·보호 상태가 바뀌었을 수 있으니 매번 다시 그림
    }

    @Deprecated("Activity 기본 API 사용")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ROLE && isProtected(this)) {
            Prefs.setOnboarded(this)
            screen = Screen.HOME
            Toast.makeText(this, "보호를 켰어요. 링크는 ${browserName()}에서 엽니다.", Toast.LENGTH_SHORT).show()
        }
        render()
    }

    private fun go(s: Screen) { screen = s; render() }

    private fun dp(v: Number) = Ui.dp(this, v)

    private fun render() {
        root.removeAllViews()
        if (screen == Screen.ONBOARD) { onboard(); return }
        root.setBackgroundColor(C.BG)
        val page = Ui.col(this)
        val content = when (screen) {
            Screen.HISTORY -> history()
            Screen.HELP -> help()
            else -> home()
        }
        page.add(ScrollView(this).apply { addView(content); isFillViewport = true; clipToPadding = false },
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        val nav = navBar()
        page.add(nav)
        root.addFill(page)
        insets(page, nav)
    }

    /** 상태 표시줄·내비게이션 막대만큼 여백 */
    private fun insets(top: View, bottom: View?) {
        val t0 = top.paddingTop
        val b0 = bottom?.paddingBottom ?: 0
        root.setOnApplyWindowInsetsListener { _, ins ->
            val bars = ins.getInsets(WindowInsets.Type.systemBars())
            top.setPadding(top.paddingLeft, t0 + bars.top, top.paddingRight, top.paddingBottom)
            bottom?.setPadding(bottom.paddingLeft, bottom.paddingTop, bottom.paddingRight, b0 + bars.bottom)
            ins
        }
        root.requestApplyInsets()
    }

    private fun browserName() = Browser.pick(this)?.let { Browser.label(this, it) } ?: "브라우저"

    private fun requestRole() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
            @Suppress("DEPRECATION")
            startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), REQ_ROLE)
        } else {
            // 이미 켜져 있으면(끄려는 경우) 기본 앱 설정 화면으로
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
    }

    private fun logo() = Ui.image(this, R.drawable.kok_logo, 52).apply { contentDescription = "KoK" }

    // ---------- ① 처음 설정 ----------

    private fun onboard() {
        root.setBackgroundColor(C.WHITE)
        val page = Ui.col(this, 18).apply { setBackgroundColor(C.WHITE) }
        Ui.pad(page, 22, 16, 22, 24)
        page.add(logo(), ViewGroup.LayoutParams.WRAP_CONTENT)
        page.add(Ui.image(this, R.drawable.kok_onboard, 340), ViewGroup.LayoutParams.MATCH_PARENT)

        val copy = Ui.col(this, 12)
        copy.add(Ui.text(this, Ui.span("문자 속 링크,\n누르기 전에\n먼저 검사해 드려요", "먼저 검사", C.BLUE), 28, C.INK, 800, lineSpacing = 1.18f))
        copy.add(Ui.text(this, "한 번만 켜 두면 평소처럼 누르기만 하면 됩니다. 위험할 때만 알려 드려요.", 15, C.G600, lineSpacing = 1.35f))
        page.add(copy)
        val feats = Ui.col(this, 12)
        feats.add(feature(R.drawable.ic_l_shield, "은행·택배·공공기관 공식 주소는 바로 열립니다", C.BLUE, C.BLUE_SOFT))
        feats.add(feature(R.drawable.ic_l_sparkles, "처음 보는 주소는 AI가 위험 점수를 매깁니다", C.BLUE, C.BLUE_SOFT))
        feats.add(feature(R.drawable.ic_l_danger, "위험하면 열기 전에 한 번 더 묻습니다", C.RED, C.RED_SOFT))
        page.add(feats)
        page.add(Ui.spacer(this), ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)

        val note = Ui.row(this, 8, center = false)
        note.addView(Ui.icon(this, R.drawable.ic_l_lock, 16, C.G500))
        note.add(Ui.text(this, "누른 링크 주소는 검사를 위해 서버로 보내지며, 저장하지 않습니다. 링크는 검사 후 ${browserName()}에서 엽니다.",
            13, C.G500, lineSpacing = 1.35f), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        page.add(note)
        page.add(Ui.primaryButton(this, "보호 켜기", iconRes = R.drawable.ic_l_shield) { requestRole() })
        root.addFill(ScrollView(this).apply { isFillViewport = true; addView(page); setBackgroundColor(C.WHITE); clipToPadding = false })
        insets(page, page)
    }

    private fun feature(icon: Int, s: String, tone: Int, soft: Int) = Ui.row(this, 12).apply {
        addView(Ui.iconTile(context, icon, 36, 19, soft, 11, tone))
        add(Ui.text(context, s, 15, C.G700, 600, lineSpacing = 1.2f), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    // ---------- 홈 ----------

    private fun home(): View {
        val c = Ui.col(this, 18).apply { clipChildren = false }
        Ui.pad(c, 18, 12, 18, 24)
        val all = History.all(this)
        val blocked = History.blocked(this)

        // 로고 + 상태 카드(수달이 카드 위로 걸쳐 있다)
        val top = FrameLayout(this).apply { clipChildren = false }
        val logoRow = Ui.row(this, 10)
        logoRow.add(logo(), ViewGroup.LayoutParams.WRAP_CONTENT)
        top.addView(logoRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
        val protectedNow = isProtected(this)
        val card = if (protectedNow) protectedCard(all.size, blocked, showOtter = all.isNotEmpty()) else offCard()
        top.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(60)
        })
        // 수달 + 말풍선
        if (protectedNow && all.isNotEmpty()) {
            top.addView(Ui.image(this, R.drawable.kok_home_on, 150), FrameLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP).apply { marginEnd = -dp(6); topMargin = dp(6) }.also { })
            if (blocked > 0) top.addView(Ui.bubble(this, Ui.span("위험 링크 ${blocked}개 잡았어요!", "${blocked}개", C.RED), size = 13),
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.TOP).apply { marginEnd = dp(128); topMargin = dp(36) })
        } else if (!protectedNow) {
            top.addView(Ui.image(this, R.drawable.kok_home_off, 190), FrameLayout.LayoutParams(dp(190), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP).apply { marginEnd = -dp(10); topMargin = dp(4) })
            top.addView(Ui.bubble(this, "쿨쿨… 깨워 주세요!", size = 13), FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
                marginEnd = dp(182); topMargin = dp(36)
            })
        }
        // 카드(그림자 높이 8dp)보다 위에 그려지도록
        for (i in 2 until top.childCount) top.getChildAt(i).translationZ = dp(12).toFloat()
        c.add(top)

        // 최근 검사
        val recentHead = Ui.row(this)
        recentHead.add(Ui.text(this, "최근 검사", 20, C.INK, 800), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        recentHead.add(Ui.row(this, 2).apply {
            minimumHeight = dp(44)
            add(Ui.text(context, "전체 보기", 15, C.BLUE, 700), ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(Ui.chevron(context, C.BLUE).apply { layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)) })
            setOnClickListener { go(Screen.HISTORY) }
        }, ViewGroup.LayoutParams.WRAP_CONTENT)
        c.add(recentHead)

        val recent = all.take(3)
        if (recent.isEmpty()) {
            val empty = Ui.shadowCard(this, 24, 6).apply { gravity = Gravity.CENTER_HORIZONTAL }
            Ui.pad(empty, 20, 18, 20, 26)
            empty.add(Ui.image(this, R.drawable.kok_empty, 240), ViewGroup.LayoutParams.WRAP_CONTENT).also {
                (it.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER_HORIZONTAL
            }
            empty.add(Ui.text(this, "아직 검사한 링크가 없어요.", 17, C.INK, 800, center = true))
            empty.add(Ui.text(this, "문자 속 링크를 누르면 여기에 쌓여요.", 14, C.G500, center = true))
            c.add(empty)
        } else {
            val list = Ui.shadowCard(this, 24)
            recent.forEachIndexed { i, r ->
                if (i > 0) list.addView(View(this).apply { setBackgroundColor(C.G100) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { marginStart = dp(18); marginEnd = dp(18) })
                list.add(recentRow(r))
            }
            c.add(list)
            // 혹시 이미 눌렀다면?
            val tip = Ui.row(this, 14).apply {
                background = Ui.ripple(Ui.rounded(context, C.WHITE, 24))
                elevation = dp(2).toFloat()
                outlineSpotShadowColor = 0x40305BFF
                Ui.pad(this, 16, 14, 16, 14)
                setOnClickListener { go(Screen.HELP) }
            }
            tip.addView(Ui.image(this, R.drawable.kok_tip_face, 50, 50))
            val tt = Ui.col(this, 2)
            tt.add(Ui.text(this, "혹시 이미 눌렀다면?", 16, C.INK, 800))
            tt.add(Ui.text(this, "바로 할 일 3가지를 알려 드려요", 14, C.G500))
            tip.add(tt, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tip.addView(Ui.chevron(this))
            c.add(tip)
        }
        return c
    }

    /** 보호 중 카드(파란색) */
    private fun protectedCard(total: Int, blocked: Int, showOtter: Boolean): View {
        val card = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2A4FD9.toInt(), C.BLUE)).apply {
                cornerRadius = dp(28).toFloat()
            }
            clipToOutline = true
            elevation = dp(8).toFloat()
            outlineSpotShadowColor = 0x80305BFF.toInt()
        }
        // 배경 장식 원
        card.addView(View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x14FFFFFF) }
        }, FrameLayout.LayoutParams(dp(230), dp(230), Gravity.END or Gravity.TOP).apply { topMargin = -dp(40); marginEnd = -dp(50) })
        if (!showOtter) {
            card.addView(Ui.image(this, R.drawable.kok_card_logo, 84), FrameLayout.LayoutParams(dp(84),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply { topMargin = dp(16); marginEnd = dp(24) })
        }
        val inner = Ui.col(this, 10)
        Ui.pad(inner, 20, 20, 20, 18)
        inner.add(statusPill("보호 켜짐", 0x33081A66, C.BLUE_LIGHT, C.WHITE, null), ViewGroup.LayoutParams.WRAP_CONTENT)
        inner.add(Ui.text(this, "보호 중입니다", 28, C.WHITE, 800))
        inner.add(Ui.text(this, "문자 속 링크를 누르면\n먼저 검사해요", 15, 0xE6FFFFFF.toInt(), 600, lineSpacing = 1.3f))
        val stats = Ui.row(this, 12)
        stats.add(stat(total, "검사한 링크", false), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        stats.add(stat(blocked, "막은 위험 링크", true), 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        inner.add(stats)
        (stats.layoutParams as LinearLayout.LayoutParams).topMargin = dp(6)
        card.addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card
    }

    /** 보호 꺼짐 카드(남색) */
    private fun offCard(): View {
        val card = Ui.col(this, 10).apply {
            background = Ui.rounded(context, C.NAVY, 28)
            elevation = dp(8).toFloat()
            outlineSpotShadowColor = 0x800F2355.toInt()
        }
        Ui.pad(card, 20, 22, 20, 20)
        card.add(statusPill("보호 꺼짐", 0x40D93A25, 0xFFFF8A7A.toInt(), 0xFFFF8A7A.toInt(), R.drawable.ic_l_power), ViewGroup.LayoutParams.WRAP_CONTENT)
        card.add(Ui.text(this, "보호가\n꺼져 있습니다", 28, C.WHITE, 800, lineSpacing = 1.2f))
        card.add(Ui.text(this, "지금은 링크가 검사 없이\n바로 열립니다.", 15, C.BLUE_LIGHT, 600, lineSpacing = 1.3f))
        val btn = Ui.primaryButton(this, "보호 다시 켜기", 54, 17, iconRes = R.drawable.ic_l_shield) { requestRole() }
        card.add(btn)
        (btn.layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
        return card
    }

    private fun statusPill(s: String, bg: Int, dot: Int, fg: Int, icon: Int?) = Ui.row(this, 6).apply {
        background = Ui.rounded(context, bg, 14)
        Ui.pad(this, 10, 5, 12, 5)
        if (icon != null) addView(Ui.icon(context, icon, 13, fg))
        else addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(dot) } },
            LinearLayout.LayoutParams(dp(8), dp(8)))
        add(Ui.text(context, s, 13, fg, 700), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun stat(n: Int, label: String, danger: Boolean) = Ui.col(this, 4).apply {
        background = Ui.rounded(context, 0x26FFFFFF, 18)
        Ui.pad(this, 16, 12, 16, 14)
        val num = Ui.row(context, 4).apply { gravity = Gravity.BOTTOM }
        num.add(Ui.text(context, "$n", 30, C.WHITE, 800), ViewGroup.LayoutParams.WRAP_CONTENT)
        num.add(Ui.text(context, "건", 15, C.WHITE, 700).apply { setPadding(0, 0, 0, dp(4)) }, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (danger && n > 0) num.addView(Ui.icon(context, R.drawable.ic_l_shield_x, 16, 0xFFFF8A7A.toInt()).apply {
            (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(6)
        })
        add(num)
        add(Ui.text(context, label, 14, 0xE6FFFFFF.toInt(), 600))
    }

    private fun verdictTile(v: Verdict, size: Int = 46) = when (v) {
        Verdict.OFFICIAL -> Ui.iconTile(this, R.drawable.ic_l_shield, size, 22, C.INK, 14, C.WHITE)
        else -> Ui.iconTile(this, v.icon, size, 22, v.bg, 14, v.fg)
    }

    private fun recentRow(r: Record) = Ui.row(this, 14).apply {
        Ui.pad(this, 18, 14, 14, 14)
        background = Ui.ripple(android.graphics.drawable.ColorDrawable(0))
        setOnClickListener { go(Screen.HISTORY) }
        addView(verdictTile(r.verdict))
        val t = Ui.col(context, 3)
        t.add(Ui.ellipsize(Ui.text(context, Ui.hostPart(r.url), 17, C.INK, 800)))
        val label = r.verdict.label
        t.add(Ui.ellipsize(Ui.text(context, Ui.span("$label · ${History.when_(r.time)} · ${r.source}", label, r.verdict.ink), 13, C.G500)).apply {
            typeface = Fonts.get(context, 600)
        })
        add(t, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        addView(Ui.chevron(context))
    }

    // ---------- ④ 검사 기록 ----------

    private fun history(): View {
        val c = Ui.col(this, 14)
        Ui.pad(c, 18, 20, 18, 24)
        val head = Ui.col(this, 6)
        head.add(Ui.text(this, "검사 기록", 28, C.INK, 800))
        head.add(Ui.row(this, 6).apply {
            addView(Ui.icon(context, R.drawable.ic_l_lock, 15, C.G500))
            add(Ui.text(context, "최근 50개까지 이 휴대폰에만 저장됩니다", 14, C.G500), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        c.add(head)

        val all = History.all(this)
        val groups = listOf(
            Triple("all", "전체", Verdict.entries.toSet()),
            Triple("danger", "위험", setOf(Verdict.DANGER)),
            Triple("caution", "주의", setOf(Verdict.CAUTION, Verdict.UNKNOWN)),
            Triple("safe", "안전", setOf(Verdict.SAFE, Verdict.OFFICIAL)),
        )
        val chips = Ui.row(this, 8)
        groups.forEach { (k, name, set) ->
            val on = filter == k
            val n = all.count { it.verdict in set }
            chips.add(Ui.row(this, 8).apply {
                background = Ui.rounded(context, if (on) C.INK else C.WHITE, 20, if (on) C.INK else C.G200)
                minimumHeight = dp(40)
                Ui.pad(this, 16, 0, 10, 0)
                add(Ui.text(context, name, 15, if (on) C.WHITE else C.G700, 700), ViewGroup.LayoutParams.WRAP_CONTENT)
                add(Ui.text(context, "$n", 12, if (on) C.WHITE else C.G500, 700, center = true).apply {
                    background = Ui.rounded(context, if (on) 0x33FFFFFF else C.G100, 10)
                    minWidth = dp(22); minHeight = dp(20); Ui.pad(this, 6, 1, 6, 1)
                }, ViewGroup.LayoutParams.WRAP_CONTENT)
                setOnClickListener { filter = k; render() }
            }, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        c.add(HorizontalScrollView(this).apply { addView(chips); isHorizontalScrollBarEnabled = false })

        val keep = groups.first { it.first == filter }.third
        val items = all.filter { it.verdict in keep }
        val list = Ui.col(this, 12)
        items.forEach { r -> list.add(historyCard(r)) }
        if (items.isEmpty()) list.add(Ui.pad(Ui.text(this, "해당하는 기록이 없어요", 16, C.G500, center = true), 0, 40, 0, 40))
        c.add(list)
        return c
    }

    private fun historyCard(r: Record): View {
        val card = Ui.shadowCard(this, 22, 6)
        Ui.pad(card, 18, 16, 18, 16)
        val top = Ui.row(this, 8)
        top.addView(Ui.badge(this, r.verdict, 13, 28))
        top.add(Ui.spacer(this), 0, 1, 1f)
        top.add(Ui.text(this, History.when_(r.time), 13, C.G500), ViewGroup.LayoutParams.WRAP_CONTENT)
        card.add(top)
        card.add(Ui.text(this, Ui.hostPart(r.url), 19, C.INK, 800).apply { setPadding(0, dp(4), 0, 0) })
        card.add(Ui.ellipsize(Ui.text(this, r.url, 13, C.G500, mono = true)))
        if (r.reason.isNotBlank()) card.add(Ui.text(this, r.reason, 14, C.G600, lineSpacing = 1.3f))
        // 오판 신고(공식 주소는 휴대폰 목록으로 판정해 신고 대상이 아님, 서버 응답이 없던 기록도 제외)
        if (r.verdict != Verdict.OFFICIAL && r.source != "서버 응답 없음") {
            card.add(Ui.text(this, if (Report.kindFor(r.verdict) == "too_loose") "피싱 같은데 통과됐나요? 신고하기" else "판정이 틀렸나요? 신고하기",
                13, C.G500).apply {
                paint.isUnderlineText = true
                minHeight = dp(36); gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { Report.ask(this@MainActivity, refang(r.url), r.verdict, r.score) }
            })
        }
        return card
    }

    // ---------- 도움말 ----------

    private fun help(): View {
        val c = Ui.col(this, 16).apply { clipChildren = false }
        Ui.pad(c, 18, 12, 18, 24)

        // 제목 + 말풍선 + 수달(118 카드 위로 고개를 내민다)
        val top = FrameLayout(this).apply { clipChildren = false }
        top.addView(Ui.text(this, "도움말", 28, C.INK, 800), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply { topMargin = dp(18) })
        top.addView(Ui.bubble(this, Ui.span("급할 땐 118로!", "118", C.BLUE), size = 13), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
            marginEnd = dp(118); topMargin = dp(18)
        })
        top.addView(Ui.image(this, R.drawable.kok_help, 104), FrameLayout.LayoutParams(dp(104), ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.TOP).apply { marginEnd = dp(4) })

        val call = Ui.row(this, 14).apply {
            background = Ui.ripple(Ui.rounded(context, C.INK, 24), 0x33FFFFFF)
            elevation = dp(6).toFloat()
            Ui.pad(this, 18, 18, 16, 18)
            setOnClickListener { dial118() }
            contentDescription = "118 상담 전화"
        }
        call.addView(Ui.iconTile(this, R.drawable.ic_l_phone, 52, 26, C.BLUE, 16, C.WHITE))
        val ct = Ui.col(this, 3)
        ct.add(Ui.text(this, "118 상담 전화", 19, C.WHITE, 800))
        ct.add(Ui.text(this, "한국인터넷진흥원 · 24시간 무료", 14, C.BLUE_LIGHT, 600))
        call.add(ct, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        call.addView(FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x26FFFFFF) }
            addView(Ui.icon(context, R.drawable.ic_l_arrow, 18, C.WHITE).apply {
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            })
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        top.addView(call, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(76)
        })
        c.add(top)

        val after = Ui.shadowCard(this, 22, 12)
        Ui.pad(after, 18, 18, 18, 18)
        after.add(Ui.row(this, 8).apply {
            addView(Ui.icon(context, R.drawable.ic_l_danger, 20, C.RED))
            add(Ui.text(context, "이미 링크를 눌렀다면", 17, C.INK, 800), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        listOf("모르는 앱이 설치됐다면 바로 삭제하세요", "입력한 비밀번호는 바로 바꾸세요", "금융 정보를 입력했다면 은행에 지급 정지를 요청하세요")
            .forEachIndexed { i, s ->
                after.add(Ui.row(this, 12, center = false).apply {
                    addView(Ui.numDot(context, "${i + 1}", C.RED_SOFT, C.RED, 26))
                    add(Ui.text(context, s, 15, C.G700, 600, lineSpacing = 1.3f).apply { setPadding(0, dp(3), 0, 0) },
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
            }
        c.add(after)

        val settings = Ui.shadowCard(this, 22)
        // 링크 보호 스위치(실제 상태 = 기본 브라우저 역할 여부)
        val on = isProtected(this)
        val protectRow = Ui.row(this, 12).apply { Ui.pad(this, 18, 16, 18, 16); setOnClickListener { requestRole() } }
        val pt = Ui.col(this, 3)
        pt.add(Ui.text(this, "링크 보호", 16, C.INK, 800))
        pt.add(Ui.text(this, "기본 브라우저 역할로 링크를 먼저 받습니다", 13, C.G500))
        protectRow.add(pt, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        protectRow.addView(switch(on))
        settings.add(protectRow)
        settings.addView(divider())
        // 링크를 열 브라우저
        val browserRow = Ui.row(this, 12).apply { Ui.pad(this, 18, 16, 18, 16); setOnClickListener { chooseBrowser() } }
        val bt = Ui.col(this, 3)
        bt.add(Ui.text(this, "링크를 열 브라우저", 16, C.INK, 800))
        bt.add(Ui.text(this, browserName(), 13, C.G500))
        browserRow.add(bt, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        browserRow.addView(Ui.chevron(this))
        settings.add(browserRow)
        settings.addView(divider())
        val privacy = Ui.col(this, 10)
        Ui.pad(privacy, 18, 16, 18, 18)
        privacy.add(Ui.row(this, 8).apply {
            addView(Ui.icon(context, R.drawable.ic_l_lock, 18, C.BLUE))
            add(Ui.text(context, "개인정보", 16, C.INK, 800), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        privacy.add(Ui.text(this, "공식 기관·기업 주소는 휴대폰 안에서 확인하고 서버로 보내지 않습니다. 서버는 링크 페이지를 열지 않고 주소만 검사하며, 검사한 주소를 저장하지 않습니다.",
            14, C.G600, lineSpacing = 1.35f))
        privacy.add(Ui.row(this, 8, center = false).apply {
            background = Ui.rounded(context, C.ROW, 12)
            Ui.pad(this, 12, 10, 12, 10)
            addView(Ui.icon(context, R.drawable.ic_l_info, 16, C.G500))
            add(Ui.text(context, "카카오톡처럼 자체 브라우저로 여는 앱의 링크는 검사할 수 없습니다.", 13, C.G500, lineSpacing = 1.3f),
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        settings.add(privacy)
        c.add(settings)
        return c
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(C.G100)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { marginStart = dp(18); marginEnd = dp(18) }
    }

    private fun dial118() {
        try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:118"))) } catch (e: Exception) { }
    }

    private fun switch(on: Boolean) = FrameLayout(this).apply {
        background = Ui.rounded(context, if (on) C.BLUE else C.G300, 16)
        Ui.pad(this, 3)
        addView(View(context).apply { background = Ui.rounded(context, C.WHITE, 13); elevation = Ui.dp(context, 1).toFloat() },
            FrameLayout.LayoutParams(Ui.dp(context, 26), Ui.dp(context, 26), if (on) Gravity.END else Gravity.START))
        layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 54), Ui.dp(context, 32))
    }

    private fun chooseBrowser() {
        val list = Browser.candidates(this)
        if (list.isEmpty()) return
        AlertDialog.Builder(this).setTitle("링크를 열 브라우저")
            .setItems(list.map { Browser.label(this, it) }.toTypedArray()) { _, i -> Prefs.setBrowser(this, list[i]); render() }
            .show()
    }

    // ---------- 하단 탭 ----------

    private fun navBar() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(C.WHITE)
        elevation = Ui.dp(context, 8).toFloat()
        listOf(Triple(Screen.HOME, "홈", R.drawable.ic_l_home), Triple(Screen.HISTORY, "검사 기록", R.drawable.ic_l_history),
            Triple(Screen.HELP, "도움말", R.drawable.ic_l_help)).forEach { (s, name, ic) ->
            val active = screen == s
            val item = Ui.col(context, 4).apply {
                gravity = Gravity.CENTER
                minimumHeight = Ui.dp(context, 76)
                setOnClickListener { go(s) }
                contentDescription = name
            }
            // 선택된 탭은 아이콘 뒤에 옅은 파란 알약
            item.addView(Ui.iconTile(context, ic, 0, 24, if (active) C.BLUE_SOFT else 0, 16, if (active) C.BLUE else C.G500).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 60), Ui.dp(context, 34))
            })
            item.addView(Ui.text(context, name, 13, if (active) C.BLUE else C.G500, if (active) 700 else 600, center = true))
            addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }
}
