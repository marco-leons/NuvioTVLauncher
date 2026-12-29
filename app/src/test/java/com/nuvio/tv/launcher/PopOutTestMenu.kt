package com.nuvio.tv.launcher

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.ui.navigation.Screen

/** A side menu in an order of its own: a line over Live TV, one app pinned, Settings at the bottom. */
internal fun testMenu(): List<DrawerItem> = listOf(
    Screen.Home.route, Screen.Discover.route, Screen.Search.route, Screen.Library.route, Screen.Apps.route, Screen.Calendar.route,
    Screen.LiveTv.route, Screen.Sports.route, Screen.YouTube.route, Screen.Music.route
).map { DrawerItem(route = it, label = it, icon = Icons.Default.Home, sectionStart = it == Screen.LiveTv.route) } +
    DrawerItem(route = "app:tv.spotify", label = "Spotify", icon = Icons.Default.PlayArrow, appPackage = "tv.spotify") +
    DrawerItem(route = Screen.Settings.route, label = "Settings", icon = Icons.Default.Home, pinnedBottom = true)
