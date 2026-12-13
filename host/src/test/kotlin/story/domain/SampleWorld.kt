package story.domain
import kotlinx.serialization.json.*
import story.contracts.*
fun sampleRandomSetup(lang: String, capacity: Int, variant: Int = 0): JsonObject {
    if (variant != 0) return otherSampleSetup(lang, capacity, variant)
    fun pair(zh: String, en: String) = tr(lang, zh, en)
    val characters = listOf(
        obj("name" to pair("闻舟", "Mara"), "traits" to listOf(pair("做事仔细", "Methodical"), pair("愿意替人解围", "Protective")),
            "background" to pair(
                "你是邮局的夜班分拣员，认得镇上每一户的门牌。去年风暴中，你按登记簿上的旧地址送去一封求助信，让一艘船白等了整夜。此后你养成了先核对两份地址的习惯，今天轮到你在柜台认领这批退潮信件。",
                "You sort the night mail and know every house number in town. Last year you sent a plea for help to an old address in the ledger, and a boat waited for rescue all night. You have checked addresses against two sources ever since. Today you are on duty at the counter to receive the ebb-tide mail.")),
        obj("name" to pair("迟夏", "Finn"), "traits" to listOf(pair("乐于交谈", "Sociable"), pair("遇事先试一试", "Hands-on")),
            "background" to pair(
                "你给镇上的渔船修舵，熟悉河对岸仍在使用的旧门牌。去年停渡那天，你靠妹妹口述的路线把邻居接回家，发现镇上的登记簿早就过时了。邮局请你带来修船铺的路线图，帮忙核对这批新到的地址。",
                "You repair fishing-boat rudders and know which old house numbers are still used across the river. When the ferry stopped last year, you brought a neighbor home by following your sister's directions and discovered how little the official ledger helped. The post office has asked you to bring the boatyard's route map to compare with today's addresses.")),
        obj("name" to pair("林苇", "Kit"), "traits" to listOf(pair("爱听细节", "Attentive"), pair("不轻易下结论", "Deliberate")),
            "background" to pair(
                "你曾替镇上的住户抄写地址，也替搬家的邻居转交过信件。去年暴雨泡烂了你保管的一册簿子，你花了一整个冬天按人们的回忆把它补齐。今天你在邮局排队办理搬家登记，正好认出了旧簿封皮。",
                "You used to copy addresses for the town and forward letters for neighbors who moved. Last year's storm soaked one of your books, and you spent the winter restoring it from people's memories. Today you are here to register your own move. You recognize the weathered cover of the ledger being laid out on the counter.")),
        obj("name" to pair("陈砚", "Lea"), "traits" to listOf(pair("直来直去", "Forthright"), pair("记得人情", "Loyal")),
            "background" to pair(
                "你在渡口记乘客名单。去年风暴过后，你和船员按借来的邮路图重新绘好了河道入口，平时也替邮局把小件送到对岸。今天你来取明早的运送清单，这关系到哪几处码头得提前留人等船。",
                "You keep the ferry's passenger lists. After last year's storm you helped the crew redraw the river approaches with a borrowed postal map, and you often carry small parcels across. You are at the counter to collect tomorrow morning's delivery list. It determines which landings need someone waiting for the boat."))
    )
    return obj("title" to pair("潮汐邮局", "The Tidal Post"),
        "setting" to pair(
            "在架着木栈道的河口小镇，渔船带来鲜鱼，邮局带来明天的消息。这里退潮时会从旧河床浮出日期写在次日的信。一旦涨潮，湿信封上的地址就会渐渐褪去，因此邮局得趁退潮时核对地址，抄到明早的渡船清单上。\n\n去年风暴冲毁了旧码头。镇民陆续搬到两岸，旧地址还留在登记簿里。渡运刚刚恢复，邮局答应第一批复航的信要送到本人手中。今天新捞起的一批信，写的是风暴前的门牌。",
            "The river town stands on timber walkways above a tidal estuary. Fishing boats bring in the morning catch, and the post office brings in tomorrow's mail. At low tide the old riverbed gives up letters dated a day ahead. As the tide turns, addresses begin to fade from the wet envelopes. The clerks have until then to check them and copy them onto the morning ferry's delivery list.\n\nLast year's storm destroyed the old quay. Families moved to both sides of the river, leaving much of the address ledger out of date. Ferry service has just resumed and the post office has promised to deliver the first letters in person. The sack lifted from the river today contains addresses from before the storm."
        ),
        "opening" to pair(
            "邮局柜台开始收今天的退潮邮件。邮差阿绫解开湿邮袋，第一封信写着「渡口东街十七号」，旁边还有一个新画的小圆圈。她把旧登记簿摊在柜台上，说自己在那里送过信。门边，渡工正用粉笔写下明早经过的三个码头。外头的潮水还在退。",
            "The post office counter opens to receive the day's ebb-tide mail. The carrier Lin undoes a wet sack. The first letter says ‘17 East Ferry Street’ and someone has drawn a fresh circle beside the address. Lin opens the old ledger and says she used to deliver there. At the door a ferryman chalks the three landings he will visit in the morning. Outside, the tide is still going out."
        ),
        "characters" to characters.take(capacity))
}
