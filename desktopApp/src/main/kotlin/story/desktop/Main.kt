package story.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.sun.jna.platform.win32.Crypt32Util
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import story.client.*
import story.contracts.num
import story.contracts.obj
import story.contracts.str
import story.domain.WorldMood
import story.domain.WorldPreferences
import story.domain.WorldType
import story.domain.worldSpec
import story.runtime.Secrets
import kotlinx.serialization.json.jsonObject
import story.ui.App
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.*
import java.nio.file.*
import java.util.Base64
import java.util.prefs.Preferences
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter

private class WindowsPlatform : Platform {
    private val prefs by lazy { Preferences.userRoot().node("studio/deepfantasy") }
    override val data by lazy { File(prefs.get("data",File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),"DeepFantasy").absolutePath)) }
    override val exports by lazy { File(prefs.get("exports",System.getProperty("user.home"))) }
    override val secrets=object:Secrets{
        override fun get(name:String)=prefs.get("secret-"+story.contracts.hash(name),null)?.let { Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(it)).toString(Charsets.UTF_8) }
        override fun put(name:String,value:String){
            prefs.put("secret-"+story.contracts.hash(name),Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(value.toByteArray())));prefs.flush()
        }
    }
    override fun chooseDirectory(done:(File?)->Unit) {
        val picker=JFileChooser().apply {fileSelectionMode=JFileChooser.DIRECTORIES_ONLY}
        done(if(picker.showOpenDialog(null)==JFileChooser.APPROVE_OPTION)picker.selectedFile else null)
    }
    override fun openDirectory(directory: File): Boolean = runCatching {
        if (!directory.isDirectory || !java.awt.Desktop.isDesktopSupported()) return false
        val desktop = java.awt.Desktop.getDesktop()
        if (!desktop.isSupported(java.awt.Desktop.Action.OPEN)) return false
        desktop.open(directory)
        true
    }.getOrDefault(false)
    override fun copy(text:String){Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text),null)}
    override fun importText(done:(String?)->Unit) {
        val dialog=JFileChooser().apply {fileFilter=FileNameExtensionFilter("Text / Markdown","txt","md")}
        if(dialog.showOpenDialog(null)==JFileChooser.APPROVE_OPTION){
            val f=dialog.selectedFile
            if(f.length()<=12000)done(f.readText().removePrefix("\uFEFF")) else JOptionPane.showMessageDialog(null,"TXT / MD ≤ 12 KB")
        }
    }
    override fun save(name:String,data:ByteArray,done:(String)->Unit) {
        val d=JFileChooser(exports).apply {selectedFile=File(exports,name)}
        if(d.showSaveDialog(null)!=JFileChooser.APPROVE_OPTION)return
        val path=d.selectedFile.toPath().toAbsolutePath()
        if(Files.exists(path) && JOptionPane.showConfirmDialog(null,"Replace "+path.fileName+"?","DeepFantasy",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return
        val tmp=Files.createTempFile(path.parent,".deepfantasy-",".tmp")
        try {
            Files.write(tmp,data)
            try{Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)}
            catch(e:AtomicMoveNotSupportedException){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING)}
            prefs.put("exports",path.parent.toString());done(path.toString())
        }finally{Files.deleteIfExists(tmp)}
    }
    override fun pdf(title:String,paragraphs:List<String>):ByteArray = PDDocument().use {doc ->
        val fonts=File(System.getenv("WINDIR") ?: "C:/Windows","Fonts")
        val file=listOf("simfang.ttf","simhei.ttf","Deng.ttf","arialuni.ttf","arial.ttf").map {File(fonts,it)}.first {it.isFile}
        val font=PDType0Font.load(doc,file)
        var page=PDPage(PDRectangle.A4).also(doc::addPage)
        var content=PDPageContentStream(doc,page);var y=790f
        fun line(text:String,size:Float) {
            if(y<55){content.close();page=PDPage(PDRectangle.A4).also(doc::addPage);content=PDPageContentStream(doc,page);y=790f}
            content.beginText();content.setFont(font,size);content.newLineAtOffset(48f,y);content.showText(text);content.endText();y-=size*1.65f
        }
        try{
            for((index,p) in (listOf(title)+paragraphs).withIndex()){
                val size=if(index==0)20f else 11f
                for(raw in p.lines()){
                    val text=StringBuilder();var width=0f
                    raw.codePoints().forEach { cp ->
                        val c=String(Character.toChars(cp));val char=if(runCatching{font.encode(c)}.isSuccess)c else "?"
                        val w=font.getStringWidth(char)*size/1000
                        if(width+w>495f){line(text.toString(),size);text.clear();width=0f}
                        text.append(char);width+=w
                    };line(text.toString(),size)
                };y-=8
            }
        }finally{content.close()}
        ByteArrayOutputStream().use {doc.save(it);it.toByteArray()}
    }
}
@Composable
private fun BoxScope.StoryScrollbar(list: LazyListState) {
    if (list.canScrollBackward || list.canScrollForward) {
        VerticalScrollbar(rememberScrollbarAdapter(list),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 4.dp))
    }
}

@Composable
private fun BoxScope.PageScrollbar(scroll: androidx.compose.foundation.ScrollState) {
    if (scroll.canScrollBackward || scroll.canScrollForward)
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 3.dp))
}

