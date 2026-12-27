package com.mauricio.cinecasa.data

/**
 * Demostración honesta: el servidor de prueba manda clásicos cuyo video es en realidad un corto de otro estudio.
 * Aquí solo se dejan los títulos que sí reproducen lo que dicen (el servidor no se toca).
 */
object DemoCatalog {
    private val realMovies = setOf(101, 102, 103, 104, 105, 106, 107)
    private val fakeChannels = setOf(9006, 9007, 9008) // «Cine Clásico», «Terror», «Aventura»: pasan esos mismos cortos

    fun honest(c: Catalog): Catalog {
        val movies = c.movies.filter { it.id in realMovies }
        val channels = c.channels.filter { it.id !in fakeChannels }
        val vc = movies.map { it.cat }.toSet()
        val lc = channels.map { it.cat }.toSet()
        return Catalog(movies, c.shows, channels, c.vodCats.filter { it.id in vc }, c.seriesCats, c.liveCats.filter { it.id in lc })
    }
}
