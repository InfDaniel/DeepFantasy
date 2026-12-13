package story.android

import android.content.*
import android.os.Bundle
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.security.keystore.*
import android.text.*
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.activity.result.contract.ActivityResultContracts
import story.client.*
import story.runtime.Secrets
import story.ui.App
import story.ui.Paper
import java.io.*
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

class DeepFantasyApplication : android.app.Application(),Platform {
    private var active=java.lang.ref.WeakReference<MainActivity>(null)
    fun attach(activity:MainActivity){active=java.lang.ref.WeakReference(activity)}
    fun detach(activity:MainActivity){if(active.get()===activity)active.clear()}
    private fun screen()=checkNotNull(active.get()){"No active screen"}
    val library by lazy {Library(this)}
    override fun copy(text:String)=screen().copy(text)
    override fun chooseDirectory(done:(File?)->Unit)=screen().chooseDirectory(done)
    override fun importText(done:(String?)->Unit)=screen().importText(done)
    override fun save(name:String,data:ByteArray,done:(String)->Unit)=screen().save(name,data,done)
    override fun pdf(title:String,paragraphs:List<String>)=screen().pdf(title,paragraphs)
    private val prefs by lazy {getSharedPreferences("settings",MODE_PRIVATE)}
    override val data get()=File(filesDir,"stories")
    override val exports get()=filesDir
    private val key by lazy {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        (ks.getKey("df.v1",null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("df.v1",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());generateKey()
        }
    }
    override val secrets=object:Secrets{
        override fun get(name:String):String?{
            val raw=prefs.getString(name,null)?.let {Base64.decode(it,Base64.NO_WRAP)} ?: return null
            return Cipher.getInstance("AES/GCM/NoPadding").run{init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,raw.copyOfRange(0,12)));updateAAD(name.toByteArray());doFinal(raw,12,raw.size-12).toString(Charsets.UTF_8)}
        }
        override fun put(name:String,value:String){
            val encrypted=Cipher.getInstance("AES/GCM/NoPadding").run{init(Cipher.ENCRYPT_MODE,key);updateAAD(name.toByteArray());iv+doFinal(value.toByteArray())}
            check(prefs.edit().putString(name,Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit())
        }
    }
}
class MainActivity : ComponentActivity() {
    private val app get()=application as DeepFantasyApplication
    private var onImport:((String?)->Unit)?=null
    private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)runCatching { contentResolver.openInputStream(uri)!!.use {s ->
            val bytes=ByteArrayOutputStream();val buffer=ByteArray(4096)
            while(true){val n=s.read(buffer);if(n<0)break;require(bytes.size()+n<=12000);bytes.write(buffer,0,n)}
            onImport?.invoke(bytes.toString("UTF-8").removePrefix("\uFEFF"))
        }}.onFailure {Toast.makeText(this,"TXT / MD ≤ 12 KB",Toast.LENGTH_LONG).show()}
        onImport=null
    }
    private var pending:ByteArray?=null;private var onSave:((String)->Unit)?=null
    private val saver=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        if(uri!=null && pending!=null)runCatching {contentResolver.openOutputStream(uri,"wt")!!.use{it.write(pending!!)};onSave?.invoke(uri.toString())}.onFailure {Toast.makeText(this,it.javaClass.simpleName,Toast.LENGTH_LONG).show()}
        pending=null;onSave=null
    }
    fun importText(done:(String?)->Unit){onImport=done;picker.launch(arrayOf("text/plain","text/markdown","text/*"))}
    fun save(name:String,data:ByteArray,done:(String)->Unit){pending=data;onSave=done;saver.launch(name)}
    fun chooseDirectory(done:(File?)->Unit){
        val dirs=listOfNotNull(filesDir,getExternalFilesDir(null)).distinct()
        android.app.AlertDialog.Builder(this).setTitle("DeepFantasy").setItems(dirs.map {it.absolutePath}.toTypedArray()){_,i->done(dirs[i])}.show()
    }
    fun copy(text:String){getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("DeepFantasy",text))}
    fun pdf(title:String,paragraphs:List<String>):ByteArray {
        val doc=PdfDocument();var n=1
        fun newPage()=doc.startPage(PdfDocument.PageInfo.Builder(595,842,n++).create())
        var page=newPage();var y=44f
        try{
            for((index,text) in (listOf(title)+paragraphs).withIndex()){
                val paint=TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {textSize=if(index==0)20f else 12f;color=Color.BLACK}
                val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,495).build()
                for(i in 0 until layout.lineCount){
                    if(y>784){doc.finishPage(page);page=newPage();y=44f}
                    val line=text.substring(layout.getLineStart(i),layout.getLineEnd(i)).trimEnd()
                    page.canvas.drawText(line,48f,y+paint.textSize,paint);y+=paint.textSize*1.65f
                };y+=10
            }
            doc.finishPage(page);return ByteArrayOutputStream().use{doc.writeTo(it);it.toByteArray()}
        }finally{doc.close()}
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        app.attach(this)
        setContent {
            Box(Modifier.fillMaxSize().background(Paper).safeDrawingPadding().imePadding()) {
                App(app.library) { enabled, back -> BackHandler(enabled, back) }
            }
        }
        window.decorView.post {
            val lightBars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.decorView.windowInsetsController?.setSystemBarsAppearance(lightBars, lightBars)
        }
    }
    override fun onDestroy(){app.detach(this);super.onDestroy()}
}
