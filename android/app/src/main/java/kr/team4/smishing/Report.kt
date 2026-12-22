package kr.team4.smishing

import android.app.Activity
import android.app.AlertDialog
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 오판 신고: "판정이 틀렸나요?" → 주소만 검토용으로 서버에 보낸다(문자 내용은 보내지 않음).
 * 신고만으로 판정이 바뀌지는 않고, 팀이 검토한 뒤 서버 목록(정상 확인 / 피싱 확인)에 반영한다.
 */
object Report {
    /** 안전·공식으로 나왔는데 피싱 같으면 '통과(too_loose)', 그 밖(위험·주의·확인 못 함)은 '잘못 막음(too_strict)' */
    fun kindFor(v: Verdict) = if (v == Verdict.SAFE || v == Verdict.OFFICIAL) "too_loose" else "too_strict"

    fun ask(act: Activity, url: String, v: Verdict, score: Int?, onDone: (() -> Unit)? = null) {
        val kind = kindFor(v)
        val note = EditText(act).apply {
            hint = "예) 우리 동네 가게 주문 링크예요 (선택)"
            maxLines = 3
            filters = arrayOf(android.text.InputFilter.LengthFilter(200))
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            Ui.pad(this, 22, 4, 22, 0)
            addView(note)
        }
        AlertDialog.Builder(act)
            .setTitle(if (kind == "too_loose") "피싱 같은데 통과됐나요?" else "안전한 링크인데 잘못 막았나요?")
            .setMessage("이 링크 주소만 검토용으로 보내요. 문자 내용은 보내지 않아요.\n검토한 뒤 판정에 반영해요.\n\n${defang(url)}")
            .setView(box)
            .setPositiveButton("신고 보내기") { _, _ ->
                val app = act.applicationContext
                Thread {
                    val msg = send(app, url, kind, v, score, note.text.toString())
                    act.runOnUiThread {
                        Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
                        onDone?.invoke()
                    }
                }.start()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    /** 서버에 신고를 보낸다(메인 스레드에서 부르지 말 것). 화면에 보일 문장을 돌려준다 */
    fun send(ctx: android.content.Context, url: String, kind: String, v: Verdict, score: Int?, note: String): String {
        val body = JSONObject().put("url", url).put("kind", kind).put("verdict", v.key)
            .put("score", score ?: JSONObject.NULL).put("note", note.take(200)).put("via", "app")
        for (base in listOfNotNull(Endpoint.base(ctx), Endpoint.refresh(ctx)).distinct()) {
            try {
                val conn = URL("$base/api/report").openConnection() as HttpURLConnection
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val ok = conn.responseCode == 200
                val text = (if (ok) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
                val j = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
                return j.optString("message").ifBlank { j.optString("detail") }.ifBlank { "신고하지 못했어요." }
            } catch (e: Exception) {
                android.util.Log.w("SmishingReport", "신고 실패($base): ${e.javaClass.simpleName}")
            }
        }
        return "검사 서버에 연결하지 못해 신고하지 못했어요."
    }
}

/** 기록에 저장한 'hxxps://www[.]a[.]com/x' → 원래 주소 */
fun refang(s: String): String =
    s.replaceFirst(Regex("^hxxp", RegexOption.IGNORE_CASE), "http").replace("[.]", ".")
