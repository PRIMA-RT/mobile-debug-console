package com.alpharays.mobiledebugconsole.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.alpharays.mobiledebugconsole.DebugConsole
import com.alpharays.mobiledebugconsole.LogLevel

private enum class Screen { HOME, SECOND }

private val httpClient by lazy { createHttpClient() }

@Composable
fun SampleApp() {
    var screen by remember { mutableStateOf(Screen.HOME) }
    var showDialog by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        when (screen) {
            Screen.HOME -> HomeScreen(
                onOpenSecond = { screen = Screen.SECOND },
                onShowDialog = { showDialog = true },
                onShowSheet = { showSheet = true },
            )
            Screen.SECOND -> SecondScreen(onBack = { screen = Screen.HOME })
        }
        if (showDialog) {
            Dialog(onDismissRequest = { showDialog = false }) {
                Column(
                    Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(20.dp).testTag("sampleDialog"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Title("Dialog")
                    Body("The console bubble stays above dialogs.")
                    SampleButton("Close dialog") { showDialog = false }
                }
            }
        }
        if (showSheet) BottomSheet(onDismiss = { showSheet = false })
    }
}

@Composable
private fun HomeScreen(onOpenSecond: () -> Unit, onShowDialog: () -> Unit, onShowSheet: () -> Unit) {
    val scope = rememberCoroutineScope()
    val requests = remember(scope) { SampleRequests(httpClient, scope) }
    var hostText by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Title("Debug Console Sample · $platformName")
        BasicTextField(
            value = hostText,
            onValueChange = { hostText = it },
            singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFFBBBBBB), RoundedCornerShape(8.dp))
                .padding(10.dp)
                .testTag("hostField"),
        )

        Section("Console") {
            SampleButton("Show console", "showConsole") { DebugConsole.show() }
            SampleButton("Hide console", "hideConsole") { DebugConsole.hide() }
            SampleButton("Simulated requests (offline)", "fakeRequests") { SimulatedRequests.record(scope) }
        }

        Section("Navigation") {
            SampleButton("Open second screen", "openSecondScreen", onOpenSecond)
            SampleButton("Show dialog", "showDialog", onShowDialog)
            SampleButton("Show bottom sheet", "showSheet", onShowSheet)
            PlatformActions()
        }

        Section("Logs") {
            SampleButton("println") { println("Hello from println") }
            SampleButton("Platform log ($platformName)") { platformLog(LogLevel.INFO, "Sample", "Hello from the platform logger") }
            SampleButton("Write to stderr") { writeStderr("Hello from stderr") }
            LogLevel.entries.forEach { level ->
                SampleButton("DebugConsole.log(${level.name})", "log${level.name}") {
                    DebugConsole.log(level, "Sample", "${level.name} message from the API")
                }
            }
            SampleButton("Burst of 1000 lines") { repeat(1000) { println("burst line #$it") } }
        }

        Section("Network") {
            SampleButton("GET 200", onClick = requests::get200)
            SampleButton("GET 404", onClick = requests::get404)
            SampleButton("POST JSON with password", onClick = requests::loginWithPassword)
            SampleButton("2× GraphQL, same URL", "graphQLRequests", requests::graphQlPair)
            SampleButton("Invalid host (error)", onClick = requests::invalidHost)
            SampleButton("GET with ?token=", onClick = requests::tokenQuery)
            SampleButton("All of the above", "allRequests", requests::all)
        }
    }
}

@Composable
private fun SecondScreen(onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).testTag("secondScreen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Title("Second screen")
        Body("The console bubble follows navigation.")
        SampleButton("println from second screen") { println("Hello from the second screen") }
        SampleButton("Back", "back", onBack)
    }
}

@Composable
private fun BottomSheet(onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable(onClick = onDismiss)) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .clickable(enabled = false) {}
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(20.dp)
                .testTag("sampleSheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Title("Bottom sheet")
            Body("The console bubble stays above sheets.")
            SampleButton("println from sheet") { println("Hello from the bottom sheet") }
            SampleButton("Close sheet", "closeSheet", onDismiss)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(8.dp))
    BasicText(title.uppercase(), style = TextStyle(fontSize = 13.sp, color = Color(0xFF6B6B6B), fontWeight = FontWeight.SemiBold))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
internal fun SampleButton(label: String, testTag: String? = null, onClick: () -> Unit) {
    BasicText(
        label,
        style = TextStyle(color = Color.White, fontSize = 15.sp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .background(Color(0xFF1D252C), RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    )
}

@Composable
private fun Title(text: String) {
    BasicText(text, style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
}

@Composable
private fun Body(text: String) {
    BasicText(text, style = TextStyle(fontSize = 15.sp, color = Color(0xFF444444)))
}
