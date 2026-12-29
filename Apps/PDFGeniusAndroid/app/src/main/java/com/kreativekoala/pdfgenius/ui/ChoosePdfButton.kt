package com.kreativekoala.pdfgenius.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The tools' "Choose PDF" button; while the picked file is copied in (slow for cloud files) it shows progress instead. */
@Composable
fun ChoosePdfButton(loading: Boolean, onClick: () -> Unit) {
    if (loading) {
        CircularProgressIndicator(modifier = Modifier.padding(top = 12.dp))
        Text("Opening PDF...", modifier = Modifier.padding(top = 8.dp))
    } else {
        Button(onClick = onClick, modifier = Modifier.padding(top = 12.dp)) {
            Text("Choose PDF")
        }
    }
}
