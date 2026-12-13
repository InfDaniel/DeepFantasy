package story.agent

import story.contracts.*
import story.domain.Prompt
import story.domain.tr

internal fun sampleNarration(lang: String, prompt: Prompt): String {
    fun t(zh: String, en: String) = tr(lang, zh, en)
    val input = prompt.input
    val action = input.opt("intent").orEmpty()
    val name = input.opt("name").orEmpty()
    val outcome = input.opt("outcome").orEmpty()
    if (outcome.isNotBlank()) return outcome + "\n\n" + t(
        "船夫把跳板稍稍放低，却依然扶着缆绳。「离岸之前还有一点时间，」他说。他朝木箱旁的签收单抬了抬下巴。那张纸已经叫水汽泡软了，但最下面一栏还留着一个没填的名字。",
        "The ferryman lowers the gangplank a little and keeps his hand on the rope. “We have a moment before I cast off,” he says, nodding at the receipt beside the crate. Damp has softened the paper, but there is still room for a name on the last line.")
    val paused = input.flag("hesitated")
    val pause = if (paused) t("${name}顿了顿。", "$name pauses. ") else ""
    val previous = prompt.history.lastOrNull()?.body.orEmpty()
    if (prompt.stable.contains("屋顶花园的第一次开门") || prompt.stable.contains("The Rooftop Garden Opens")) {
        return pause + if ("南梯" in previous || "south stair" in previous) t(
            "有人把一楼白板拍了下来，举着照片上了屋顶。浇水记号旁边还有个被花盆挡住的箭头，指着西墙的共用菜地。顾姨把原本守在松木板边的人叫了回来，决定先在西边摆出第一筐种子。\n\n这时，一位邻居在门外问她能否把住户代管的番茄也带给来访的小孩。种植图已经晾开，受潮的那一角还能照着白板标记补齐。屋顶入口等人领路，种植图也差最后一处核对。",
            "Someone carries a photo of the downstairs board up to the roof. A pot had been hiding an arrow beside the watering marks, pointing to the shared plot by the west wall. Gu calls back the person guarding the loose board and gets the first basket of seeds ready on the west side.\n\nA neighbor asks at the door whether the children can take tomatoes from the plot she is minding. The map is drying and the damaged corner could still be filled in from the board. People are waiting for a guide, and one part of the map still needs to be checked.") else t(
            "门铃又响了一次，顾姨把空壶放下，先用花盆挡住那块松动的走道板。你站在扶手旁看见雨水把入口画的箭头全带到了墙根，只留下最靠里的一小截。她用鞋尖指给你看，原来那一截指向平时锁着的南梯。\n\n扶手的维修便签上写了今天开锁的时间，比来客约好的时间早半小时。楼下已有孩子在问能不能领种子。南梯的门现在可以试开，白板上还留着昨晚浇水的人名，可以先去确认哪几块要留给住户。",
            "The bell rings again. Gu sets the empty can down and uses a pot to block the loose board. Rain has washed the chalk arrows to the foot of the wall, leaving the end of one line. Gu points out that it leads to the normally locked south stair.\n\nThe caretaker's note says it opens half an hour before the visitors are due. Children downstairs are already asking about the seeds. You can try the south stair or check the names on the board to confirm which plots belong to neighbors.")
    }
    if (prompt.stable.contains("第七码头的移动展厅") || prompt.stable.contains("The Traveling Gallery at Pier Seven")) {
        return pause + if ("票桌" in previous || "ticket table" in previous) t(
            "岸上的来客把借条铺平。原来她提交的是一对同色木箱，后来家里只提前收回其中一只。她用手指框住借条上两个相邻的编号，两张签很可能被分错了。船员没有急着拆掉任何一张，先让人到船尾查看有没有第二只箱。\n\n清单保留了上船时写下的两处小损伤。眼前这只箱子的把手完好，角上却有一道划痕。你可以照编号逐项核对，也可以请出借人描述她急着取回的是哪一只。",
            "The lender flattens her receipt. She lent a pair of boxes in the same color and asked to take one back a day early. She points to the two consecutive numbers. The crew member leaves both labels in place and asks someone to look for the second box at the stern.\n\nThe manifest records a different small mark for each box. The one on deck has an intact handle and a scratch on the corner. You can match the numbers and marks or ask the owner which box she needs back.") else t(
            "船员把最近贴上的展出签暂时用夹子夹好，免得风把它卷进河里。你贴近甲板边看，两个日期的墨色不同，归还签的签名左边还画着一个歪歪的圆。岸上拿借条的人认得这个记号，招手说她的底联上也有。\n\n检票桌的一份清单有港口印章，另一份只有船员的改动笔迹。船还没开门，船员愿意先等借主来解释，也愿意把桌上两份版本翻出来对照。",
            "A crew member clips the newer exhibition tag in place before the breeze takes it. The dates are in different inks. A rough circle beside the signature on the return tag makes the person holding a receipt wave: her copy has that mark as well.\n\nOne list on the ticket table carries a harbor stamp. The other shows only a crew member's handwriting. The boat is still closed to visitors. There is time to ask the lender to explain or compare both lists.")
    }
    val tide = prompt.stable.contains("潮汐邮局") || prompt.stable.contains("The Tidal Post")
    if (!tide) return if (paused) t(
        "${name}顿了顿，把眼前的情形重新打量了一遍。说话的人也停下来等，没有替你作答。\n\n片刻后，对方把刚刚还攥着的东西放了下来，朝你推近一点。「可以先看看，」那人说，「看完再告诉我，你愿意从哪里开始。」",
        "$name pauses to take another look. The person who was speaking falls quiet and waits.\n\nAfter a moment, they put down what they had been holding and slide it a little closer. “Have a look first,” they say. “Then tell me where you want to start.”") else t(
        "眼前的事情没有立刻照预想发展。对方听完，往旁边让了一步，空出能让你看清的位置。\n\n「先从你能确认的地方做起吧，」那人说。留在原地还能多问一句，往前则可以亲眼核实方才错过的细节。",
        "Things do not go quite as expected. The person in front of you listens, then steps aside to give you a clearer view.\n\n“Start with what you can check,” they say. You can stay to ask one more question, or go forward and take a closer look for yourself.")
    return when {
        paused -> t(
            "${name}顿了顿。阿绫以为你还在辨认门牌，没有催，把信封往灯边挪了挪。水顺着信角滴在木柜台上。门外，渡工念了两遍码头的名字，第二遍比第一遍慢，像是怕谁记漏。\n\n阿绫从登记簿里抖出一张夹纸。那是去年风暴后补画的街巷图，红笔把东街折成了两段，旧十七号正卡在断口上。她对着图找了一会儿，放弃了，摊手让你也看。\n\n「要是现在去问渡工，还赶得上。」她说。信封上的墨迹正在变浅，但图纸上那条绕过修船铺的小路还看得清。",
            "$name pauses. Lin takes it for an effort to read the address and slides the envelope closer to the lamp. Water drips from the corner onto the counter. Outside, the ferryman repeats the names of his landings, more slowly this time.\n\nLin shakes a loose sheet out of the ledger. Someone redrew the streets after last year's storm. A red line splits East Street in two exactly where number seventeen used to be. Lin looks a little longer, then lays it flat for you.\n\n“You can still catch him if you go now.” The ink on the envelope has started to fade. The lane past the boatyard is still clear on the map.")
        Regex("响动|声音|脚步|noise|sound|rattle", RegexOption.IGNORE_CASE).containsMatchIn(action) -> t(
            "你循着声音走到门边。不是有人在敲门，是窗底一截松掉的系船绳被风扯起来，绳头上的木牌一下下打在墙上。渡工正要把它收走，看见你盯着木牌，便将它翻过来。\n\n木牌朝墙的一面写着「东街十七」，底下刻了两个细小的箭头，一个指向对岸，一个指向桥下。渡工说，这原是旧码头用来标记转运包裹的牌子。风暴过后，人们还在借用旧牌，刻箭头的人却有好几个。\n\n他把木牌放上窗台，请你先别弄湿背面的粉末。柜台边的阿绫听到门牌号，也把那封信举了起来。两个标记可以放在一起比一比，也可以先问眼前的人最近在哪儿见过这块牌。",
            "You follow the sound to the door. A loose mooring rope is knocking a wooden tag against the wall. The ferryman reaches to gather it in, notices you looking, and turns it over.\n\nThe hidden side reads ‘17 East Street.’ Two small arrows point in different directions, one across the river and one under the bridge. Tags like this once marked parcels at the old quay, he explains. People still reuse them and several hands have taken to carving directions.\n\nHe sets the tag on the sill and asks you to keep the powder on its back dry. Lin hears the house number and holds up the envelope. You can compare the two marks or ask where the tag was last seen.")
        Regex("前往|去往|桥下|go to|head to", RegexOption.IGNORE_CASE).containsMatchIn(action) -> t(
            "循着旧东街的方向，你穿过修船铺前堆着木条的小路。靠近河岸时，蓝门框之间出现一截灰墙。墙下有两块写着十七的木牌，一块挂在门边，另一块搭在装满旧铁器的手推车上。\n\n推车旁的人见你看牌，答说他替搬走的住户收旧物，门边那块牌原是邻街的。沿河的一排房子最近才重新编号，邮局收到的是第一份旧清单。他把手推车挪开，露出墙上用粉笔写的一串新号码。\n\n你认得号码旁边的小圆圈，和湿信封上的像是出自一只手。顺着灰墙可以走到挂这张牌的人家，推车旁的人也还在，能帮你核对墙上的字是谁写的。",
            "Following the old East Street, you pass the slats stacked outside the boatyard. A gray wall appears between the blue doorframes near the water. Two tags say seventeen. One hangs beside a door and the other rests on a handcart full of scraps.\n\nThe person by the cart collects belongings for the families who moved. He says the tag by the door came from the next street. This row was renumbered recently and the post office has the earlier list. He moves his cart, uncovering a new number chalked on the wall.\n\nThe circle beside it looks like the one on the wet envelope. The wall leads to the house with the tag, and the person beside the cart is still there if you want to ask who wrote on it.")
        else -> t(
            "阿绫从柜台下抽出一张随身小图，用铅笔圈出了旧东街。你顺着她指的方向望去，水面另一侧立着一排翻修过的门框，刷成了同一种蓝色。印在信封上的十七号在那里无从分辨。\n\n她给你看两条记录。风暴前，东街十七号住着姓周的一家；复航申请上，同样的门牌号却写在修船铺后院旁。旁边的渡工听见了，说上周还替周家送过炉盖，收货的人在桥下等，和这两条记录都对不上。\n\n渡工把粉笔放回衣袋，仍能再等一会儿。他的随船单上有收货人签过的名字，阿绫手里也有去年最后一册投递记录。潮水还没转向，你有时间核对其中一份，或者走到桥下看看。",
            "Lin pulls a pocket map from under the counter and circles the old East Street. Across the water stands a row of newly repaired doors, all painted the same blue. From here there is no way to pick out number seventeen.\n\nShe shows you two records. Before the storm, the Zhou family lived at that number. On the application to reopen the ferry, the same number appears behind the boatyard. The ferryman overhears. He delivered a stove lid for the family last week, and someone received it under the bridge. Neither record mentions that place.\n\nHe puts away his chalk. He can wait a little longer. There is a signature on his delivery list, and Lin has the last pre-storm delivery ledger. Before the tide turns, there is time to check one of them or see who is under the bridge.")
    }
}
