package com.orbit.assistant.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.orbit.OrbitBridge
import com.orbit.assistant.ui.components.PageScaffold

@Composable
fun OrbitSystemsScreen(onBack: () -> Unit) {
    var output by remember { mutableStateOf(OrbitBridge.systems()) }
    var key by remember { mutableStateOf("hotel") }
    var value by remember { mutableStateOf("Taj") }
    var device by remember { mutableStateOf("laptop") }
    var task by remember { mutableStateOf("task-1") }
    var repo by remember { mutableStateOf("https://github.com/owner/repo") }
    var skillId by remember { mutableStateOf("paste skill id") }
    var code by remember { mutableStateOf("if (x = 1)\n  print(x)") }
    val scope = rememberCoroutineScope()

    PageScaffold("ORBIT systems", onBack, scrollState = rememberScrollState()) {
        Column(Modifier.padding(16.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(output)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(key, { key = it }, label = { Text("Memory key") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value, { value = it }, label = { Text("Memory value") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { output = OrbitBridge.addFact(key, value) }) { Text("Save fact") }
            Button(onClick = { output = OrbitBridge.recall(key) }) { Text("Recall fact") }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(device, { device = it }, label = { Text("Device id") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { output = OrbitBridge.registerDevice(device, "laptop") }) { Text("Register device") }
            Button(onClick = { output = OrbitBridge.devices() }) { Text("List devices") }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(task, { task = it }, label = { Text("Task id") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { output = OrbitBridge.handoff(task, device) }) { Text("Handoff to device") }

            Spacer(Modifier.height(12.dp))
            Button(onClick = { output = OrbitBridge.setSeeqEnabled(true) }) { Text("Enable SeeQ tool") }
            Button(onClick = { output = OrbitBridge.seeqStatus() }) { Text("SeeQ status") }
            Button(onClick = { output = OrbitBridge.health() }) { Text("Health check") }
            Button(onClick = { output = OrbitBridge.consent("microphone", true) }) { Text("Consent microphone") }
            Button(onClick = { output = OrbitBridge.export() }) { Text("Export consent record") }
            Button(onClick = { output = OrbitBridge.proposal("https://github.com/example/repo") }) { Text("Review sample repo") }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(repo, { repo = it }, label = { Text("GitHub owner/repo") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { scope.launch { output = OrbitBridge.learnRepo(repo) } }) { Text("Learn repo into skill draft") }
            OutlinedTextField(skillId, { skillId = it }, label = { Text("Skill draft id") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { output = OrbitBridge.approveLearnedSkill(skillId.trim()) }) { Text("Approve learned skill") }
            Button(onClick = { output = OrbitBridge.learnedSkills() }) { Text("List learned skills") }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(code, { code = it }, label = { Text("Code to coach") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { output = OrbitBridge.codeCoach(code) }) { Text("Coach this code") }
        }
    }
}
