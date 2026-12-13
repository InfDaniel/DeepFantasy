package story.runtime

import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*

internal fun Engine.installLegacyScriptFixture() = db.tx {
    for (language in listOf("zh-CN", "en")) {
        val world = "dock-" + language
        if (db.one("SELECT id FROM world_version WHERE id=?", world) == null) {
            publishWorld(operator, dockWorld(language), world)
        }
        seedScript(language)
    }
}

private fun dockWorld(l: String) = worldSpec(l,tr(l,"闭馆前的错箱","The Last Crossing"),tr(l,
    "闭馆铃响过第一声，档案馆的两只木箱却被送到了码头。船夫把跳板收起一半，末班渡船只余一个位置。木箱的黄铜密码盘还锁着。",
    "The archive bell strikes. Two misdirected crates wait at the quay. The ferryman has drawn the gangplank halfway in. One berth remains, and a brass combination lock seals the crate."))

private fun Engine.seedScript(l:String) {
    val script="crossing-"+l;val world="dock-"+l
    if(db.one("SELECT id FROM script_version WHERE id=?",script)!=null)return
    val preview=parse(db.one("SELECT preview FROM world_version WHERE id=?",world)!!.s("preview")).jsonObject
    val rules=listOf(
        Triple("open",tr(l,"封条归档","The seal restored"),"OPENED"),
        Triple("miss",tr(l,"错过渡船","The missed crossing"),"MISSED"))
    db.run("INSERT INTO script_version VALUES(?,'[]',?,?,1,?,?, '[]')",script,world,operator,hash(script),preview)
    rules.forEachIndexed {i,(key,title,value)->
        val condition=obj("op" to "eq","subject" to "crate","field" to "lockAttempt","value" to value)
        val effect=obj("resultKey" to key,"sharedText" to title,"privateTexts" to empty)
        db.run("INSERT INTO script_rule VALUES(?,?,?,'ENDING',?,?,?)",id(),script,key,i,condition,effect)
    }
}
