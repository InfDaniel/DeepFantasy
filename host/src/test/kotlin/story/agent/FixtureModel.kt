package story.agent
import kotlinx.serialization.json.*
import story.contracts.*
import story.domain.*
class FixtureModel : Model {
 override fun call(profile: Profile,purpose: String,language: String,prompt: Prompt)=Reply(fixture(purpose,language,prompt))
    private fun fixture(purpose: String,l: String,p: Prompt): JsonObject {
        val i=p.input
        return when(purpose) {
            "REVIEW" -> {
                val text=i.str("text")
                val indirect = Regex("甲的编号|他的密码|对方的密码|their (code|number)|the other.player.s code",RegexOption.IGNORE_CASE).containsMatchIn(text)
                obj("pass" to (text.isNotBlank() && (!indirect || literal(text)!=null || i.opt("knownCode")=="true")))
            }
            "RESOLVE" -> obj("draw" to if(i.getValue("contestants").jsonArray.size>1 && i.str("stage")!="final")i.str("stage") else "none")
            "PLAN" -> obj("contestants" to i.getValue("actions").jsonArray.map { it.jsonObject }.filter { Regex("船|登渡|boat|berth|ferry",RegexOption.IGNORE_CASE).containsMatchIn(it.str("text")) }.map { it.str("actor") })
            "CHARACTER_GENERATE" -> sampleCharacter(l, i.str("title"), i.num("seat").toInt(), i.num("variation").toInt())
            "RANDOM_SETUP" -> {
                val sample = sampleRandomSetup(l, i.opt("capacity")?.toInt() ?: 0, i.opt("sample")?.toInt() ?: 0)
                if (i.opt("worldOnly") == "true") JsonObject(sample - "characters") else sample
            }
            "EPILOGUE" -> obj("text" to (i.opt("fixedEnding")?.plus("\n\n").orEmpty()+tr(l,"那些选择终于成为往事。"+(p.history.lastOrNull()?.body ?: "")+" 此后，他们记得自己曾在这里作出的决定。","Their choices passed into memory. "+(p.history.lastOrNull()?.body ?: "")+" What they chose here stayed with them.")))
            else -> obj("text" to sampleNarration(l, p))
        }
    }
}
