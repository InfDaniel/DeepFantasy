package story.domain
import kotlinx.serialization.json.*
import story.contracts.*
fun sampleCharacter(lang: String, title: String, seat: Int, variation: Int): JsonObject {
    val index = (seat + variation) % 4
    for (variant in 0..2) {
        val sample = sampleRandomSetup(lang, 4, variant)
        if (sample.str("title") == title) return sample.getValue("characters").jsonArray[index].jsonObject
    }
    val names = listOf("林简" to "Rowan", "于澄" to "Ellis", "周禾" to "Robin", "孟岚" to "Morgan")
    val histories = listOf(
        "你常替附近的人保管交接记录。上次两份清单只差一个字，却让邻居白跑了两趟。今天你带着随身的笔记本来到现场，想亲眼确认发生了什么。" to "You keep handover notes for people nearby. A single wrong word once sent a neighbor on two wasted trips. Today you brought your notebook to see the situation firsthand.",
        "你随一位朋友来到这里。一次走散以后，你学会了留意沿途的人和记号。朋友去办事时托你先留下，回来后把现场的变化告诉对方。" to "You came here with a friend. Getting separated once taught you to notice faces and landmarks. Your friend has stepped away and asked you to remember what changes before they return.",
        "你平日帮街坊修补旧物。一次修理让你发现，看似一样的零件也会留下不同的磨损痕迹。今天有人请你来现场看看，也许能认出一处被忽略的细节。" to "You mend things for your neighbors. One repair taught you how identical parts wear differently. Someone asked you along today in case a small detail needed a practiced eye.",
        "你喜欢记录人们讲述的地方往事。上次整理口述时，两个人对同一天有完全不同的记忆。今天你来听当事人亲口讲述，打算先把不同的说法记下来。" to "You collect local recollections. Two people once gave you very different accounts of the same afternoon. Today you came to hear from the people present and write down their accounts."
    )
    val (nameZh, nameEn) = names[index]
    val (zh, en) = histories[index]
    return obj("name" to tr(lang, nameZh, nameEn), "background" to tr(lang, zh, en),
        "traits" to listOf(tr(lang, "留心细节", "Observant"), tr(lang, "愿意倾听", "Patient listener")))
}
