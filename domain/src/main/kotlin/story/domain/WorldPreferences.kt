package story.domain

import kotlinx.serialization.json.JsonObject
import story.contracts.obj
import story.contracts.opt

enum class WorldType(val zh: String, val en: String) {
    Random("随机", "Random"),
    Modern("现代生活", "Modern life"),
    Relationships("情感与成长", "Relationships and growth"),
    Travel("旅行与冒险", "Travel and adventure"),
    Fantasy("奇幻与神话", "Fantasy and myth"),
    Eastern("东方幻想与江湖", "Eastern fantasy and wuxia"),
    ScienceFiction("科幻与未来", "Science fiction and the future"),
    Mystery("悬疑与推理", "Mystery and deduction"),
    History("历史与架空历史", "History and alternate history"),
    Building("经营与建设", "Management and building"),
    Survival("灾难与生存", "Disaster and survival"),
    Horror("惊悚与恐怖", "Thriller and horror"),
    Surreal("超现实与寓言", "Surrealism and fables")
}

enum class WorldMood(val zh: String, val en: String) {
    Random("随机", "Random"),
    Warm("温暖治愈", "Warm and comforting"),
    Humorous("轻松幽默", "Light and humorous"),
    Romantic("浪漫唯美", "Romantic and lyrical"),
    Wondrous("奇妙梦幻", "Wondrous and dreamlike"),
    Mysterious("神秘悬疑", "Mysterious and suspenseful"),
    Tense("紧张刺激", "Tense and thrilling"),
    Uplifting("热血振奋", "Bold and uplifting"),
    Eerie("阴森恐怖", "Eerie and frightening")
}

data class WorldPreferences(
    val type: WorldType = WorldType.Random,
    val mood: WorldMood = WorldMood.Random,
    val idea: String = ""
) {
    fun stored() = obj("type" to type.name, "mood" to mood.name, "idea" to idea)

    fun prompt(language: String) = obj(
        "type" to type.takeUnless { it == WorldType.Random }?.let { tr(language, it.zh, it.en) },
        "mood" to mood.takeUnless { it == WorldMood.Random }?.let { tr(language, it.zh, it.en) },
        "idea" to idea.trim().takeIf { it.isNotEmpty() }
    )

    companion object {
        const val IDEA_LIMIT = 600

        fun from(data: JsonObject?) = WorldPreferences(
            WorldType.entries.firstOrNull { it.name == data?.opt("type") } ?: WorldType.Random,
            WorldMood.entries.firstOrNull { it.name == data?.opt("mood") } ?: WorldMood.Random,
            data?.opt("idea").orEmpty().take(IDEA_LIMIT)
        )
    }
}
