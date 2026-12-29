package org.rsmod.content.other.special.attacks

import com.google.inject.AbstractModule
import com.google.inject.Scopes
import com.google.inject.multibindings.Multibinder
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.NpcMode
import dev.openrune.types.NpcServerType
import dev.openrune.types.util.ParamMapBuilder
import dev.openrune.util.Wearpos
import jakarta.inject.Inject
import kotlin.reflect.KClass
import org.junit.jupiter.api.Test
import org.rsmod.api.combat.commons.CombatAttack
import org.rsmod.api.combat.commons.CombatStance
import org.rsmod.api.combat.commons.styles.RangedAttackStyle
import org.rsmod.api.combat.commons.types.RangedAttackType
import org.rsmod.api.combat.manager.CombatManagerModule
import org.rsmod.api.combat.weapon.scripts.WeaponAttackStylesScript
import org.rsmod.api.combat.weapon.scripts.WeaponAttackTypesScript
import org.rsmod.api.combat.weapon.styles.AttackStyles
import org.rsmod.api.combat.weapon.types.AttackTypes
import org.rsmod.api.config.refs.params
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.PvPAttackValidateHook
import org.rsmod.api.death.PvPPlayerHitHook
import org.rsmod.api.hit.plugin.NpcHitScript
import org.rsmod.api.npc.vars.intVarn
import org.rsmod.api.specials.SpecialAttack
import org.rsmod.api.specials.SpecialAttackManager
import org.rsmod.api.specials.SpecialAttackModule
import org.rsmod.api.specials.SpecialAttackRegistry
import org.rsmod.api.specials.SpecialAttackRepository
import org.rsmod.api.specials.weapon.SpecialAttackWeapons
import org.rsmod.api.spells.MagicSpellModule
import org.rsmod.api.spells.MagicSpellRegistry
import org.rsmod.api.spells.attack.SpellAttackManager
import org.rsmod.api.spells.attack.SpellAttackRegistry
import org.rsmod.api.spells.attack.SpellAttackRepository
import org.rsmod.api.spells.attack.SpellCastHook
import org.rsmod.api.spells.attack.attack
import org.rsmod.api.spells.runes.combo.ComboRuneRepository
import org.rsmod.api.spells.runes.combo.ComboRuneScript
import org.rsmod.api.spells.runes.compact.CompactRuneRepository
import org.rsmod.api.spells.runes.compact.CompactRuneScript
import org.rsmod.api.spells.runes.subs.RuneSubstituteRepository
import org.rsmod.api.spells.runes.subs.RuneSubstituteScript
import org.rsmod.api.spells.runes.unlimited.UnlimitedRuneRepository
import org.rsmod.api.spells.runes.unlimited.UnlimitedRuneScript
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.factory.npcTypeFactory
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.api.weapons.WeaponAttackManager
import org.rsmod.api.weapons.WeaponRegistry
import org.rsmod.api.weapons.WeaponRepository
import org.rsmod.api.weapons.attack
import org.rsmod.content.other.special.attacks.melee.HalberdSpecialAttack
import org.rsmod.content.other.special.weapons.ranged.VenatorBowWeapons
import org.rsmod.content.skills.magic.spell.attacks.ancient.AncientSpells
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.entity.Npc
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.PluginScript

/** Runs real attacks that reach a second npc: only the aimed npc may call its allies. */
class SecondaryHitCallForHelpTest {
    @Test
    fun GameTestState.`a halberd sweep calls no allies for a neighbour`() = fight { deps, primary ->
        val registry = deps.specials
        with(deps.halberd) { SpecialAttackRepository(registry).register(deps.specialManager) }
        val weapon = InvObj("obj.dragon_halberd")
        val special = registry[weapon] as SpecialAttack.Melee
        player.worn[Wearpos.RightHand.slot] = weapon
        val attack = CombatAttack.Melee(weapon, null, null, stance = CombatStance.Stance1)
        player.withProtectedAccess { special.attack(this, primary, attack) }
    }

    @Test
    fun GameTestState.`a venator ricochet calls no allies for a bounce target`() =
        fight { deps, primary ->
            val registry = WeaponRegistry()
            with(deps.venator) { WeaponRepository(registry).register(deps.weaponManager) }
            val weapon = InvObj("obj.venator_bow", vars = 100)
            player.worn[Wearpos.RightHand.slot] = weapon
            player.worn[Wearpos.Quiver.slot] = InvObj("obj.rune_arrow", 100)
            val ranged = checkNotNull(registry.getRanged(weapon))
            val attack =
                CombatAttack.Ranged(weapon, RangedAttackType.Standard, RangedAttackStyle.Rapid)
            player.withProtectedAccess { ranged.attack(this, primary, attack) }
        }

