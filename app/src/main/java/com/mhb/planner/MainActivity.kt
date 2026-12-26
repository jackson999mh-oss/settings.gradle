package com.mhb.planner
import android.os.Bundle
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
class MainActivity : AppCompatActivity() {
 override fun onCreate(b: Bundle?) {
 super.onCreate(b)
 val w = WebView(this)
 w.settings.javaScriptEnabled = true
 w.loadData('<html><body><h1>سلام</h1></body></html>','text/html','UTF-8')
 setContentView(w)
 }
}
