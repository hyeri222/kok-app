package kr.team4.smishing

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** 디자인(KoK 앱 UI 리디자인 v3)의 색 */
object C {
    val BLUE = 0xFF305BFF.toInt()
    val BLUE_DARK = 0xFF294DD5.toInt()
    val BLUE_SOFT = 0xFFEAF0FF.toInt()
    val BLUE_TINT = 0xFFDCE5FF.toInt()
    val BLUE_LIGHT = 0xFF8FB0FF.toInt()
    val INK = 0xFF0B1A3B.toInt()
    val NAVY = 0xFF0F2355.toInt()
    val G700 = 0xFF344054.toInt()
    val G600 = 0xFF475467.toInt()
    val G500 = 0xFF667085.toInt()
    val G400 = 0xFF98A2B3.toInt()
    val G300 = 0xFFD0D5DD.toInt()
    val G200 = 0xFFE4E7EC.toInt()
    val G100 = 0xFFF2F4F7.toInt()
    val BG = 0xFFEFF3FF.toInt()
    val ROW = 0xFFF5F8FF.toInt()
    val RED = 0xFFD93A25.toInt()
    val RED_LIGHT = 0xFFED5540.toInt()
    val RED_TEXT = 0xFFD93A25.toInt()
    val RED_SOFT = 0xFFFDECEA.toInt()
    val RED_LINE = 0xFFFAD4CF.toInt()
    val AMBER = 0xFFC06419.toInt()
    val AMBER_SOFT = 0xFFFFF4E0.toInt()
    val AMBER_LINE = 0xFFFBE3A8.toInt()
    val SCRIM = 0x990B1A3B.toInt()
    val WHITE = Color.WHITE
}

/** 판정별 표시(라벨·배경·글자색) */
enum class Verdict(val key: String, val label: String, val bg: Int, val fg: Int, val source: String, val icon: Int) {
    DANGER("danger", "위험", 0xFFFDECEA.toInt(), 0xFFD93A25.toInt(), "AI 판단", R.drawable.ic_l_danger),
    CAUTION("caution", "주의", 0xFFFFF4E0.toInt(), 0xFFC06419.toInt(), "AI 판단", R.drawable.ic_l_caution),
    SAFE("safe", "안전", 0xFFEAF0FF.toInt(), 0xFF305BFF.toInt(), "AI 판단", R.drawable.ic_l_check_circle),
    OFFICIAL("official", "공식", 0xFF0B1A3B.toInt(), 0xFFFFFFFF.toInt(), "휴대폰에서 확인", R.drawable.ic_l_shield),
    UNKNOWN("unknown", "확인 못 함", 0xFFF2F4F7.toInt(), 0xFF344054.toInt(), "목적지 확인 실패", R.drawable.ic_l_help);

    /** 흰 바탕 위 글자색(공식은 배지가 남색이라 글자는 남색으로) */
    val ink: Int get() = if (this == OFFICIAL) 0xFF0B1A3B.toInt() else fg

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}

/** Pretendard 글꼴(res/font). 굵기별로 한 번만 불러온다 */
object Fonts {
    private val cache = HashMap<Int, Typeface>()
    fun get(ctx: Context, weight: Int): Typeface = cache.getOrPut(weight) {
        val id = when {
            weight >= 800 -> R.font.pretendard_extrabold
            weight >= 700 -> R.font.pretendard_bold
            weight >= 600 -> R.font.pretendard_semibold
            else -> R.font.pretendard_regular
        }
        try { ctx.resources.getFont(id) } catch (e: Exception) { Typeface.DEFAULT }
    }
}

/** 코드로 화면을 만드는 도우미. 크기는 디자인의 px를 그대로 dp로 쓴다 */
object Ui {
    fun dp(ctx: Context, v: Number) = (v.toFloat() * ctx.resources.displayMetrics.density).toInt()

