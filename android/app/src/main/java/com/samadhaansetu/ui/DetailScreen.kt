package com.samadhaansetu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DetailScreen(id: String) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text("Challenge $id")
        Text("Milestones + audit timeline land here.")
    }
}
