package org.rsmod.tools.safespot

import dev.openrune.ServerCacheManager
import dev.openrune.filesystem.Cache
import dev.openrune.gamevals.GameValProvider
import dev.openrune.map.GameMapDecoder
import dev.openrune.map.GameMapSpawnSink
import dev.openrune.map.MapSingletons
import dev.openrune.map.npc.MapNpcDefinition
import dev.openrune.map.obj.MapObjDefinition
import java.nio.file.Paths
import java.util.Collections
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

private const val USAGE =
    """
Usage (run from the repo root, needs .data/cache/{LIVE,SERVER} and .data/gamevals*):
  ./gradlew :tools:safespot:run --args="<options>"

Options:
  --plane N                 plane (default 0)
  --npc-box x0,z0,x1,z1     NPC area: every tile in the box is an NPC start tile
  --npc-tiles "x,z;x,z"     NPC area: explicit start tiles (added to the box)
  --npc-name NAME           NPC config name (use _ for spaces); gives the size. Without
                            --npc-tiles it also takes the NPC's cache spawns inside --npc-box
  --size N                  NPC size (default 1; auto with --npc-name)
  --range N                 player attack range (Ranged 7, Magic 10)
  --search x0,z0,x1,z1      player tiles to test
  --entrance x,z            tile the player walks in from (must be walkable)
  --walk-pad N              extra tiles around --search the player may walk through (default 40)
  (JSON: "covers" = NPC spawn tiles shot from the player tile; "engages" = NPCs that the player can
   still shoot from the tile where their chase ends. Ranking: engages, then covers.)
  --top N                   ranked safespots in the summary (default 15)
  --all                     also print unsafe candidates in range
  --ascii                   also print a map of the search box ('#' blocked, 'x' blocks sight,
                            '+' wall edge, 'N' NPC tile, 'S' safespot, 'E' entrance)
  --wander N                NPCs may also start from any walkable tile within N of a spawn tile
                            (cache wanderRange: 4 for moss giants; default 0 = spawn tile only)
  --list-spawns             only print --npc-name spawns in --npc-box
  --revision N              cache revision (default 241)
"""

fun main(args: Array<String>) {
    val opt = parse(args)
    if (opt.isEmpty() || "help" in opt) {
        println(USAGE)
        return
    }
    val plane = opt["plane"]?.toInt() ?: 0
    val revision = opt["revision"]?.toInt() ?: 241

    val spawns = Collections.synchronizedList(ArrayList<Pair<Int, CoordGrid>>())
    GameValProvider.load()
    val cache = Cache.load(Paths.get(".data", "cache", "SERVER"))
    ServerCacheManager.init(cache, revision)
    val sink =
        object : GameMapSpawnSink {
            override fun onNpcSpawn(def: MapNpcDefinition, coords: CoordGrid) {
                spawns += def.id to coords
            }

            override fun onObjSpawn(def: MapObjDefinition, coords: CoordGrid) = Unit
        }
    GameMapDecoder.decodeAll(sink, cache)

    var size = opt["size"]?.toInt() ?: 1
    val box = opt["npc-box"]?.let(::box)
    val npcTiles = LinkedHashSet<Tile>()
    val name = opt["npc-name"]?.lowercase()?.replace('_', ' ')
    val explicit = opt["npc-tiles"]?.split(';')?.map(::tile)
    if (name != null && explicit == null) {
        val matching =
            spawns
                .filter { (id, c) ->
                    c.level == plane &&
                        ServerCacheManager.getNpc(id)?.name?.lowercase() == name &&
                        (box == null || box.contains(Tile(c.x, c.z)))
                }
                .sortedWith(compareBy({ it.second.x }, { it.second.z }))
        for ((id, c) in matching) {
            val type = ServerCacheManager.getNpc(id)!!
            println(
                """{"spawn":{"id":$id,"name":"${type.name}","size":${type.size},"x":${c.x},"z":${c.z},"plane":${c.level},"moveRestrict":"${type.moveRestrict}","attackRange":${type.attackRange},"wanderRange":${type.wanderRange}}}"""
            )
            npcTiles += Tile(c.x, c.z)
            size = type.size
        }
    } else {
        if (name != null) {
            // Explicit tiles (e.g. an NPC that spawns on a loc): the name only supplies the size.
            val type = ServerCacheManager.getNpcs().values.first { it.name.lowercase() == name }
            println(
                """{"npcType":{"id":${type.id},"name":"${type.name}","size":${type.size},"moveRestrict":"${type.moveRestrict}","attackRange":${type.attackRange},"wanderRange":${type.wanderRange}}}"""
            )
            size = type.size
        }
        box?.let { npcTiles += it.tiles() }
        explicit?.let { npcTiles += it }
    }
    if ("list-spawns" in opt) return
    require(npcTiles.isNotEmpty()) { "No NPC tiles: pass --npc-box, --npc-tiles or --npc-name" }

    val range = opt["range"]!!.toInt()
    val search = box(opt["search"]!!)
    val entrance = tile(opt["entrance"]!!)
    val top = opt["top"]?.toInt() ?: 15

    val finder = SafespotFinder(MapSingletons.collision)
    val walkable = finder.reachable(plane, entrance, search.pad(opt["walk-pad"]?.toInt() ?: 40))
    val tiles = npcTiles.toList()
    val radius = opt["wander"]?.toInt() ?: 0
    val wander = tiles.associateWith { finder.wanderArea(plane, it, size, radius) }
    val candidates =
        search.tiles().filter { it in walkable }.map { finder.evaluate(plane, it, wander, size, range) }
            .filter { it.covered.isNotEmpty() }

    println(
        """{"query":{"plane":$plane,"npcSize":$size,"range":$range,"npcTiles":${tiles.size},"wander":$radius,"search":"${opt["search"]}","entrance":"${opt["entrance"]}","walkableTiles":${walkable.size}}}"""
    )
    for (c in candidates) {
        if (c.safe || "all" in opt) println(json(c, plane, range))
    }
    val safe = candidates.filter { it.safe }.sortedWith(compareByDescending<Candidate> { it.engaged.size }.thenByDescending { it.covered.size })
    if ("ascii" in opt) {
        println("""{"ascii":[${ascii(plane, search, tiles, safe.map { it.player }.toSet(), entrance).joinToString(",") { "\"$it\"" }}]}""")
    }
    println(
        """{"summary":{"candidatesInRange":${candidates.size},"safe":${safe.size},"top":[${
            safe.take(top).joinToString(",") { """{"x":${it.player.x},"z":${it.player.z},"plane":$plane,"covers":${it.covered.size},"engages":${it.engaged.size}}""" }
        }]}}"""
    )
}

