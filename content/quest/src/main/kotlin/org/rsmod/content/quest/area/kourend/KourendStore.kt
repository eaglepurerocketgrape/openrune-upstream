package org.rsmod.content.quest.area.kourend

enum class KourendStore(
    val keeper: String,
    val city: String,
    internal val talkedVarbit: String,
) {
    Arceuus("Regath", "Arceuus", "varbit.veos_arceuus"),
    Hosidius("Horace", "Hosidius", "varbit.veos_hosidius"),
    Lovakengj("Munty", "Lovakengj", "varbit.veos_lovakengj"),
    Piscarilius("Leenz", "Port Piscarilius", "varbit.veos_piscarilius"),
    Shayzien("Jennifer", "Shayzien", "varbit.veos_shayzien"),
}
