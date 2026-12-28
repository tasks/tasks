package org.tasks.filters

import jakarta.inject.Inject
import org.tasks.billing.PurchaseState
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.dao.SearchDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.Accents
import org.tasks.data.db.SearchTerms
import org.tasks.viewmodel.toDrawerItem

class FilterSearch @Inject constructor(
    private val filterProvider: FilterProvider,
    private val searchDao: SearchDao,
    private val taskDao: TaskDao,
    private val purchaseState: PurchaseState,
) {
    suspend fun search(query: String): List<DrawerItem.Filter> {
        val terms = SearchTerms.parse(query).all
        if (terms.isEmpty()) {
            return emptyList()
        }
        val matches = terms.associateWith { searchDao.matches(it) }
        return filterProvider
            .searchableFilters(matches.values)
            .map { filter -> filter to matches.count { (term, ids) -> filter.matches(term, ids) } }
            .filter { (_, count) -> count > 0 }
            .sortedWith(
                compareByDescending<Pair<Filter, Int>> { (_, count) -> count }
                    .thenByDescending { (filter, _) -> terms.count { filter.startsWord(it) } }
            )
            .map { (filter, _) -> filter.toDrawerItem(purchaseState, taskDao) }
    }

    private fun Filter.matches(query: String, matches: SearchDao.Matches): Boolean = when (this) {
        is CaldavFilter -> calendar.id in matches.lists
        is TagFilter -> tagData.id in matches.tags
        is PlaceFilter -> place.id in matches.places
        is CustomFilter -> filter.id in matches.filters
        else -> Accents.fold(title).contains(Accents.fold(query))
    }

    private fun Filter.startsWord(term: String): Boolean {
        val folded = Accents.fold(term)
        if (folded.isEmpty()) return false
        val texts = when (this) {
            is PlaceFilter -> listOfNotNull(title, place.address)
            else -> listOf(title)
        }
        return texts.map(Accents::fold).any { text ->
            text.indices.any { i -> text.startsWith(folded, i) && (i == 0 || !text[i - 1].isLetterOrDigit()) }
        }
    }
}