    fun rounded(ctx: Context, color: Int, radius: Number, stroke: Int? = null, strokeDp: Number = 1) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(ctx, radius).toFloat()
            if (stroke != null) setStroke(dp(ctx, strokeDp), stroke)
        }

    /** 위쪽 모서리만 둥근 배경(아래에서 올라오는 시트) */
    fun topRounded(ctx: Context, color: Int, radius: Number) = GradientDrawable().apply {
        setColor(color)
        val r = dp(ctx, radius).toFloat()
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }

    fun ripple(bg: android.graphics.drawable.Drawable, pressed: Int = 0x22000000) =
        RippleDrawable(ColorStateList.valueOf(pressed), bg, null)

    fun text(ctx: Context, s: CharSequence, size: Number = 15, color: Int = C.INK, weight: Int = 400,
             mono: Boolean = false, lineSpacing: Float = 1.0f, center: Boolean = false) = TextView(ctx).apply {
        text = s
        textSize = size.toFloat()
        setTextColor(color)
        typeface = if (mono) Typeface.MONOSPACE else Fonts.get(ctx, weight)
        includeFontPadding = false
        setLineSpacing(0f, lineSpacing)
        if (center) gravity = Gravity.CENTER
        if (mono) letterSpacing = -0.02f
        // 한국어를 단어 중간에서 끊지 않는다(Android 13+, 휴대폰 언어가 영어여도)
        if (!mono && android.os.Build.VERSION.SDK_INT >= 33) {
            textLocale = java.util.Locale.KOREA
            lineBreakWordStyle = android.graphics.text.LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
        }
    }

    fun ellipsize(tv: TextView) = tv.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    fun col(ctx: Context, gapDp: Int = 0) = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        if (gapDp > 0) showDividers(this, gapDp, vertical = true)
    }

    fun row(ctx: Context, gapDp: Int = 0, center: Boolean = true) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        if (center) gravity = Gravity.CENTER_VERTICAL
        if (gapDp > 0) showDividers(this, gapDp, vertical = false)
    }

    /** 자식 사이 간격(CSS의 gap) */
    private fun showDividers(l: LinearLayout, gapDp: Int, vertical: Boolean) {
        val px = dp(l.context, gapDp)
        l.dividerDrawable = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            if (vertical) setSize(1, px) else setSize(px, 1)
        }
        l.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    }

    fun pad(v: View, l: Int, t: Int, r: Int, b: Int) = v.apply {
        setPadding(dp(context, l), dp(context, t), dp(context, r), dp(context, b))
    }

    fun pad(v: View, all: Int) = pad(v, all, all, all, all)

    // ---- LayoutParams 도우미 ----
    fun LinearLayout.add(v: View, w: Int = ViewGroup.LayoutParams.MATCH_PARENT,
                         h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f): View {
        addView(v, LinearLayout.LayoutParams(w, h, weight))
        return v
    }

    fun LinearLayout.addSized(v: View, wDp: Int, hDp: Int): View {
        addView(v, LinearLayout.LayoutParams(dp(context, wDp), dp(context, hDp)))
        return v
    }

    fun FrameLayout.addFill(v: View): View {
        addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return v
    }

    fun spacer(ctx: Context) = View(ctx)

    // ---- 버튼 ----
    fun primaryButton(ctx: Context, s: String, heightDp: Int = 56, size: Number = 18, bg: Int = C.BLUE,
                      radius: Int = 16, iconRes: Int? = null, iconTint: Int = C.WHITE, onClick: () -> Unit): View {
        val v = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = ripple(rounded(ctx, bg, radius), 0x33FFFFFF)
            minimumHeight = dp(ctx, heightDp)
            isClickable = true
            contentDescription = s
            setOnClickListener { onClick() }
            if (iconRes != null) addView(icon(ctx, iconRes, 20, iconTint).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(ctx, 8)
            })
            addView(text(ctx, s, size, C.WHITE, 700, center = true))
        }
        if (bg == C.BLUE) v.elevation = dp(ctx, 6).toFloat()
        return v
    }

    fun outlineButton(ctx: Context, s: String, heightDp: Int = 56, size: Number = 17, iconRes: Int? = null,
                      onClick: () -> Unit): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = ripple(rounded(ctx, C.WHITE, 16, C.G300, 1.5))
        minimumHeight = dp(ctx, heightDp)
        isClickable = true
        contentDescription = s
        setOnClickListener { onClick() }
        if (iconRes != null) addView(icon(ctx, iconRes, 20, C.INK).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(ctx, 8)
        })
        addView(text(ctx, s, size, C.INK, 700, center = true))
    }

    fun linkButton(ctx: Context, s: String, heightDp: Int = 44, onClick: () -> Unit) =
        text(ctx, s, 14, C.G500, center = true).apply {
            paint.isUnderlineText = true
            minHeight = dp(ctx, heightDp)
            setOnClickListener { onClick() }
        }

    /** 판정 배지(위험·주의·안전·공식·확인 못 함) */
    /** 판정 배지: 색만으로 구분하지 않도록 아이콘 + 글자 */
    fun badge(ctx: Context, v: Verdict, size: Number = 14, hDp: Int = 30) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(ctx, v.bg, 9)
        minimumHeight = dp(ctx, hDp)
        setPadding(dp(ctx, 8), 0, dp(ctx, 10), 0)
        addView(icon(ctx, v.icon, 15, v.fg))
        addView(text(ctx, v.label, size, v.fg, 700).apply { setPadding(dp(ctx, 5), 0, 0, 0) })
    }

    /** 'hxxps://www[.]naver[.]com/a/b' → 'www[.]naver[.]com' (기록 화면에서 도메인을 크게 보여 줄 때) */
    fun hostPart(defanged: String) = defanged.substringAfter("://").substringBefore("/")

    /** 숫자가 든 동그라미(1, 2, 3 단계 표시) */
    fun numDot(ctx: Context, s: String, bg: Int, fg: Int, sizeDp: Int = 24) =
        text(ctx, s, 13, fg, 800, center = true).apply {
            background = rounded(ctx, bg, sizeDp / 2)
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
        }

    fun card(ctx: Context, radius: Int = 18, gapDp: Int = 0) = col(ctx, gapDp).apply {
        background = rounded(ctx, C.WHITE, radius, C.G200)
        clipToOutline = true
    }

    fun divider(ctx: Context) = View(ctx).apply {
        setBackgroundColor(C.G100)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1))
    }

    fun icon(ctx: Context, res: Int, sizeDp: Int, tint: Int? = null) = android.widget.ImageView(ctx).apply {
        setImageResource(res)
        if (tint != null) imageTintList = android.content.res.ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
    }

    /** 둥근 사각형 안에 아이콘 */
    fun iconTile(ctx: Context, res: Int, tileDp: Int, iconDp: Int, bg: Int, radius: Int, tint: Int? = null) = FrameLayout(ctx).apply {
        background = rounded(ctx, bg, radius)
        minimumWidth = dp(ctx, tileDp)   // 다른 크기로 붙여도 터치 영역이 줄지 않게
        minimumHeight = dp(ctx, tileDp)
        addView(android.widget.ImageView(ctx).apply {
            setImageResource(res)
            if (tint != null) imageTintList = android.content.res.ColorStateList.valueOf(tint)
        },
            FrameLayout.LayoutParams(dp(ctx, iconDp), dp(ctx, iconDp), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(ctx, tileDp), dp(ctx, tileDp))
    }

    /** 그림(수달·로고). 가로 크기만 정하면 세로는 비율대로 */
    fun image(ctx: Context, res: Int, wDp: Int, hDp: Int = ViewGroup.LayoutParams.WRAP_CONTENT) = android.widget.ImageView(ctx).apply {
        setImageResource(res)
        adjustViewBounds = true
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(ctx, wDp), if (hDp > 0) dp(ctx, hDp) else hDp)
    }

    /** 수달의 말풍선 */
    fun bubble(ctx: Context, s: CharSequence, dark: Boolean = false, size: Number = 14) =
        text(ctx, s, size, if (dark) C.WHITE else C.INK, 700, lineSpacing = 1.25f, center = true).apply {
            background = rounded(ctx, if (dark) C.INK else C.WHITE, 14)
            setPadding(dp(ctx, 14), dp(ctx, 9), dp(ctx, 14), dp(ctx, 9))
            elevation = dp(ctx, 4).toFloat()
        }

    /** 글자 일부만 색을 바꾼다 */
    fun span(full: String, part: String, color: Int): CharSequence {
        val i = full.indexOf(part)
        if (i < 0) return full
        return android.text.SpannableString(full).apply {
            setSpan(android.text.style.ForegroundColorSpan(color), i, i + part.length, 0)
        }
    }

    /** 흰 카드 + 옅은 그림자 */
    fun shadowCard(ctx: Context, radius: Int = 20, gapDp: Int = 0, bg: Int = C.WHITE) = col(ctx, gapDp).apply {
        background = rounded(ctx, bg, radius)
        elevation = dp(ctx, 2).toFloat()
        outlineSpotShadowColor = 0x40305BFF
        outlineAmbientShadowColor = 0x26305BFF
    }

    /** 오른쪽 꺾쇠 */
    fun chevron(ctx: Context, tint: Int = C.G500) = icon(ctx, R.drawable.ic_l_right, 20, tint)
}
