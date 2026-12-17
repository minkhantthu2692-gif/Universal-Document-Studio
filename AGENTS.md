# AGENTS.md — Instructions for every coding agent

## Mission
Build Universal Document Studio as a maintainable, production-oriented native Android application. This repository is an incremental engineering workspace, not a request to implement every feature at once.

## Mandatory workflow
For every task:
1. Inspect the repository and read this file plus relevant docs.
2. Read `docs/STATUS.md`, `docs/ROADMAP.md`, relevant ADRs and the selected feature spec.
3. State the exact task scope and acceptance criteria before editing.
4. Make the smallest coherent implementation.
5. Add or update unit, integration, UI or screenshot tests appropriate to the change.
6. Run available checks: formatting, compilation, tests, lint.
7. Update `docs/STATUS.md`, `docs/CHANGELOG.md`, and relevant documentation.
8. Report files changed, tests run, results, known limitations and the single recommended next task.
9. Stop. Do not continue into the next roadmap item without a new instruction.

## Git and GitHub workflow (mandatory)
- Target repository: `https://github.com/minkhantthu2692-gif/Universal-Document-Studio.git`, configured as remote `origin`.
- At the start of every task: run `git status`, confirm the current branch and remote, run `git fetch origin`, and compare local and remote history. Preserve all user modifications.
- If the local workspace and remote repository have unrelated or diverged histories, stop and report the safest integration strategy before any destructive operation.
- At the end of every completed task: run the relevant build, tests and lint; inspect `git diff`; scan for secrets, API keys, passwords, credentials, personal data and generated temporary files; update `docs/STATUS.md` and `docs/CHANGELOG.md`; create one task-specific commit; push to the configured branch; verify the push result.
- One completed roadmap task = one logical commit. Never combine unrelated tasks. Do not push incomplete or unverified work.
- Commit message convention: `feat(scope): description`, `fix(scope): description`, `refactor(scope): description`, `docs(scope): description`, `test(scope): description`, `build(scope): description`.
- Never use `git push --force`, `git reset --hard`, `git clean -fd`, or rewrite shared history.
- Never commit secrets, `.env` files, `local.properties`, keystores, API keys, tokens, personal documents, or build outputs.
- If authentication, network access, branch protection or conflicts prevent pushing, preserve local work and report the exact command and error. Never claim a push succeeded without confirmation.
- The full command-level procedure is documented in `docs/specs/AGENTIC_WORKFLOW.md`.

## Scope control
- Never implement multiple roadmap phases in one run.
- Never scaffold placeholder screens for every future feature unless the current task explicitly asks for a navigation shell.
- Do not rewrite unrelated modules or perform opportunistic refactors.
- If a dependency/API/version is uncertain, verify official documentation and compatibility before adding it.
- If a requirement is ambiguous and materially affects data loss, security, architecture or user experience, ask one focused question rather than guessing.

## Architecture rules
- Kotlin is the primary language.
- Jetpack Compose is the native UI framework.
- Material 3 Expressive is the sole design system. Use official Material components where available; build custom components only when a real product need exists and preserve Material interaction, semantics, accessibility and motion conventions.
- Keep UI, domain logic, persistence, file access, parsing engines, AI providers and export engines separated.
- Feature modules depend on domain contracts, not concrete parser/provider implementations.
- Use repository interfaces so local persistence can later be replaced or supplemented by cloud implementations.
- Keep document IR independent of UI and file formats.
- Preserve original source data, unsupported package parts and source mappings where possible.
- Use immutable UI state and unidirectional data flow.
- Use Kotlin Coroutines/Flow for asynchronous work; WorkManager for deferrable/persistent jobs. Do not use foreground services unless a user-visible, policy-compliant ongoing task truly requires one.
- Never perform parsing, OCR, image processing, AI calls, ZIP/XML traversal, large rendering or export on the main thread.

