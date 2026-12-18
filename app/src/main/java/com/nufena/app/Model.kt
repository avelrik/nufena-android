package com.nufena.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Step(
    val kind: String,
    val title: String,
    val detail: String,
) {
    var status by mutableStateOf("queued")
    var code by mutableStateOf<String?>(null)
    var lang by mutableStateOf<String?>(null)
    var output by mutableStateOf<String?>(null)
    var exit by mutableStateOf<Int?>(null)
    var error by mutableStateOf<String?>(null)
}

data class FileItem(val name: String, val url: String, val image: Boolean, val bytes: Long = 0)

data class VaultAsk(val site: String, val label: String, val scope: String)

class Turn(val question: String) {
    var answer by mutableStateOf("")
    var notice by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var goal by mutableStateOf<String?>(null)
    var running by mutableStateOf(true)
    var steps = mutableStateListOf<Step>()
    var files by mutableStateOf<List<FileItem>>(emptyList())
    // The one step that carried a script, kept the way the page keeps it: the code that ran and
    // what it printed belong under the answer.
    var code by mutableStateOf<String?>(null)
    var lang by mutableStateOf<String?>(null)
    var output by mutableStateOf<String?>(null)
    var exit by mutableStateOf<Int?>(null)
    var liveUrl by mutableStateOf<String?>(null)
    var vault by mutableStateOf<VaultAsk?>(null)
    // The sentence a phone step is about to carry out, shown before it runs, and whether the step
    // stopped because the phone-actions switch is off.
    var deviceSay by mutableStateOf<String?>(null)
    var deviceAsk by mutableStateOf(false)
}
