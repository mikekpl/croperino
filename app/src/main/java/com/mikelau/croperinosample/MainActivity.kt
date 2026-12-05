package com.mikelau.croperinosample

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mikelau.croperino.AspectRatio
import com.mikelau.croperino.CropOptions
import com.mikelau.croperino.CroperinoContract
import com.mikelau.croperino.CroperinoRequest
import com.mikelau.croperino.sample.SampleScreen
import com.mikelau.croperino.sample.SampleTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SampleTheme {
                // The demo UI lives in :sample-shared so the iOS app shows the same screen.
                SampleScreen { onImage ->
                    // Android-only: the Activity-based API for View / XML apps.
                    val context = LocalContext.current
                    val launcher = rememberLauncherForActivityResult(CroperinoContract()) { uri ->
                        if (uri == null) return@rememberLauncherForActivityResult
                        val bitmap = context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
                        if (bitmap != null) onImage(bitmap.asImageBitmap(), "Contract result: $uri")
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("View-based apps (CroperinoContract)", style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = {
                                    launcher.launch(CroperinoRequest(options = CropOptions(aspectRatio = AspectRatio.Square)))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Launch CroperinoActivity") }
                        }
                    }
                }
            }
        }
    }
}