fun main(args:Array<String>) {
    val verify=args.size==2 && args[0] in setOf("--verify-launch", "--verify-settings", "--verify-models", "--verify-narrow", "--verify-story", "--verify-lobby", "--verify-worlds", "--verify-create", "--verify-create-fr", "--verify-create-de", "--verify-create-narrow", "--verify-create-preview")
    val evidence=if(verify)File(args[1]) else null
    try {
        val platform = WindowsPlatform()
        val lib=Library(if (evidence == null) platform else object : Platform by platform {
            override val data = Files.createTempDirectory(evidence.absoluteFile.parentFile.toPath(), "desktop-preview-").toFile()
            override val secrets = object : Secrets {
                private val values = java.util.concurrent.ConcurrentHashMap<String, String>()
                override fun get(name: String): String? = values[name]
                override fun put(name: String, value: String) { values[name] = value }
            }
        })
        try {
            if (verify) lib.completeFirstRunGuide()
            if (verify && args[0] == "--verify-create-fr") lib.locale("fr-FR")
            if (verify && args[0] == "--verify-create-de") lib.locale("de-DE")
            if (verify && args[0] == "--verify-create-preview") {
                val preferences = WorldPreferences(WorldType.Fantasy, WorldMood.Warm).stored()
                lib.saveWorldEditor("ai:zh-CN", obj("preferences" to preferences, "previewPreferences" to preferences,
                    "showPreview" to true, "draft" to obj("title" to "山间邮路",
                        "setting" to "春天雪线退去时，几座山村会一起修复邮路。每座村子都照看一段，负责借出火把、雨具和会记路的蓝鸟。平日里，学徒们靠替邻居送信认识不同的山路。\n\n去年有一座桥在雨季垮掉，河两岸的居民便在浅滩上修起临时渡口。本周是渡口开放的第一天，大家可以重新商量邮件怎么分送。",
                        "opening" to "你在渡口看见一位邮差把两封信摆在石桌上。送上山的信怕雨，送下山的一封希望天黑前交到收信人手里。邮差问你想先帮哪一边。")))
            }
            val previewWorld = if (verify && args[0] in setOf("--verify-story", "--verify-lobby", "--verify-launch")) {
                lib.confirmWorld(worldSpec("zh-CN", "山城旧站",
                    "每个周六，旧车站都会借给社区举办交换集市。最近车站要翻修，街坊们正讨论搬迁期间怎样维持集市。",
                    "离开场还有半小时，一位邻居带着两张画有备选场地的地图找到了你。"), generated = false)
            } else null
            val previewStory = if (verify && args[0] == "--verify-story") {
                val room = lib.create(requireNotNull(previewWorld), "zh-CN", 1, null)
                lib.bind(room, "林简", "集市的志愿者")
                val lobby = lib.call("lobby.read", obj("room" to room))
                lib.call("room.start", obj("room" to room, "revision" to lobby.num("revision")))
                room
            } else if (verify && args[0] == "--verify-lobby") lib.create(requireNotNull(previewWorld), "zh-CN", 3, null) else null
            if (verify && args[0] == "--verify-launch") {
                val room = lib.create(requireNotNull(previewWorld), "zh-CN", 1, null)
                lib.bind(room, "林简", "集市的志愿者")
                val lobby = lib.call("lobby.read", obj("room" to room))
                lib.call("room.start", obj("room" to room, "revision" to lobby.num("revision")))
                lib.recordShelfVisit(room)
                lib.create(previewWorld, "zh-CN", 2, 60000L)
            }
            application(exitProcessOnExit=false) {
                val width = if (verify && args[0] in setOf("--verify-narrow", "--verify-create-narrow")) 580.dp else 1120.dp
                Window(onCloseRequest=::exitApplication,title="DeepFantasy",state=rememberWindowState(width=width,height=800.dp)){
                    LaunchedEffect(window) {
                        window.iconImages = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256).map { size ->
                            javax.imageio.ImageIO.read(WindowsPlatform::class.java.getResource("/deepfantasy-$size.png"))
                        }
                    }
                    if(!verify) App(lib, desktop = true, storyScrollbar = { StoryScrollbar(it) }, pageScrollbar = { PageScrollbar(it) }) else {
                        val layer=rememberGraphicsLayer()
                        Box(Modifier.fillMaxSize().drawWithContent {
                            layer.record {this@drawWithContent.drawContent()}
                            drawLayer(layer)
                        }) { App(lib, desktop = true, previewSettings = when (args[0]) {
                            "--verify-settings", "--verify-narrow" -> "General"
                            "--verify-models" -> "Models"
                            else -> null
                        }, previewCreate = args[0].startsWith("--verify-create"), previewWorlds = args[0] == "--verify-worlds", previewRoom = previewStory, storyScrollbar = { StoryScrollbar(it) }, pageScrollbar = { PageScrollbar(it) }) }
                        LaunchedEffect(Unit) {
                            kotlinx.coroutines.withTimeout(12000) {
                                while(layer.size.width==0 || layer.size.height==0)withFrameNanos { }
                            }
                            check(window.isDisplayable)
                            check(lib.listRooms().all {it["id"]!=null})
                            kotlinx.coroutines.delay(450)
                            withFrameNanos { }
                            val bitmap=layer.toImageBitmap().asSkiaBitmap()
                            org.jetbrains.skia.Image.makeFromBitmap(bitmap).use { image ->
                                val bytes=checkNotNull(image.encodeToData()).use {it.bytes}
                                evidence!!.writeBytes(bytes)
                            }
                            exitApplication()
                        }
                    }
                }
            }
        }finally{lib.close()}
    } catch(e:Throwable) {
        val file=if(verify)File(args[1]+".error") else File(System.getenv("LOCALAPPDATA"),"DeepFantasy/startup-error.log")
        file.parentFile?.mkdirs()
        file.writeText(e.stackTraceToString())
        throw e
    }
}
