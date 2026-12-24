package com.kusic.app.model

import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(val id: Long, val name: String)

enum class Category(val title: String, val type: Int, val field: String) {
    SONG("歌曲", 1, "songs"), ARTIST("歌手", 100, "artists"), ALBUM("专辑", 10, "albums")
}

data class CatalogCard(
    val id: Long, val name: String, val image: String,
    val artists: List<ArtistRef> = emptyList(), val year: String = "", val description: String = "",
) {
    val thumbnail get() = coverWithParam(image, 320)
    val artwork get() = coverWithParam(image, 600)
    val subtitle get() = listOf(artists.joinToString(" / ") { it.name }, year).filter { it.isNotBlank() }.joinToString(" · ")
}

data class CatalogDetail(val card: CatalogCard, val tracks: List<Track>)
data class CatalogPage(val songs: List<Track> = emptyList(), val cards: List<CatalogCard> = emptyList(), val next: Int? = null)
data class SearchSuggestion(
    val keywords: List<String> = emptyList(),
    val artists: List<CatalogCard> = emptyList(),
    val albums: List<CatalogCard> = emptyList(),
    val songs: List<Track> = emptyList(),
) {
    val isEmpty: Boolean get() = keywords.isEmpty() && artists.isEmpty() && albums.isEmpty() && songs.isEmpty()
}
