package com.nuvio.tv.ui.screens.ambient

data class AmbientSlide(
    val id: String,
    val title: String,
    val backdropUrl: String,
    val logoUrl: String?,
    val genres: List<String>,
    /** What the Home hero landing opens on Play (the standby screen ignores these). */
    val itemId: String = "",
    val apiType: String = "",
    val rating: String? = null,
    /** One of the viewer's own pictures: no title, and an upright one is shown whole. */
    val isPhoto: Boolean = false
)
