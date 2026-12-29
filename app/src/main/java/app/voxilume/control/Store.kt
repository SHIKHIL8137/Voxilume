package app.voxilume.control

import app.voxilume.voice.BUILT_IN
import app.voxilume.voice.Preset
import app.voxilume.voice.VoiceSettings

enum class Look { SYSTEM, LIGHT, DARK }

data class Saved(
    val on: Boolean = false,
    val voice: VoiceSettings = BUILT_IN[0].voice,
    val mine: List<Preset> = emptyList(),
    val apps: Set<String> = setOf("com.whatsapp", "org.telegram.messenger"),
    val look: Look = Look.SYSTEM,
    /** Show the small switch over calls. */
    val popup: Boolean = true,
    /** The welcome was read to its end. */
    val welcomed: Boolean = false,
)

/** Null when the name is blank or already used. */
fun Saved.withPreset(name: String): Saved? {
    val tidy = name.trim().replace(Regex("\\s+"), " ")
    val used = (BUILT_IN + mine).any { it.name.equals(tidy, ignoreCase = true) }
    return if (tidy.isEmpty() || used) null else copy(mine = mine + Preset(tidy, voice))
}

/** One value per line. The name of a voice comes last, so it may hold anything but a line break. */
fun Saved.encode(): String = buildList {
    add("on $on")
    add("voice ${voice.toText()}")
    add("look $look")
    add("popup $popup")
    add("welcomed $welcomed")
    apps.forEach { add("app $it") }
    mine.forEach { add("mine ${it.voice.toText()} ${it.name}") }
}.joinToString("\n")

/** Damaged text gives the defaults, so the app always starts. */
fun decode(text: String?): Saved = runCatching {
    val lines = text.orEmpty().lines().map { it.substringBefore(' ') to it.substringAfter(' ') }
    fun all(key: String) = lines.filter { it.first == key }.map { it.second }
    Saved(
        on = all("on").single().toBooleanStrict(),
        voice = all("voice").single().toVoice(),
        mine = all("mine").map { Preset(it.substringAfter(' '), it.substringBefore(' ').toVoice()) }
            .filter { it.name.isNotBlank() }.distinctBy { it.name.lowercase() },
        apps = all("app").toSet(),
        look = Look.entries.firstOrNull { it.name == all("look").firstOrNull() } ?: Look.SYSTEM,
        popup = all("popup").firstOrNull() != "false",
        welcomed = all("welcomed").firstOrNull() == "true",
    )
}.getOrDefault(Saved())

private fun VoiceSettings.toText() = toArray().joinToString(",")

private fun String.toVoice(): VoiceSettings {
    val values = split(',').map { it.toFloat() }
    val plain = VoiceSettings().toArray()
    require(values.size in 5..plain.size) // version 1.0 had 5; what an older version did not know stays plain
    return VoiceSettings.from(FloatArray(plain.size) { values.getOrElse(it) { i -> plain[i] } })
}