## Material Expressive design rules
- All screens, dialogs, menus, navigation, drawers, buttons, switches, sliders, progress/loading/status indicators, sheets, toolbars, chips, cards and empty/error states must follow Material 3 Expressive.
- Use Material 3 color roles and typography tokens; avoid arbitrary one-off colors.
- Support system theme, light, dark, wallpaper-derived dynamic color where available, custom Material palettes and pure-color palettes.
- Theme preview must be isolated from committed settings until the user applies it.
- App icon selection must use supported Android adaptive/monochrome icon resources and safe in-app preview; do not imply arbitrary launcher replacement is universally supported.
- Shape system must be tokenized and user-adjustable within accessible bounds.
- Motion settings must respect system animator settings and reduced-motion preferences.
- Avoid visual clutter, excessive icons, unnecessary cards and nested dialogs.
- All interactive controls require accessibility labels, touch targets, keyboard/focus support and clear states.
- English and Myanmar localization must use Android resources; do not concatenate translated sentence fragments.

## UI/UX architecture rules (ADR-0044)
- Primary navigation is limited to Home, Documents, Projects and Settings. Never add a content type, AI assistant, export flow or future feature as a new primary bottom-navigation destination.
- A document's lifecycle (source/details, extraction, review, editor, export) lives in a nested document workspace under Documents. Text, tables, images, equations, shapes, charts and page layout coexist inside one unified editor workspace, not as separate top-level tabs.
- Use one selection-aware contextual toolbar per editor workspace: a compact primary action row, overflow for rare actions, and an expandable panel or dedicated screen for complex properties/workflows. Show only actions backed by implemented model operations; never show fake or decorative controls.
- Use `AlertDialog` only for short confirmations/single-value prompts; use `ModalBottomSheet` only for short contextual choices/pickers/action groups; use `DropdownMenu` for compact overflow; use dedicated screens or expandable panels for complex workflows. Never use a bottom sheet as navigation or as a replacement for a feature screen.
- Keep the shell's single `Scaffold`/top bar; nested screens are content-only and do not nest scaffolds. Reuse shared screen/state components and existing Material 3 color/typography/shape/spacing tokens; do not introduce a second design system or decorative dashboard styling.
- Preserve per-destination state and Android Back behaviour across nested routes. Do not imply persistence for in-memory sample screens; label sample mode and real save state honestly.
- Future features have documented navigation/interaction placements (see `docs/specs/UI_REDESIGN_PLAN.md`), but their screens are built only when the underlying domain capability exists.
- See `docs/specs/MOBILE_NAVIGATION.md`, `DOCUMENT_EDITOR_UX.md`, `CONTEXTUAL_TOOLBARS.md`, `SHEET_DIALOG_USAGE.md`, `UI_COMPONENT_GUIDELINES.md` and `UI_REDESIGN_PLAN.md`.

## Local-first, privacy and security
- Store working projects in app-private storage by default. Use Storage Access Framework for user-selected external files and export destinations.
- Do not request broad storage permissions when SAF is sufficient.
- Original files are immutable inputs; create project copies/references and derived assets separately.
- API keys must be encrypted at rest using Android Keystore-backed encryption. Never log keys, authorization headers, prompts containing private content or full document text.
- Key backup must be explicit, encrypted, authenticated and opt-in. Never export plaintext API keys by default.
- Explain that encrypted backup passphrases cannot be recovered by the app.
- Do not send document content to AI without explicit user action and a clear scope preview.
- Provide per-task provider/model overrides while retaining global defaults.
- Usage controls must estimate/report usage where provider data permits; do not promise exact cost for providers that do not expose it.
- Do not fabricate provider health or usage data. Distinguish local connectivity, authentication, model availability, quota and provider outage.
- No cloud dependency in the initial release. Keep cloud interfaces future-ready without shipping inactive cloud UI.

