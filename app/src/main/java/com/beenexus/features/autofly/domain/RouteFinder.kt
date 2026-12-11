package com.beenexus.features.autofly.domain

import com.beenexus.core.models.RouteEdge
import java.util.PriorityQueue

data class Route(val nodes: List<String>, val seconds: Double)

/**
 * Flight Assistant. Граф строится ТОЛЬКО из замеров игрока (встроенный секундомер),
 * поэтому время маршрута отражает реальные перемещения, а не выдуманную карту.
 * Рёбра двусторонние; повторные замеры усредняются в репозитории.
 */
class RouteFinder(edges: List<RouteEdge>) {

    private val graph: Map<String, List<Pair<String, Double>>> = buildMap<String, MutableList<Pair<String, Double>>> {
        edges.filter { it.seconds > 0 && it.from != it.to }.forEach { e ->
            getOrPut(e.from) { mutableListOf() }.add(e.to to e.seconds)
            getOrPut(e.to) { mutableListOf() }.add(e.from to e.seconds)
        }
    }

    val knownNodes: Set<String> get() = graph.keys

    /** Кратчайший путь (Дейкстра). null — точки не связаны замерами. */
    fun shortest(from: String, to: String): Route? {
        if (from == to) return Route(listOf(from), 0.0)
        if (from !in graph || to !in graph) return null
        val dist = HashMap<String, Double>().apply { put(from, 0.0) }
        val prev = HashMap<String, String>()
        val queue = PriorityQueue<Pair<String, Double>>(compareBy { it.second })
        queue.add(from to 0.0)
        while (queue.isNotEmpty()) {
            val (node, d) = queue.poll()
            if (d > (dist[node] ?: Double.MAX_VALUE)) continue
            if (node == to) break
            graph[node].orEmpty().forEach { (next, w) ->
                val nd = d + w
                if (nd < (dist[next] ?: Double.MAX_VALUE)) {
                    dist[next] = nd
                    prev[next] = node
                    queue.add(next to nd)
                }
            }
        }
        val total = dist[to] ?: return null
        val path = ArrayDeque<String>()
        var cur: String? = to
        while (cur != null) {
            path.addFirst(cur)
            cur = prev[cur]
        }
        return Route(path.toList(), total)
    }

    /**
     * Маршрут через несколько точек со стартом в [start] (и возвратом, если [returnToStart]).
     * До 7 точек — полный перебор порядков, больше — жадный «ближайший сосед».
     */
    fun plan(start: String, stops: List<String>, returnToStart: Boolean): Route? {
        val targets = stops.distinct().filter { it != start }
        if (targets.isEmpty()) return Route(listOf(start), 0.0)
        val orders: Sequence<List<String>> =
            if (targets.size <= 7) permutations(targets) else sequenceOf(greedyOrder(start, targets) ?: return null)
        var best: Route? = null
        for (order in orders) {
            val sequence = listOf(start) + order + if (returnToStart) listOf(start) else emptyList()
            val route = join(sequence) ?: continue
            if (best == null || route.seconds < best.seconds) best = route
        }
        return best
    }

    private fun join(points: List<String>): Route? {
        val nodes = mutableListOf(points.first())
        var total = 0.0
        for (i in 0 until points.lastIndex) {
            val leg = shortest(points[i], points[i + 1]) ?: return null
            nodes += leg.nodes.drop(1)
            total += leg.seconds
        }
        return Route(nodes, total)
    }

    private fun greedyOrder(start: String, targets: List<String>): List<String>? {
        val left = targets.toMutableList()
        val order = mutableListOf<String>()
        var cur = start
        while (left.isNotEmpty()) {
            val next = left.mapNotNull { t -> shortest(cur, t)?.let { t to it.seconds } }.minByOrNull { it.second }
                ?: return null
            order += next.first
            left.remove(next.first)
            cur = next.first
        }
        return order
    }

    private fun permutations(items: List<String>): Sequence<List<String>> = sequence {
        if (items.size <= 1) {
            yield(items)
        } else {
            for (i in items.indices) {
                val rest = items.toMutableList().also { it.removeAt(i) }
                for (p in permutations(rest)) yield(listOf(items[i]) + p)
            }
        }
    }

    companion object {
        /** Скользящее среднее для повторного замера одного и того же отрезка. */
        fun mergeSample(old: RouteEdge, newSeconds: Double): RouteEdge =
            old.copy(
                seconds = (old.seconds * old.samples + newSeconds) / (old.samples + 1),
                samples = old.samples + 1
            )
    }
}
