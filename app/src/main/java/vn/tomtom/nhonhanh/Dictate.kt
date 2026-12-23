package vn.tomtom.nhonhanh

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.*
import androidx.annotation.RequiresApi

/**
 * Nói để ghi chú. Chỉ dùng bộ nhận dạng chạy trong máy: âm thanh không gửi đi đâu.
 * Máy không có thì nói rõ, không âm thầm chuyển sang dịch vụ trên mạng.
 */
class Dictate(private val c: Context, private val on: (State) -> Unit) {
    sealed interface State {
        data object Preparing : State
        data class Listening(val partial: String) : State
        data class Result(val text: String) : State
        data class No(val why: String, val canDownload: Boolean = false) : State
    }

    private var sr: SpeechRecognizer? = null
    private val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

    fun start() {
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) {
            on(State.No("Máy này chưa có bộ nhận dạng giọng nói chạy trong máy. Có thể gõ, dùng micro của bàn phím, hoặc chọn Ghi âm để lưu lại tiếng nói."))
            return
        }
        on(State.Preparing)
        val s = SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
        sr = s
        if (Build.VERSION.SDK_INT >= 33) check(s) else listen(s)
    }

    @RequiresApi(33)
    private fun check(s: SpeechRecognizer) = s.checkRecognitionSupport(intent, c.mainExecutor, object : RecognitionSupportCallback {
        override fun onSupportResult(r: RecognitionSupport) {
            fun List<String>.vi() = any { it.startsWith("vi") }
            when {
                r.installedOnDeviceLanguages.vi() -> listen(s)
                r.pendingOnDeviceLanguages.vi() -> on(State.No("Máy đang tải gói tiếng Việt. Thử lại sau ít phút."))
                r.supportedOnDeviceLanguages.vi() -> on(State.No("Máy hỗ trợ tiếng Việt nhưng chưa tải gói ngôn ngữ.", canDownload = true))
                else -> on(State.No("Bộ nhận dạng trong máy chưa hỗ trợ tiếng Việt. Có thể gõ, hoặc chọn Ghi âm để lưu lại tiếng nói."))
            }
        }
        override fun onError(e: Int) = listen(s)
    })

    fun download() { if (Build.VERSION.SDK_INT >= 33) sr?.triggerModelDownload(intent) }

    private fun listen(s: SpeechRecognizer) {
        s.setRecognitionListener(object : RecognitionListener {
            private fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            override fun onReadyForSpeech(p: Bundle?) = on(State.Listening(""))
            override fun onPartialResults(b: Bundle?) = on(State.Listening(text(b)))
            override fun onResults(b: Bundle?) = text(b).let { on(if (it.isBlank()) State.No("Chưa nghe rõ. Thử nói lại gần micro hơn.") else State.Result(it)) }
            override fun onError(e: Int) = on(State.No(when (e) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Chưa nghe rõ. Thử nói lại gần micro hơn."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Chưa có quyền micro."
                12, 13 -> "Máy chưa sẵn sàng nhận dạng tiếng Việt. Có thể gõ, hoặc chọn Ghi âm để lưu lại tiếng nói."
                else -> "Bộ nhận dạng của máy gặp lỗi. Có thể gõ, hoặc chọn Ghi âm."
            }))
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        s.startListening(intent)
    }

    fun stop() { sr?.stopListening() }
    fun close() { sr?.destroy(); sr = null }
}
