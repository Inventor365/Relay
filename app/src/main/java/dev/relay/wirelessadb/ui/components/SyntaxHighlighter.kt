package dev.relay.wirelessadb.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import dev.relay.wirelessadb.ui.theme.RelayExtendedColors

/**
 * Produces token-highlighted [AnnotatedString] for Windows PowerShell and CMD commands.
 */
object SyntaxHighlighter {

    private val primaryBinaries = setOf(
        "adb", "where", "Get-Command", "Select-Object", "Test-NetConnection", "set", "echo",
    )

    private val adbSubcommands = setOf(
        "pair", "connect", "disconnect", "devices", "version", "mdns", "services",
        "kill-server", "start-server",
    )

    private val operators = setOf("|", "&&", ";", "||", "+=")

    private val endpointPattern = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}:\\d{1,5}$")
    private val placeholderPattern = Regex("<[A-Z0-9_]+>")
    private val sixDigitPattern = Regex("^\\d{6}$")

    fun highlight(command: String, colors: RelayExtendedColors): AnnotatedString {
        return buildAnnotatedString {
            val lines = command.lines()
            lines.forEachIndexed { lineIndex, line ->
                val trimmed = line.trimStart()
                if (trimmed.startsWith("#") || trimmed.startsWith("REM ", ignoreCase = true)) {
                    pushStyle(SpanStyle(color = colors.syntaxComment))
                    append(line)
                    pop()
                } else {
                    highlightLine(line, colors)
                }
                if (lineIndex < lines.lastIndex) {
                    append("\n")
                }
            }
        }
    }

    private fun AnnotatedString.Builder.highlightLine(
        line: String,
        colors: RelayExtendedColors,
    ) {
        // Split while preserving spaces so exact command spacing stays faithful
        val tokenRegex = Regex("(\\s+|&&|\\|\\||[|;]|\\S+)")
        for (match in tokenRegex.findAll(line)) {
            val token = match.value
            when {
                token.isBlank() -> append(token)
                token in operators -> {
                    pushStyle(SpanStyle(color = colors.syntaxOperator, fontWeight = FontWeight.SemiBold))
                    append(token)
                    pop()
                }
                placeholderPattern.containsMatchIn(token) -> {
                    // Highlight placeholder segments inside tokens like 192.168.1.4:<CONNECT_PORT>
                    var cursor = 0
                    for (ph in placeholderPattern.findAll(token)) {
                        if (ph.range.first > cursor) {
                            val prefix = token.substring(cursor, ph.range.first)
                            pushStyle(SpanStyle(color = colors.syntaxEndpoint))
                            append(prefix)
                            pop()
                        }
                        pushStyle(SpanStyle(color = colors.syntaxPlaceholder, fontWeight = FontWeight.SemiBold))
                        append(ph.value)
                        pop()
                        cursor = ph.range.last + 1
                    }
                    if (cursor < token.length) {
                        pushStyle(SpanStyle(color = colors.syntaxEndpoint))
                        append(token.substring(cursor))
                        pop()
                    }
                }
                token in primaryBinaries -> {
                    pushStyle(SpanStyle(color = colors.syntaxCommand, fontWeight = FontWeight.Bold))
                    append(token)
                    pop()
                }
                token in adbSubcommands -> {
                    pushStyle(SpanStyle(color = colors.syntaxSubcommand, fontWeight = FontWeight.SemiBold))
                    append(token)
                    pop()
                }
                token.startsWith("-") -> {
                    pushStyle(SpanStyle(color = colors.syntaxFlag))
                    append(token)
                    pop()
                }
                token.startsWith("\$") || token.startsWith("%") -> {
                    pushStyle(SpanStyle(color = colors.syntaxFlag))
                    append(token)
                    pop()
                }
                endpointPattern.matches(token) || sixDigitPattern.matches(token) -> {
                    pushStyle(SpanStyle(color = colors.syntaxEndpoint, fontWeight = FontWeight.SemiBold))
                    append(token)
                    pop()
                }
                else -> {
                    pushStyle(SpanStyle(color = colors.terminalOnSurface))
                    append(token)
                    pop()
                }
            }
        }
    }
}
