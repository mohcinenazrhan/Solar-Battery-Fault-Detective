package com.solarfaultdetective.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Project files that tools and AI reviewers read: they must stay in step with each other. */
class ProjectFilesTest {
    /** The Android project root: the first folder up from the working directory that holds CLAUDE.md. */
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "CLAUDE.md").exists() && File(it, "tools").isDirectory }
        ?: error("CLAUDE.md not found above ${File("").absolutePath}: run tests from the android project")

    /** Codex reads AGENTS.md, Claude reads CLAUDE.md: a stale copy sent reviewers after old rules. */
    @Test fun agentsMdMatchesClaudeMd() {
        fun text(name: String) = File(root, name).readText().replace("\r\n", "\n")
        assertEquals("AGENTS.md must be a copy of CLAUDE.md", text("CLAUDE.md"), text("AGENTS.md"))
    }

    /** Codex reads .agents/skills, Claude reads .claude/skills: each copy differs only in naming AGENTS.md. */
    @Test fun agentSkillsMatchClaudeSkills() {
        val claude = File(root, ".claude/skills").listFiles()!!.filter { File(it, "SKILL.md").exists() }.map { it.name }.sorted()
        val agents = File(root, ".agents/skills").listFiles()!!.filter { File(it, "SKILL.md").exists() }.map { it.name }.sorted()
        assertEquals(claude, agents)
        for (n in claude) {
            fun files(dir: String) = File(root, "$dir/skills/$n").walk().filter { it.isFile }.map { it.relativeTo(File(root, "$dir/skills/$n")).invariantSeparatorsPath }.sorted().toList()
            assertEquals(n, files(".claude"), files(".agents"))
            for (p in files(".claude")) {
                fun text(dir: String) = File(root, "$dir/skills/$n/$p").readText().replace("\r\n", "\n")
                assertEquals("$n/$p", text(".claude").replace("CLAUDE.md", "AGENTS.md"), text(".agents"))
            }
        }
    }

    /** Bash fails on CRLF scripts; .gitattributes keeps them LF in git, this keeps the working copy LF too. */
    @Test fun shellScriptsUseLf() {
        val crlf = File(root, "tools").listFiles()!!.filter { it.extension == "sh" && it.readText().contains('\r') }.map { it.name }
        assertTrue("CRLF in $crlf", crlf.isEmpty())
    }

    /** Every tool the instructions name exists. */
    @Test fun scriptsNamedInClaudeMdExist() {
        val named = Regex("`(?:bash |python )?(?:\\.\\\\)?(?:tools[/\\\\])?([\\w-]+\\.(?:sh|ps1|py))(?: [^`]*)?`").findAll(File(root, "CLAUDE.md").readText()).map { it.groupValues[1] }.toSet()
        assertTrue("emu.sh is cited with arguments and must still be found: $named", "emu.sh" in named)
        val missing = named.filterNot { File(root, "tools/$it").exists() }
        assertTrue("missing tools: $missing", missing.isEmpty())
    }

    /** Skills name tools too (review_brief.py, sync_agents.py): each one they cite exists. */
    @Test fun scriptsNamedInSkillsExist() {
        val re = Regex("(?:bash |python )?(?:\\.\\\\)?tools[/\\\\]([\\w-]+\\.(?:sh|ps1|py))")
        val skills = File(root, ".claude/skills").listFiles()!!.map { File(it, "SKILL.md") }.filter { it.exists() }
        val named = skills.flatMap { f -> re.findAll(f.readText()).map { it.groupValues[1] }.toList() }.toSet()
        assertTrue("review_brief.py, ui.sh and build.ps1 are cited by skills: $named", named.containsAll(listOf("review_brief.py", "ui.sh", "build.ps1")))
        val missing = named.filterNot { File(root, "tools/$it").exists() }
        assertTrue("missing tools: $missing", missing.isEmpty())
    }
}