## AI/BYOK rules
- Provider model catalogs must be fetched dynamically from provider endpoints where supported.
- If a provider does not expose model discovery, explain the limitation and allow a user-entered model identifier; do not hard-code a supposedly current catalog.
- Cache model catalog metadata with timestamp, provider and expiry; support refresh, search, filters and recently used.
- Support multiple keys per provider with labels, active/default selection, last-tested time and status.
- Keep global defaults and per-task overrides separate.
- AI setup is optional; no AI configuration must not block import, extraction, editing or export.
- Route tasks by capability (text, vision, structured output, streaming) and user choice. Never silently switch providers/models if that could change privacy, cost or output behavior.
- Add request cancellation, timeouts, retry policy with bounded retries, token/context limits, prompt preview and content-scope preview.
- Avoid sending full documents when selected text, selected element, page or relevant excerpts are sufficient.
- Do not automatically retry non-idempotent paid requests after uncertain network failures.
- Usage protection: preflight context estimate, maximum output tokens, user-set daily/session budget, confirmation for large requests, request history and optional per-task limits.

## Document processing rules
- Native parsing first; OCR only for scanned/image content or missing text.
- OCR language/model packs are downloadable, versioned, checksummed, license-reviewed and stored locally.
- Unsupported OCR languages must show a model download flow; do not pretend unsupported languages work by default.
- Keep OCR output, confidence, bounding boxes, script/language detection and user corrections.
- Preserve source page, bounding box, source element/package part, extraction method and confidence in source mapping.
- Use page virtualization, bounded bitmap caches, streaming ZIP/XML processing and cancellation.
- Export must validate output and report unsupported/lost elements.

## Real-world document extraction rules
- Never assume source documents are clean, straight, complete, high-resolution, digitally generated, or single-script.
- Plan for low resolution, blur, motion blur, noise, compression artifacts, poor lighting, shadows, reflections, faded text, tilt, perspective distortion, curved/book pages, partial capture, irregular frames, borderless tables, merged cells, handwriting, mixed Burmese/English text, equations, charts and diagrams.
- Keep the original source immutable. Store processed variants separately and record preprocessing provenance. Never destroy source information.
- Preprocess adaptively from measured quality signals. Do not apply every filter blindly.
- Recognition engines must be replaceable interfaces selected by capability: printed OCR, handwriting recognition, layout analysis, table recognition, math recognition, image preprocessing and document quality assessment. Do not couple the product to one OCR library or one AI model.
- Distinguish directly detected content, OCR-recognized content, reconstructed layout, inferred information, uncertain/unreadable content and missing content. Never silently invent missing words, table values, equations or visual details.
- Provide a human-in-the-loop review and correction workflow before final reconstruction. Surface confidence and low-confidence regions, support original/processed comparison, and allow reclassification and reading-order/table correction.
- Burmese OCR and handwriting recognition require dedicated feasibility testing and benchmarking. Never assume parity with printed English OCR.
- See `docs/specs/IMAGE_PREPROCESSING.md`, `DOCUMENT_QUALITY.md`, `OCR_HANDWRITING.md`, `LAYOUT_ANALYSIS.md`, `TABLE_FIGURE_EXTRACTION.md`, `CONFIDENCE_UNCERTAINTY.md`, `HUMAN_CORRECTION.md` and `EXTRACTION_BENCHMARKING.md`.

## Dependency management
- Use version catalogs (`gradle/libs.versions.toml`) and centralized repositories.
- Pin stable compatible versions; avoid dynamic `+` versions.
- Check license, Android compatibility, minSdk, transitive dependencies, maintenance and binary size before adopting a library.
- Do not add a dependency for a trivial function already supported by Android/Kotlin.
- Record significant dependency decisions in an ADR.

## Code quality
- Prefer small cohesive classes and interfaces.
- Avoid giant ViewModels, God objects, global mutable state and direct UI-to-database access.
- Use typed errors/results; do not swallow exceptions.
- Validate external files and ZIP entries; guard against zip bombs, malformed XML, oversized images and path traversal.
- Include tests for malformed, unsupported and large inputs.
- Keep APIs documented where cross-module.
- No secrets, personal documents or real API keys in source control.

## Definition of done
A task is complete only when:
- Acceptance criteria are met.
- Relevant tests pass or failures are clearly documented.
- No unrelated scope was added.
- Accessibility, localization and theme behavior are considered.
- `STATUS.md` and `CHANGELOG.md` are updated.
- Limitations and next task are reported.
