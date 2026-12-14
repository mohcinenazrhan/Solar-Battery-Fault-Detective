package com.solarfaultdetective.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Project files that tools and AI reviewers read: they must stay in step with each other. */
class ProjectFilesTest {
    private val root = listOf(File("."), File("..")).first { File(it, "CLAUDE.md").exists() }

    /** Codex reads AGENTS.md, Claude reads CLAUDE.md: a stale copy sent reviewers after old rules. */
    @Test fun agentsMdMatchesClaudeMd() {
        fun text(name: String) = File(root, name).readText().replace("\r\n", "\n")
        assertEquals("AGENTS.md must be a copy of CLAUDE.md", text("CLAUDE.md"), text("AGENTS.md"))
    }

    /** Bash fails on CRLF scripts; .gitattributes keeps them LF in git, this keeps the working copy LF too. */
    @Test fun shellScriptsUseLf() {
        val crlf = File(root, "tools").listFiles()!!.filter { it.extension == "sh" && it.readText().contains('\r') }.map { it.name }
        assertTrue("CRLF in $crlf", crlf.isEmpty())
    }

    /** Every tool the instructions name exists. */
    @Test fun scriptsNamedInClaudeMdExist() {
        val named = Regex("`(?:tools/)?([\\w-]+\\.(?:sh|ps1|py))`").findAll(File(root, "CLAUDE.md").readText()).map { it.groupValues[1] }.toSet()
        val missing = named.filterNot { File(root, "tools/$it").exists() }
        assertTrue("missing tools: $missing", missing.isEmpty())
    }
}
