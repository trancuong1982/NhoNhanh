package vn.tomtom.nhonhanh

import android.app.Application
import androidx.test.runner.AndroidJUnitRunner

/** Coi như đã xem hướng dẫn lần đầu, để các bài thử bắt đầu từ Tổng quan. Bài thử hướng dẫn tự đặt lại trạng thái này. */
class MayThu : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(a: Application) { a.getSharedPreferences("giao_dien", 0).edit().putBoolean("welcomed", true).commit(); super.callApplicationOnCreate(a) }
}
