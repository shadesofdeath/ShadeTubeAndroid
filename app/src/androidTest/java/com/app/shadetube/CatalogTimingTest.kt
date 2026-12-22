package com.app.shadetube

import android.os.Bundle
import android.os.SystemClock.elapsedRealtime
import androidx.test.platform.app.InstrumentationRegistry
import com.app.shadetube.library.HomeFeed
import com.app.shadetube.library.HomeSection
import com.app.shadetube.ui.search.ResultsState
import com.app.shadetube.ui.search.SearchViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assume.assumeTrue
import org.junit.Test

class CatalogTimingTest {
    @Test fun guestCatalog() = runBlocking {
        val runner = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("benchmark") == "true" && !AppGraph.account.loggedIn)
        fun report(line: String) = runner.sendStatus(2, Bundle().apply { putString("Catalog", line) })
        repeat(2) { i ->
            val start = elapsedRealtime()
            val feed = withTimeoutOrNull(45000) {
                AppGraph.home.feed().first { it is HomeFeed.Open && it.sections.any { row -> row is HomeSection.PopularAndFresh } }
            }
            report("Home $i ms=${elapsedRealtime()-start} loaded=${feed != null}")
            checkNotNull(feed)
        }
        val vm = withContext(Dispatchers.Main) { SearchViewModel() }
        for (query in listOf("Saza E Maut", "Blinding Lights", "Saza E Maut")) {
            val start = elapsedRealtime()
            withContext(Dispatchers.Main) { vm.onTextChange(query) }
            val result = withTimeoutOrNull(30000) {
                vm.state.first {
                    val ready = it.results as? ResultsState.Ready
                    ready?.query == query && ready.results.tracks.isNotEmpty()
                }.results as ResultsState.Ready
            }
            report("$query ms=${elapsedRealtime()-start} tracks=${result?.results?.tracks?.size} first=${result?.results?.tracks?.firstOrNull()?.name}")
            val first = checkNotNull(result).results.tracks.first()
            check(first.name.replace('-', ' ').equals(query, ignoreCase = true))
            check(first.album.images.isNotEmpty())
        }
    }
}
