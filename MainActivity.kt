package com.example.calenlaboral

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var raiz: FrameLayout
    private lateinit var carga: LinearLayout
    private var pendiente: String? = null
    private val nombre = "CopiaCalen"

    // Funciones que la página puede llamar
    inner class Puente {
        @JavascriptInterface
        fun guardarCopia(texto: String) { runOnUiThread { guardar(texto) } }

        @JavascriptInterface
        fun restaurarCopia() { runOnUiThread { pedirArchivo() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        raiz = FrameLayout(this)

        // Pantalla de espera: icono del calendario y el texto "Cargando..."
        carga = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF1B1F2A.toInt())
            val densidad = resources.displayMetrics.density
            val tam = (90 * densidad).toInt()
            val icono = ImageView(this@MainActivity).apply { setImageResource(R.drawable.icono) }
            addView(icono, LinearLayout.LayoutParams(tam, tam))
            val texto = TextView(this@MainActivity).apply {
                text = "Cargando..."
                setTextColor(Color.WHITE)
                textSize = 22f
                gravity = Gravity.CENTER
                setPadding(0, (22 * densidad).toInt(), 0, 0)
            }
            addView(texto)
            // El icono late y los puntos del texto van apareciendo
            ObjectAnimator.ofPropertyValuesHolder(
                icono,
                PropertyValuesHolder.ofFloat("scaleX", 1f, 1.1f),
                PropertyValuesHolder.ofFloat("scaleY", 1f, 1.1f)
            ).apply {
                duration = 700
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            ValueAnimator.ofInt(1, 3).apply {
                duration = 900
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                addUpdateListener { texto.text = "Cargando" + ".".repeat(it.animatedValue as Int) }
                start()
            }
        }
        raiz.addView(
            carga,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        setContentView(raiz)

        // El WebView tarda en crearse: se hace después de pintar la pantalla de espera
        raiz.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                raiz.viewTreeObserver.removeOnPreDrawListener(this)
                raiz.post { crearWeb() }
                return true
            }
        })
    }

    private fun crearWeb() {
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // los datos del calendario se guardan aquí
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                carga.visibility = View.GONE
            }
        }
        web.addJavascriptInterface(Puente(), "Android")
        raiz.addView(
            web, 0,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun avisar(mensaje: String) {
        web.evaluateJavascript("window.copiaResultado(" + JSONObject.quote(mensaje) + ")", null)
    }

    // Abre el explorador de archivos para elegir dónde guardar la copia
    private fun guardar(texto: String) {
        pendiente = texto
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_TITLE, nombre)
        startActivityForResult(i, 10)
    }

    // Abre el explorador de archivos para elegir la copia a restaurar
    private fun pedirArchivo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        startActivityForResult(i, 11)
    }

    @Deprecated("Se mantiene por compatibilidad con Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            pendiente = null
            avisar("No se ha elegido nada.")
            return
        }
        if (requestCode == 10) {
            val texto = pendiente
            pendiente = null
            if (texto == null) return
            try {
                val salida = contentResolver.openOutputStream(uri, "wt")
                if (salida == null) {
                    avisar("No se pudo guardar la copia.")
                    return
                }
                salida.use { it.write(texto.toByteArray(Charsets.UTF_8)) }
                avisar("Copia guardada.")
            } catch (e: Exception) {
                avisar("No se pudo guardar la copia.")
            }
        } else if (requestCode == 11) {
            try {
                val texto = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                web.evaluateJavascript("window.copiaLeida(" + JSONObject.quote(texto) + ")", null)
            } catch (e: Exception) {
                avisar("No se pudo leer el archivo.")
            }
        }
    }
}
