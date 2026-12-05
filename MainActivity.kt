package com.example.calenlaboral

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.webkit.JavascriptInterface
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.webkit.WebView
import org.json.JSONObject

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var raiz: FrameLayout
    private lateinit var carga: LinearLayout
    private var pendiente: String? = null
    private val nombre = "CopiaCalen"
    private val prefs by lazy { getSharedPreferences("copia", Context.MODE_PRIVATE) }

    // Funciones que la página puede llamar
    inner class Puente {
        @JavascriptInterface
        fun guardarCopia(texto: String) { runOnUiThread { guardar(texto) } }

        @JavascriptInterface
        fun cambiarCarpeta() { runOnUiThread { pendiente = null; pedirCarpeta() } }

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

    // Guarda en la carpeta elegida; si todavía no hay ninguna, la pide una sola vez
    private fun guardar(texto: String) {
        val carpeta = prefs.getString("carpeta", null)?.let { Uri.parse(it) }
        if (carpeta != null) {
            try {
                if (escribir(carpeta, texto)) {
                    avisar("Copia guardada en $nombre.")
                    return
                }
            } catch (e: Exception) {
                // permiso perdido o carpeta borrada: se vuelve a pedir
            }
        }
        pendiente = texto
        avisar("Elige una carpeta de la tarjeta SD para guardar la copia.")
        pedirCarpeta()
    }

    private fun escribir(carpeta: Uri, texto: String): Boolean {
        val idCarpeta = DocumentsContract.getTreeDocumentId(carpeta)
        val padre = DocumentsContract.buildDocumentUriUsingTree(carpeta, idCarpeta)
        val hijos = DocumentsContract.buildChildDocumentsUriUsingTree(carpeta, idCarpeta)
        var destino: Uri? = null
        contentResolver.query(
            hijos,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            ),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == nombre) {
                    destino = DocumentsContract.buildDocumentUriUsingTree(carpeta, c.getString(0))
                    break
                }
            }
        }
        if (destino == null) {
            destino = DocumentsContract.createDocument(
                contentResolver, padre, "application/octet-stream", nombre
            )
        }
        val d = destino ?: return false
        val salida = contentResolver.openOutputStream(d, "wt") ?: return false
        salida.use { it.write(texto.toByteArray(Charsets.UTF_8)) }
        return true
    }

    private fun pedirCarpeta() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        )
        startActivityForResult(i, 10)
    }

    // Abre el explorador de archivos del sistema para elegir la copia
    private fun pedirArchivo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        prefs.getString("carpeta", null)?.let {
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(it))
        }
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
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: Exception) {
                // si no se puede recordar, se pedirá otra vez la próxima vez
            }
            prefs.edit().putString("carpeta", uri.toString()).apply()
            val texto = pendiente
            pendiente = null
            if (texto == null) {
                avisar("Carpeta guardada.")
            } else {
                try {
                    avisar(if (escribir(uri, texto)) "Copia guardada en $nombre." else "No se pudo guardar la copia.")
                } catch (e: Exception) {
                    avisar("No se pudo guardar la copia en esa carpeta. Prueba con otra.")
                }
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
