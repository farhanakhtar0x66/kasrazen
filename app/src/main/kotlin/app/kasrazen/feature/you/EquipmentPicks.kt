package app.kasrazen.feature.you

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.kasrazen.engine.model.Equip
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.theme.Kz

/**
 * One kind of gear that comes in types: picking the kind shows its types, one of which is always chosen. The first
 * type is the lighter one (a doorway bar, straps), so nobody is handed moves their setup can't take by default.
 */
private data class Kinds(val title: String, val types: List<Pair<String, Set<Equip>>>) {
    val all: Set<Equip> = types.flatMap { it.second }.toSet()
}

private val KINDS = listOf(
    Kinds("Pull-up bar", listOf(
        "Doorway bar" to setOf(Equip.PULLUP_BAR),
        "Fixed bar" to setOf(Equip.PULLUP_BAR, Equip.FIXED_BAR),
    )),
    Kinds("Rings or straps", listOf(
        "Straps" to setOf(Equip.RINGS_STRAPS),
        "Gym rings" to setOf(Equip.RINGS_STRAPS, Equip.GYM_RINGS),
    )),
)

/** Every gear choice, the typed kinds first. */
@Composable
fun EquipmentPicks(gear: List<Equip>, onChange: (List<Equip>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
        KINDS.forEach { k ->
            val on = gear.any { it in k.all }
            Choice(k.title, on, {
                onChange(if (on) gear - k.all else gear + k.types.first().second)
            })
            if (on) Row(Modifier.padding(start = Kz.s4), horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                // The type whose set matches exactly is the chosen one; the bigger set wins if both are somehow present.
                val chosen = k.types.lastOrNull { (_, set) -> gear.containsAll(set) }?.first
                k.types.forEach { (label, set) ->
                    Choice(label, label == chosen, { onChange((gear - k.all) + set) }, Modifier.weight(1f))
                }
            }
        }
        Words.pickableEquipment.forEach { e -> Choice(Words.equip(e), e in gear, { onChange(if (e in gear) gear - e else gear + e) }) }
    }
}
