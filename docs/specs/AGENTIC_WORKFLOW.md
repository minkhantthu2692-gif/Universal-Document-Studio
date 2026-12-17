# Agentic Coding Workflow

## Session template
### Before coding
- Task ID:
- Goal:
- In-scope modules:
- Out-of-scope:
- Acceptance criteria:
- Dependencies/API verification:
- Risks:

### During coding
- Implement only this task.
- Keep changes small.
- Add tests with implementation.
- Do not invent library APIs.
- Do not upgrade unrelated dependencies.
- Do not implement future placeholders unless required.

### Before finishing
- Build:
- Tests:
- Lint/format:
- Files changed:
- Known limitations:
- Documentation updated:
- Status updated:
- Next single task:

## Prompt template
Read AGENTS.md and all relevant docs first. Implement only [TASK_ID] from docs/ROADMAP.md. Scope: [EXACT SCOPE]. Do not implement any other roadmap item. First inspect the current code and report a short implementation plan. Then implement, test, update STATUS.md and CHANGELOG.md, and stop. Follow all architecture, privacy, Material 3 Expressive, localization and performance rules. If a required API or dependency is uncertain, verify official documentation and compatibility before coding. Do not fabricate test results.

## Git and GitHub procedure
Repository: `https://github.com/minkhantthu2692-gif/Universal-Document-Studio.git` (remote `origin`).

### At task start
1. `git status` — confirm clean or identify user changes to preserve.
2. `git branch --show-current` and `git remote -v` — confirm branch and remote.
3. `git fetch origin` — update remote refs.
4. Compare local and remote history. If histories are unrelated or diverged, stop and report a safe integration plan. Never reset, clean, force-push or rewrite shared history.

### Before committing
1. Run the available build, tests and lint.
2. Inspect `git diff` and `git status`; stage only intended files.
3. Scan for secrets, API keys, passwords, tokens, credentials, personal documents, `local.properties`, keystores and generated build artifacts.
4. Update `docs/STATUS.md` and `docs/CHANGELOG.md`, and keep affected specs, ADRs, dependency, security and test docs consistent with the new state.
5. Verify the implementation scope matches exactly one roadmap task.
6. For any UI task, verify it follows the UI/UX architecture (ADR-0044; `MOBILE_NAVIGATION.md`, `DOCUMENT_EDITOR_UX.md`, `CONTEXTUAL_TOOLBARS.md`, `SHEET_DIALOG_USAGE.md`, `UI_COMPONENT_GUIDELINES.md`, `UI_REDESIGN_PLAN.md`): primary destinations are not expanded for feature tools, screens are content-only under the shell, only implemented actions are shown, loading/empty/error/sample states are honest, English/Myanmar strings use resources, and accessibility is considered. Update affected specs, tests, screenshots and `docs/specs/DESIGN_SYSTEM.md` status when behavior intentionally changes. Never present host screenshot/unit results as device accessibility or persistence verification.

### Commit and push
1. Create one logical commit per completed roadmap task using `feat|fix|refactor|docs|test|build(scope): description`.
2. Push to the configured branch. Never use `--force`.
3. Verify the push result. If authentication, network, branch protection or conflicts block the push, preserve local work and report the exact command and error. Never claim success without confirmation.

