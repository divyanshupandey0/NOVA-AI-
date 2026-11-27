package com.example.nova.features.screen_analysis

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nova.features.home.NovaViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenAnalysisScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
    val latestFrame by viewModel.latestScreenBitmap.collectAsStateWithLifecycle()
    val analysisText by viewModel.screenAnalysisText.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isScreenAnalyzing.collectAsStateWithLifecycle()

    var question by remember { mutableStateOf("") }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startScreenSharing(result.resultCode, data)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Screen Sharing & Analysis") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("screen_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSharing) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSharing) "Screen Capture Active" else "Screen Sharing Off",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isSharing) {
                                    "Authorized MediaProjection session running. Stop anytime."
                                } else {
                                    "Android requires your explicit permission before capturing any screen."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.size(12.dp))
                        if (isSharing) {
                            Button(
                                onClick = { viewModel.stopScreenSharing() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.testTag("stop_screen_sharing_button")
                            ) {
                                Icon(Icons.Filled.StopScreenShare, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Stop")
                            }
                        } else {
                            Button(
                                onClick = {
                                    val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                                        as MediaProjectionManager
                                    mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                                },
                                modifier = Modifier.testTag("start_screen_sharing_button")
                            ) {
                                Icon(Icons.Filled.PresentToAll, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }

                latestFrame?.let { bmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Captured screen preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {
                            viewModel.analyzeCurrentScreen("Explain what is currently visible on this screen.")
                        },
                        enabled = latestFrame != null && !isAnalyzing,
                        label = { Text("Explain Screen") },
                        modifier = Modifier.testTag("screen_chip_explain")
                    )
                    AssistChip(
                        onClick = {
                            viewModel.analyzeCurrentScreen("Extract all readable text from this screen cleanly.")
                        },
                        enabled = latestFrame != null && !isAnalyzing,
                        label = { Text("Extract Text") },
                        modifier = Modifier.testTag("screen_chip_extract")
                    )
                    AssistChip(
                        onClick = {
                            viewModel.analyzeCurrentScreen("Describe the UI elements, buttons, and actions available on this screen.")
                        },
                        enabled = latestFrame != null && !isAnalyzing,
                        label = { Text("UI Elements") },
                        modifier = Modifier.testTag("screen_chip_ui")
                    )
                }

                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    label = { Text("Ask a question about the screen") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("screen_question_input")
                )

                Button(
                    onClick = { viewModel.analyzeCurrentScreen(question) },
                    enabled = latestFrame != null && !isAnalyzing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("analyze_screen_button")
                ) {
                    Text(if (isAnalyzing) "Analyzing Screen..." else "Analyze Current Screen")
                }

                if (isAnalyzing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (analysisText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = analysisText,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}