private fun json(c: Candidate, plane: Int, range: Int): String =
    """{"player":{"x":${c.player.x},"z":${c.player.z},"plane":$plane},"safe":${c.safe},"covers":${c.covered.size},"engages":${c.engaged.size},"npcs":[${
        c.npcs.joinToString(",") {
            """{"x":${it.npc.x},"z":${it.npc.z},"los":${it.los},"distance":${it.distance},"inRange":${it.inRange(range)},"reachesMelee":${it.reachesMelee},"stuckAt":${it.stuckAt?.let { t -> "[${t.x},${t.z}]" }},"engageable":${it.engageable}}"""
        }
    }]}"""

private fun parse(args: Array<String>): Map<String, String> {
    val out = HashMap<String, String>()
    var i = 0
    while (i < args.size) {
        val key = args[i].removePrefix("--")
        val value = args.getOrNull(i + 1)?.takeUnless { it.startsWith("--") }
        out[key] = value ?: ""
        i += if (value != null) 2 else 1
    }
    return out
}

private fun tile(s: String): Tile = s.trim().split(',').let { Tile(it[0].trim().toInt(), it[1].trim().toInt()) }

private fun box(s: String): Box = s.split(',').map { it.trim().toInt() }.let { Box(it[0], it[1], it[2], it[3]) }

private fun ascii(plane: Int, box: Box, npcs: List<Tile>, safe: Set<Tile>, entrance: Tile): List<String> {
    val flags = MapSingletons.collision
    val npcSet = npcs.toSet()
    return (box.z1 downTo box.z0).map { z ->
        val row =
            (box.x0..box.x1).joinToString("") { x ->
                val t = Tile(x, z)
                val f = flags[x, z, plane]
                when {
                    t == entrance -> "E"
                    t in safe -> "S"
                    t in npcSet -> "N"
                    f == CollisionFlagMap.DEFAULT_COLLISION_FLAG -> " "
                    f and (CollisionFlag.LOC or CollisionFlag.BLOCK_WALK or CollisionFlag.GROUND_DECOR) != 0 ->
                        if (f and CollisionFlag.LOC_PROJ_BLOCKER != 0) "X" else "#"
                    f and 0xFF != 0 -> "+"
                    else -> "."
                }
            }
        "$z $row"
    } + listOf("x0=${box.x0}")
}
