package story.domain

import kotlinx.serialization.json.JsonObject
import story.contracts.obj

internal fun otherSampleSetup(lang: String, capacity: Int, variant: Int): JsonObject {
    fun t(zh: String, en: String) = tr(lang, zh, en)
    fun role(name: String, background: String, first: String, second: String) =
        obj("name" to name, "background" to background, "traits" to listOf(first, second))

    return if (variant == 1) obj(
        "title" to t("屋顶花园的第一次开门", "The Rooftop Garden Opens"),
        "setting" to t(
            "几条坡道围着一座旧车站。下层还通车，上层屋顶早年用来晒维修工的制服。近几年，住户把屋顶改成一块大家都能使用的菜园。每层楼轮流照看一周，上来浇水的人会在楼下的白板上留下一行记号。\n\n这个周六，车站要把菜园第一次开放给整个街区。夜里一场雨冲走了入口的粉笔箭头，还泡坏了纸质种植图。谁要带访客上来，得先弄清哪块菜地有人代管，哪条走道可以过。",
            "An old railway station sits on a hillside between several steep streets. Trains still run below, but neighbors have turned the former laundry roof into a garden. Each floor takes a week tending it. Anyone who waters a plot adds a mark to the whiteboard downstairs.\n\nThe garden opens to the neighborhood this Saturday. Overnight rain has erased the chalk arrows to the entrance and soaked the planting map. Before visitors come up, someone needs to tell the shared plots from the ones people are minding for absent neighbors, and work out which walkway is open."
        ),
        "opening" to t(
            "楼梯门口已摆好一篮可以分给访客的种子。园丁顾姨提着空水壶上来，发现右侧的走道板松了。楼下一群人正在试门铃。靠墙的白板上还有昨晚留下的浇水记号，扶手边也挂着一张维修工写的便签。",
            "There is already a basket of seeds by the stair door for people to take home. The gardener, Gu, arrives with an empty watering can and finds a loose board on the right-hand walkway. A group downstairs tries the bell. Last night's watering marks are still on the whiteboard, and a handwritten note from the caretaker hangs by the rail."
        ),
        "characters" to listOf(
            role(t("乔安", "Jo"), t("你住二楼，平时帮忙清点种子。去年你把两袋种子放反，大家一起补种了三个星期。今天你答应管分种台，也带来了自己画的小菜地图。", "You live on the second floor and count the seed packets. Last year a mix-up you made cost the group three weeks of replanting. You're here to run the seed table with the sketch you now keep."), t("耐心", "Patient"), t("热心", "Helpful")),
            role(t("小陶", "Tao"), t("你常来车站帮维修工收拾借出的工具，记得每段楼梯通往哪里。去年雨天你带迷路的来客走过南梯，今天负责把访客从楼下领上来。", "You help return the station's loaned tools. Last year you led some lost visitors out by the south stair in the rain. Today you're in charge of guiding people up from the street."), t("细心", "Observant"), t("直爽", "Frank")),
            role(t("夏桥", "Sasha"), t("你的邻居离家照顾亲人，临走把番茄交给你。你去年第一次帮人浇水时弄混过两块地，这次特地抄下白板记号，准备趁开园前核对。", "Your neighbor asked you to take care of her tomatoes while she visits family. You mixed up two plots last year. Before the opening you want to check the watering marks against your own notes."), t("认真", "Diligent"), t("好奇", "Curious")),
            role(t("金宁", "Nina"), t("你在站外的茶摊做事，平常替楼上园丁收送工具。去年修屋顶时你借出过两捆绳，今天来找回一捆，并把茶送给值班的人。", "You work at the tea stall and take in parcels and tools for the gardeners. They borrowed two coils of rope during last year's repairs. You're bringing tea upstairs and hoping to collect a coil."), t("爱聊天", "Talkative"), t("爽快", "Practical"))
        ).take(capacity)
    ) else obj(
        "title" to t("第七码头的移动展厅", "The Traveling Gallery at Pier Seven"),
        "setting" to t(
            "城里的河道曾经用来运粮。如今沿岸有一条小船，轮流在几个社区停靠，展出居民借来的普通旧物。布展靠手写卡片，物品的去向由出借人同意后才会改动，所以船到一站总要有人核对签收册。\n\n第七码头这周提前修好了闸门，船也提前半天靠岸。展览原定傍晚才开放，几位出借人却已经来了。他们发现一只蓝木箱贴了两张标签，一张说是归还，一张说它还要在船上展出一天。",
            "The city used to move grain along this river. A small museum boat now calls at the same landings, exhibiting everyday belongings that residents lend. The crew writes display labels by hand and checks a ledger before changing the destination of any object, since the owner has to agree.\n\nRepairs to the lock at Pier Seven finished early, and the boat has arrived half a day ahead of schedule. The gallery is due to open this evening, but several lenders are already on the quay. A blue wooden box carries two tags, one for return and one for another day on display."
        ),
        "opening" to t(
            "展厅门还没打开，船员把蓝木箱搬到甲板边，朝等候的人举起两张标签。归还签上有签名，展出签却写了较新的日期。岸边有人拿着借条招手，检票桌上还摆着两份当天的清单。",
            "The gallery doors are still closed when a crew member sets the blue box down on deck and lifts the two tags for everyone on the quay to see. One carries a signature, the other a more recent date. A person holding a receipt raises a hand on the shore. Two copies of today's manifest lie on the ticket table."
        ),
        "characters" to listOf(
            role(t("岑朗", "Ren"), t("你替展厅补写展签，认得几位街坊的笔迹。上一次巡展丢过一张归还单，你从临摹的副本才找到借主，今天专门来交另一册底稿。", "You handwrite labels and recognize several neighbors' handwriting. On the previous tour a return slip went missing and your duplicate found the owner. Today you're delivering another book of copies."), t("谨慎", "Careful"), t("重视承诺", "Reliable")),
            role(t("安禾", "Andy"), t("你在码头给等候的人准备折椅。你以前也借过一口箱子，亲眼见过受潮的标签字会散开。今天你带了改好的展签夹来试用。", "You set out chairs on the pier. You once lent a chest and saw the writing on its label run when it got wet. You're here with a redesigned label holder to see whether it works."), t("务实", "Practical"), t("健谈", "Sociable")),
            role(t("易珊", "Iris"), t("你一直收集街坊讲的旧物故事。去年有人要求你删掉一段家事，从那时起，你发表前都会先找本人确认。今天你来归还借走的录音。", "You record neighbors' stories about their belongings. Last year someone asked you to remove a family detail. Ever since, you have checked with the speaker first. You're returning a recording today."), t("善于倾听", "Attentive"), t("克制", "Measured")),
            role(t("林桐", "Lin"), t("你在河对岸帮着看仓库，认得各站的货运签。上回涨水时你帮搬了一批展品，今天顺路带来了岸边临时储藏点的新钥匙。", "You look after a storehouse across the river and know the cargo tags used at each stop. You helped move exhibits the last time water rose. Today you have the new key to the temporary room on the quay."), t("灵活", "Resourceful"), t("不慌张", "Calm"))
        ).take(capacity)
    )
}
