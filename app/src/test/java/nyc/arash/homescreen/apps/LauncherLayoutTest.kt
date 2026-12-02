package nyc.arash.homescreen.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLayoutTest {
    @Test fun defaultsMatchRequestedFavoriteShelf() {
        assertEquals(listOf(
            "com.plexapp.android", "com.spotify.tv.android", "com.amazon.firetv.youtube",
            "com.amazon.firetv.youtube.tv", "com.bamnetworks.mobile.android.gameday.atbat", "org.smarttube.stable",
        ), LauncherLayout.DEFAULT_FAVORITES)
    }

    @Test fun normalizationPreservesOrderAndUnavailablePackages() {
        assertEquals(listOf("plex", "uninstalled.app", "spotify"),
            LauncherLayout.normalizeFavorites(listOf(" plex ", "", "uninstalled.app", "plex", "spotify", "  ")))
    }

    @Test fun moveRetainsOtherAppsInRelativeOrder() {
        assertEquals(listOf("spotify", "youtube", "plex", "mlb"),
            LauncherLayout.moveFavorite(listOf("plex", "spotify", "youtube", "mlb"), 0, 2))
        assertEquals(listOf("mlb", "plex", "spotify", "youtube"),
            LauncherLayout.moveFavorite(listOf("plex", "spotify", "youtube", "mlb"), 3, 0))
    }

    @Test fun invalidMovesLeaveOrderIntact() {
        val ids = listOf("plex", "spotify")
        assertEquals(ids, LauncherLayout.moveFavorite(ids, -1, 0))
        assertEquals(ids, LauncherLayout.moveFavorite(ids, 0, 2))
        assertEquals(ids, LauncherLayout.moveFavorite(ids, 1, 1))
        assertEquals(emptyList<String>(), LauncherLayout.moveFavorite(emptyList(), 0, 0))
    }

    @Test fun helpersAndVpnsAreUtilitiesButStreamingAppsAreNot() {
        listOf("tv.dumbtv.home", "io.github.toolicious.homeonfire", "nyc.arash.homescreen.debug",
            "com.nordvpn.android", "io.privado.android", "com.windscribe.vpn", "com.esaba.downloader",
            "com.amazon.whasettings", "com.amazon.tv.ambient").forEach { assertTrue(it, AppRepository.isUtility(it)) }
        (LauncherLayout.DEFAULT_FAVORITES + listOf("tv.twitch.android.app", "com.amazon.avod", "com.amazon.bueller.music"))
            .forEach { assertFalse(it, AppRepository.isUtility(it)) }
    }

    @Test fun removingFromHomeDropsTheFavoriteAndHidesTheApp() {
        val (favorites, hidden) = LauncherLayout.removeFromHome(listOf("plex", "spotify", "mlb"), setOf("old"), "spotify")
        assertEquals(listOf("plex", "mlb"), favorites)
        assertEquals(setOf("old", "spotify"), hidden)
    }

    @Test fun removingANonFavoriteOnlyHidesIt() {
        val (favorites, hidden) = LauncherLayout.removeFromHome(listOf("plex"), emptySet(), "twitch")
        assertEquals(listOf("plex"), favorites)
        assertEquals(setOf("twitch"), hidden)
    }

    @Test fun favoritingAHiddenAppShowsItOnHomeAgain() {
        val (favorites, hidden) = LauncherLayout.addFavorite(listOf("plex"), setOf("twitch", "old"), "twitch")
        assertEquals(listOf("plex", "twitch"), favorites)
        assertEquals(setOf("old"), hidden)
    }

    @Test fun focusMovesToTheNextTileThenThePreviousAfterRemoval() {
        val visible = listOf("plex", "spotify", "mlb")
        assertEquals("mlb", LauncherLayout.focusAfterRemoval(visible, "spotify"))
        assertEquals("spotify", LauncherLayout.focusAfterRemoval(visible, "mlb"))
        assertEquals(null, LauncherLayout.focusAfterRemoval(listOf("plex"), "plex"))
        assertEquals(null, LauncherLayout.focusAfterRemoval(visible, "missing"))
    }

    @Test fun onlyUserInstalledAppsCanBeUninstalled() {
        assertTrue(AppRepository.isUserInstalled(0))
        assertFalse(AppRepository.isUserInstalled(android.content.pm.ApplicationInfo.FLAG_SYSTEM))
        assertFalse(AppRepository.isUserInstalled(android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))
    }
}