    @Test
    fun GameTestState.`an area spell calls no allies for a splashed neighbour`() =
        fight { deps, primary ->
            val registry = SpellAttackRegistry()
            with(deps.ancient) { SpellAttackRepository(registry).register(deps.spellManager) }
            val spell =
                checkNotNull(ServerCacheManager.getItem(SMOKE_BURST.asRSCM(RSCMType.OBJ)))
            val magic = checkNotNull(deps.spells.getObjSpell(spell))
            player.setVarBit("varbit.spellbook", ANCIENTS)
            listOf("obj.airrune", "obj.firerune", "obj.chaosrune", "obj.deathrune")
                .forEachIndexed { slot, rune -> player.inv[slot] = InvObj(rune, 100) }
            val burst = checkNotNull(registry[SMOKE_BURST])
            player.withProtectedAccess {
                burst.attack(this, primary, CombatAttack.Spell(null, magic, defensive = false))
            }
        }

    private fun GameTestState.fight(attack: GameTestScope.(Deps, Npc) -> Unit) =
        runInjectedGameTest(
            Deps::class,
            TestModule(),
            NpcHitScript::class,
            specialAttackScript(),
            WeaponAttackStylesScript::class,
            WeaponAttackTypesScript::class,
            ComboRuneScript::class,
            CompactRuneScript::class,
            UnlimitedRuneScript::class,
            RuneSubstituteScript::class,
        ) { deps ->
            val origin = CoordGrid(0, 50, 50, 1, 3)
            val multiway = "area.multiway".asRSCM(RSCMType.AREA).toShort()
            deps.areas.registerAll(ZoneKey.from(origin), listOf(multiway).iterator())

            val aimedType = helper("Warrior")
            val otherType = helper("Guard")
            fun spawn(type: NpcServerType, x: Int, z: Int): Npc {
                val coords = origin.translate(x, z)
                allocZoneCollision(coords)
                return spawnNpc(coords, type)
            }
            val primary = spawn(aimedType, 1, 0)
            val aimedAlly = spawn(aimedType, 1, 6)
            val secondary = spawn(otherType, 2, 0)
            val otherAlly = spawn(otherType, 2, -6)

            player.placeAt(origin)
            listOf("stat.attack", "stat.ranged", "stat.magic").forEach {
                player.setBaseLevel(it, 99)
                player.setCurrentLevel(it, 99)
            }
            // A never-attacked npc reads as in combat during the first ticks of the map clock.
            advance(ticks = 10)

            attack(deps, primary)
            advance(ticks = 10)

            assertTrue(aimedAlly.lastCombat > 0) { "aimed npc did not call its ally" }
            assertTrue(secondary.lastCombat > 0) { "secondary npc did not retaliate" }
            assertEquals(0, otherAlly.lastCombat)
        }

    /** The script that loads the special energy table is internal to its module. */
    @Suppress("UNCHECKED_CAST")
    private fun specialAttackScript(): KClass<PluginScript> =
        Class.forName("org.rsmod.api.specials.scripts.SpecialAttackScript").kotlin
            as KClass<PluginScript>

    private fun helper(name: String): NpcServerType {
        val man = checkNotNull(ServerCacheManager.getNpc("npc.man".asRSCM(RSCMType.NPC)))
        return npcTypeFactory.create {
            this.name = name
            actions = man.actions
            hitpoints = 100
            maxRange = 12
            defaultMode = NpcMode.None
            paramMap =
                ParamMapBuilder().apply { this[params.aggro_call_help] = 9 }.toParamMap()
        }
    }

    private val Npc.lastCombat by intVarn("varn.lastcombat")

    private class Deps
    @Inject
    constructor(
        val areas: AreaIndex,
        val specials: SpecialAttackRegistry,
        val specialManager: SpecialAttackManager,
        val halberd: HalberdSpecialAttack,
        val venator: VenatorBowWeapons,
        val weaponManager: WeaponAttackManager,
        val ancient: AncientSpells,
        val spellManager: SpellAttackManager,
        val spells: MagicSpellRegistry,
    )

    private class TestModule : AbstractModule() {
        override fun configure() {
            install(CombatManagerModule())
            install(MagicSpellModule())
            install(SpecialAttackModule())
            bind(AttackStyles::class.java).`in`(Scopes.SINGLETON)
            bind(AttackTypes::class.java).`in`(Scopes.SINGLETON)
            bind(SpecialAttackWeapons::class.java).`in`(Scopes.SINGLETON)
            bind(ComboRuneRepository::class.java).`in`(Scopes.SINGLETON)
            bind(CompactRuneRepository::class.java).`in`(Scopes.SINGLETON)
            bind(UnlimitedRuneRepository::class.java).`in`(Scopes.SINGLETON)
            bind(RuneSubstituteRepository::class.java).`in`(Scopes.SINGLETON)
            Multibinder.newSetBinder(binder(), SpellCastHook::class.java)
            Multibinder.newSetBinder(binder(), PvPPlayerHitHook::class.java)
            Multibinder.newSetBinder(binder(), NpcAttackValidateHook::class.java)
            Multibinder.newSetBinder(binder(), PvPAttackValidateHook::class.java)
        }
    }

    private companion object {
        const val ANCIENTS = 1
        const val SMOKE_BURST = "obj.62_smoke_burst"
    }
}
