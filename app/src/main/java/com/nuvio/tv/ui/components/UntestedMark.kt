package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** Draws "Untested" over the top of a new page that hasn't been tried on real devices yet. Take it off the page once it has. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UntestedMark(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    content()
    Text(
        stringResource(R.string.untested_mark), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.OnSecondary,
        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = NuvioTheme.spacing.xs)
            .background(NuvioTheme.colors.Secondary, CircleShape).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xxs)
    )
}
