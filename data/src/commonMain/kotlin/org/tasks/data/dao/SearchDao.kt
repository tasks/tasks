package org.tasks.data.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.RawQuery
import androidx.room3.RoomRawQuery
import org.tasks.data.TaskMatch
import org.tasks.data.db.Accents
import org.tasks.data.db.SearchIndexes

@Dao
abstract class SearchDao {
    data class Matches(
        val tags: Set<Long> = emptySet(),
        val places: Set<Long> = emptySet(),
        val lists: Set<Long> = emptySet(),
        val filters: Set<Long> = emptySet(),
    )

    suspend fun matches(query: String): Matches =
        if (SearchIndexes.canMatch(query)) {
            val phrase = SearchIndexes.phrase(query)
            Matches(
                tags = tagsMatching(phrase).toSet(),
                places = placesMatching(phrase).toSet(),
                lists = listsMatching(phrase).toSet(),
                filters = filtersMatching(phrase).toSet(),
            )
        } else {
            val globs = Accents.globs(query)
            Matches(
                tags = globs.flatMap { tagsContaining(it) }.toSet(),
                places = globs.flatMap { placesContaining(it) }.toSet(),
                lists = globs.flatMap { listsContaining(it) }.toSet(),
                filters = globs.flatMap { filtersContaining(it) }.toSet(),
            )
        }

    suspend fun taskMatches(query: String): List<TaskMatch> = taskMatchesRaw(RoomRawQuery(query))

    @RawQuery
    internal abstract suspend fun taskMatchesRaw(query: RoomRawQuery): List<TaskMatch>

    @Query("SELECT rowid FROM tag_fts WHERE tag_fts MATCH :phrase")
    internal abstract suspend fun tagsMatching(phrase: String): List<Long>

    @Query("SELECT _id FROM tagdata WHERE name GLOB :glob")
    internal abstract suspend fun tagsContaining(glob: String): List<Long>

    @Query("SELECT rowid FROM place_fts WHERE place_fts MATCH :phrase")
    internal abstract suspend fun placesMatching(phrase: String): List<Long>

    @Query("SELECT place_id FROM places WHERE name GLOB :glob OR address GLOB :glob")
    internal abstract suspend fun placesContaining(glob: String): List<Long>

    @Query("SELECT rowid FROM list_fts WHERE list_fts MATCH :phrase")
    internal abstract suspend fun listsMatching(phrase: String): List<Long>

    @Query("SELECT cdl_id FROM caldav_lists WHERE cdl_name GLOB :glob")
    internal abstract suspend fun listsContaining(glob: String): List<Long>

    @Query("SELECT rowid FROM filter_fts WHERE filter_fts MATCH :phrase")
    internal abstract suspend fun filtersMatching(phrase: String): List<Long>

    @Query("SELECT _id FROM filters WHERE title GLOB :glob")
    internal abstract suspend fun filtersContaining(glob: String): List<Long>
}
