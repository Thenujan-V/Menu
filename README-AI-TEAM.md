# How to run your AI team

## 1. Install
1. Copy everything in this kit into the root of a new git repo (`git init` first).
2. Install Claude Code and run `claude` from the repo root. It loads `CLAUDE.md` and finds
   the agents in `.claude/agents/` automatically.
3. Check the team is visible: ask *"List the subagents available in this project."*
4. Answer the **blocking** items in `docs/decisions.md` (edit the file yourself, set them to `DECIDED`).

## 2. Your role vs the agents
| Role | Who |
|---|---|
| Client / CEO / product owner | **You.** You own `decisions.md`, approve every phase gate, and review diffs |
| PM / manager | The main Claude Code session (the "lead"). It splits work and delegates to agents |
| Architect, DB, Backend, QA, Security, DevOps | `.claude/agents/*.md` |
| Frontend | `frontend-engineer.md`, dormant until phase 12 |

## 3. Prompts to copy and paste

### Phase 0: design (use plan mode: Shift+Tab until "plan mode")
```
We're in Phase 0 of docs/build-plan.md. Read CLAUDE.md, docs/overview.md and docs/decisions.md.
First list any blocking decision still PENDING and stop if there are any.
Otherwise: use the architect subagent to write docs/architecture.md and ADRs, then the db-engineer
subagent to write docs/db/schema.md for all entities, then the architect to write docs/api/openapi.yaml.
In parallel with the OpenAPI work, use the security-reviewer subagent for docs/security/threat-model.md
and the qa-engineer subagent for docs/qa/test-plan.md and the traceability matrix.
Stop when done and summarise what I need to review.
```

### Phase 1: foundation
```
Phase 1 per docs/build-plan.md, feature file docs/features/01-foundation.md.
Use devops-engineer for infra + CI, then backend-engineer for the skeleton and shared kernel,
and qa-engineer for the AC1–AC7 tests. Run ./mvnw verify. Report the gate status. Do not start Phase 2.
```

### Any slice (phases 2–10), with subagents (cheaper, sequential)
```
Run Phase <N> using the standard slice loop in docs/build-plan.md for docs/features/<file>.md.
Order: db-engineer → backend-engineer and qa-engineer → qa run → security-reviewer → fixes.
Each agent edits only the paths it owns (CLAUDE.md table). If any agent hits a PENDING decision or
a new question, stop and ask me. Finish with: ACs passed/failed, security verdict, files changed.
```

### Any slice, with an agent team (faster, more tokens)
Enable once in `.claude/settings.json`: `{ "env": { "CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS": "1" } }`
```
Create an agent team for Phase <N> (docs/features/<file>.md).
Teammates: "db" using the db-engineer agent type, "backend" using backend-engineer, "qa" using qa-engineer,
"sec" using security-reviewer. db finishes the migration first; backend and qa then work in parallel;
sec reviews once qa reports green. Each teammate edits only its owned paths from CLAUDE.md.
Wait for teammates to finish before you summarise. Don't implement anything yourself.
```

### Useful one-liners
- `Use the security-reviewer subagent to review the last commit.`
- `Use the qa-engineer subagent to re-run the concurrency suite and update traceability.md.`
- `Use the architect subagent to check whether the order module matches architecture.md.`

## 4. Habits that keep the AI team on track
- **One phase per session.** Run `/clear` between phases. The docs carry the memory, not the chat.
- **Read every gate report** before typing "approved". You are the only real reviewer.
- **Commit after every green step**, so a bad agent run is one `git reset` away.
- When an agent asks a question, answer it **in `decisions.md`**, not just in chat, so every future
  agent sees the answer.
- Optional quality gate: add a `TaskCompleted` hook that runs `./mvnw -q verify` and blocks completion
  on failure (see the Claude Code hooks docs).
