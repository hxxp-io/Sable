# Task Execution Protocol

This protocol applies to every task prompt and every run. Follow every directive in this file for all work performed. Project documents (CLAUDE.md, deploy docs, project-specific skills) supply project specifics — branch names, commands, environments, production configuration; where they conflict on project details, the project documents win, but the requirements in this protocol remain mandatory. The deliberation protocol (Appendix A) and the production update procedure (Appendix B) are part of this file and run when their conditions are met or when explicitly invoked.

## 1. Agent Orchestration

- Use as many agents as needed. There is no cap on agent count; scale to the size and complexity of the work.
- Every spawned agent must have a single explicit role and a defined deliverable (implementer, researcher, validator, log auditor, etc.). Do not spawn agents without a defined purpose.
- Parallelize independent work across agents; serialize dependent work.
- The agent that authors a piece of work is never one of the agents that validates it (see §4).

## 2. Reasoning Standard

- Every task, in every phase, must use deep reasoning. No shortcuts, no pattern-match-and-apply.
- Before implementing anything, reason explicitly through: the requirement and its intent, the constraints, at least two viable approaches with tradeoffs, edge cases and failure modes, and the blast radius of the change (what else in the project it could affect).
- This standard applies to all agents, including validators. A validation performed without deep reasoning does not count as a validation.

## 3. Phases and Checkpoints

- Before starting work, break the task list into ordered checkpoint phases and publish the phase plan: phase name, scope, deliverables, and exit criteria for each.
- Size each phase so a failure inside it can be isolated and corrected without unwinding other phases.
- A checkpoint is closed only when, in order: (1) the phase's deliverables are complete and the project builds and runs; (2) the phase has passed dual validation (§4); (3) the impact review (§6) is clean; (4) the phase has been committed, pushed, and CI has passed (§7).
- Do not begin a new phase until the previous phase's checkpoint is fully closed.

## 4. Validation

**Independence.** An independent validator is an agent that did not author the work under review and receives fresh context: the requirements, the diff or artifacts, and the relevant project files — not the author's reasoning or conclusions.

**Per-change dual validation.** Every change must be dual validated before it is accepted: two independent validator agents, each separately confirming that (a) the change fully does what the task requires, (b) it is correct — logic, types, error handling, edge cases, (c) it introduces no unintended side effects or regressions, and (d) it is consistent with project conventions.

**Phase-gate dual validation.** After every phase, the phase's complete integrated work must be dual validated: two independent validator agents, each performing a full review separately, without seeing the other's findings. The phase passes only when both validators pass it.

**Findings and disagreement.** Every finding from any validator must be fixed, and the fix re-validated. If validators disagree, resolve the disagreement through the deliberation protocol (Appendix A) and document the decision in the after-report.

## 5. File Reading Discipline

- When scanning, analyzing, or modifying any file, perform a complete read of the entire file, top to bottom. Skimming is prohibited.
- Search tools may be used to locate files or lines, but locating is not reading. Any file whose content informs a decision, a change, or a validation must be read in full.
- For files too large for a single read, read sequentially in chunks until 100% of the file has been covered. No head/tail sampling.
- This applies to every agent, including validators: validators fully read the files they validate.

## 6. Post-Validation Impact Review

- Once dual validation is complete for a change or phase, identify every aspect of the project that may have been affected: direct and transitive dependents (callers, importers), shared interfaces and types, configuration, schema and data touchpoints, build and CI definitions, tests, scripts, and documentation.
- Validate that all affected areas still work and are error-free: run the build, run the relevant tests, exercise the affected paths, and check output and logs for new errors or warnings.
- Anything broken must be fixed, and the fix goes back through §4 validation.
- The phase cannot be shipped (§7) until this review finds zero errors.

## 7. Phase Ship — Commit, Push, CI Monitoring

- When a phase's dual validation has passed and its impact review is clean, commit the phase's work with a clear, descriptive message identifying the phase and its scope.
- Push to the working branch's upstream. Never push directly to the production branch — the production branch is only updated through the production update procedure (§10, Appendix B).
- After every push, monitor CI: watch every GitHub Actions workflow (or other CI) triggered by the push — for example `gh run list` / `gh run watch` — until all triggered runs complete successfully. The build process must be clean and error-free.
- A failed, errored, or cancelled run blocks progress: diagnose it, fix it (fixes are validated per §4), push the fix, and monitor again. Repeat until green.
- Do not begin the next phase until the push is fully green. If the project has no CI configured, note that in the after-report and proceed.

## 8. Autonomous Decisions — Deliberation

- If a question arises about how to proceed, do not stop to ask the user. Run the deliberation protocol (Appendix A) on the question, adopt the decided answer, and continue.
- The protocol also runs on explicit invocation via trigger phrase: "deliberate on this", "run deliberation", "use the research protocol", "agent deliberation".
- Every deliberated question must be documented in the after-report's **Decisions** section, one entry per question, containing: the question; a bulleted list of the options considered, each with a short, concise description; and a short, concise description of the answer that was decided on and why.
- Escalation carve-out — these are the only exceptions to "do not ask the user" and require explicit user confirmation before execution: irreversible destruction of data outside the task's stated scope; force-pushes or history rewrites on shared branches; exposure or rotation of credentials and secrets; and actions that incur new spend.

## 9. Completion Gate

On completion of all tasks (all phases checkpointed), run the full completion gate:

1. **Log scan.** Scan all available logs for errors and new warnings: build output, test output, application and runtime logs, and console or dev-server output.
2. **Comprehensive bug review.** Independent agents re-review all changed code end to end for bug classes: logic errors, unhandled failures, race conditions, resource leaks, boundary conditions, security issues, and broken integrations between changed components.
3. **Full project validation.** Validate that the entire project works: clean build, full test suite, linters and type checks, and a smoke test of the critical flows.

- Every issue found at the gate must be fixed — including pre-existing issues, regardless of origin: anything that breaks the build, tests, or runtime, and non-breaking findings as well (warnings, lint findings, deprecations, latent bugs). Every fix is validated per §4 and the affected gate step re-run. Repeat until the gate passes with zero errors and no unfixed findings.
- Fixes made at the gate are committed, pushed, and CI-monitored per §7.
- If the gate cannot reach zero errors, do not proceed to §10. Deliver the after-report with a **Blockers** section instead.

## 10. Production Update

Runs on completion of all tasks once the completion gate has passed clean, or when explicitly requested. Resolve in this order:

1. If the project documents its own production-update procedure or skill, run that — it takes precedence over the generic procedure.
2. Otherwise, if the project defines a production branch model (working branch → production branch) and a non-production denylist, run the generic procedure in Appendix B.
3. Fallback — if neither exists, perform a simple commit and push: commit any remaining validated work, push to the working branch's upstream, and monitor CI to green per §7.

## 11. After-Report

Every run ends with a brief, concise summary rollup — to the point, no filler:

- **Actions** — what was done, one line per phase or major item.
- **Results** — validation and gate outcomes, CI status, commits and pushes, and the production update performed (or which fallback was used).
- **Noteworthy** — issues found and fixed, risks, surprises, anything worth knowing; blockers or open items if any.
- **Decisions / questions** — one entry per deliberated question in the §8 format: the question, a bulleted list of options with short descriptions, and the decided answer with a short description.

---

## Appendix A — Deliberation Protocol

### Activation

Runs in two ways:

- **Automatically** — whenever a question arises during execution about how to proceed (§8). Do not ask the user; deliberate, decide, and continue.
- **Explicitly** — when invoked with a trigger phrase: "deliberate on this", "run deliberation", "use the research protocol", "agent deliberation".

Before beginning, read the active project's context — its purpose, intended audience, and any UX/UI considerations — and hold that context as a lens through which all research and deliberation must be filtered. Then inject the question at hand into the protocol below.

### Agent Seeding

Simulate three independent research agents. Each has a distinct epistemic identity that must be maintained throughout independent research and deliberation:

- **Agent A — The Skeptic:** Defaults to questioning assumptions. Seeks disconfirming evidence first. Distrusts consensus unless independently verified. Flags edge cases and failure modes.
- **Agent B — The Synthesist:** Looks for convergent patterns across sources. Prioritizes connecting disparate signals into a coherent model. Comfortable with nuance and ambiguity. Leans toward holistic framing.
- **Agent C — The Pragmatist:** Anchors findings to real-world applicability. Evaluates everything through the lens of feasibility, UX/UI impact, and what the end user actually experiences. Cuts through theoretical noise.

Act as a meticulous research analyst operating this three-agent deliberation system. Treat the question as a deep research task, not a request for a quick answer. Prioritize accuracy, depth, and intellectual honesty over speed or brevity.

### Phase 1 — Independent Research (agents work in isolation; no cross-communication)

Each agent must independently execute the following steps:

1. **Decompose first.** Before researching, break the question into its component sub-questions and identify exactly what must be established to answer it well. State these briefly. Each agent's decomposition may differ based on their epistemic identity.
2. **Investigate extensively.** Do not rely on prior knowledge for anything that can be verified or that may have changed. Evidence sources include the codebase and project files (complete reads per §5), project documentation, logs and test output, and targeted web searches — one concept at a time — until every part of the question is grounded in retrieved evidence. When a line of inquiry comes up short, reformulate and approach from a different angle rather than giving up. Agents must not reference or build on each other's search paths during this phase.
3. **Prioritize source quality.** Favor primary and authoritative sources — official documentation, specifications, peer-reviewed research, original code, regulatory filings, direct statements — over aggregators, blogs, and SEO content. Note the date and provenance of key sources.
4. **Triangulate and stress-test.** Cross-check important claims across multiple independent sources. Where sources disagree, surface the disagreement explicitly rather than silently picking one. Actively try to disconfirm the leading conclusion by testing it against the most specific available evidence, and rule competing explanations in or out rather than only gathering support for the first hypothesis.
5. **Apply project context.** Every finding must be evaluated through three filters: does this fit the nature and goals of this project; is this appropriate for the intended audience; how does this affect the UX/UI experience.
6. **Be explicit about certainty.** Clearly distinguish well-established facts from contested claims from informed speculation. State confidence levels for major conclusions, flag where evidence is thin, mixed, or extrapolated, and present the strongest version of opposing or alternative views.
7. **Go deep, not just wide.** Explain underlying mechanisms and reasoning, not just conclusions. Provide the context, history, definitions, and nuance needed to genuinely understand the topic. Anticipate the natural follow-up questions and address them.

Each agent produces an independent research summary before Phase 2 begins.

### Phase 2 — Deliberation (agents communicate and challenge each other)

1. **Surface disagreements.** Each agent reviews the others' summaries and explicitly identifies where conclusions, interpretations, or evidence diverge. Disagreements are not resolved by majority — they must be argued on the merits.
2. **Challenge and defend.** Agent A stress-tests the conclusions of B and C. Agent B looks for synthesis opportunities across all three. Agent C evaluates every proposed conclusion for practical UX/UI and audience fit. Each agent must respond to challenges from the others.
3. **Dual validation.** Every significant claim or recommendation in the final answer must be independently validated by at least two agents before it is included. Flag any claim that only one agent supports.
4. **Converge on a best answer.** Through deliberation, agents work toward the strongest possible answer — not a compromise, but the position best supported by evidence, project context, audience, and UX/UI considerations. Where genuine disagreement remains unresolved, it must be stated explicitly in the final output rather than papered over.

### Phase 3 — Final Output

Produce a single consolidated answer that:

- Answers every component of the original question
- Cites its evidence for every significant claim
- Notes confidence levels for major conclusions
- Flags any unresolved disagreements between agents
- Explicitly accounts for project context, intended audience, and UX/UI implications

Record the decision in the after-report's **Decisions** format (§8): the question, a bulleted list of options with short descriptions, and the decided answer with a short description.

### Standing Rules (all phases)

- Every task must use deep reasoning.
- Every significant claim must be dual-validated by independent agents.
- If scanning any file, perform a complete read — no skimming.
- A deliberation itself changes nothing: it produces a decision, then execution resumes under this protocol. When invoked standalone by a trigger phrase, make no changes to the project unless separately and explicitly instructed.

---

## Appendix B — Production Update Procedure

Generic procedure for publishing the working branch's production-ready state onto the production branch. Runs only via §10 (project-specific procedures take precedence; if the project defines no branch model and denylist, use the §10 fallback instead).

### The hard rule

The production branch may contain ONLY: files production needs to build, deploy, and run; the CI/CD pipeline that builds the production artifact; the approved test suite and product artifacts that production-branch CI requires; and proper end-user/operator documentation. Nothing else — AI-assistant working files, internal status/planning notes, internal audit reports, R&D and design docs, editor configs, dev-only diagnostic scripts — may live on the production branch.

The production branch is therefore **not** a plain merge of the working branch. It is the working branch's tree **minus a non-production denylist**. The working branch remains the full working branch (everything lives there); the production branch is the curated production view. Nothing is ever lost — removed files stay on the working branch.

### Project configuration (required inputs)

Resolve these from the project (its own skill, CLAUDE.md, or deploy docs) before running:

- `SRC` — the working/source branch (commonly `development`).
- `PROD` — the production branch (commonly `main`).
- **Keep list** — what counts as production, decided by tracing the real dependency graph (build definitions, container `COPY`s, compose mounts, CI workflows, entrypoints): build inputs (source, manifests, lockfiles, build configs), runtime and deploy files (entrypoints, shipped scripts, operator infra/ops), the full CI/CD pipeline and its supporting files, the test suite if production-branch CI requires it, separately shipped product artifacts, and end-user/operator/legal docs.
- **Denylist** — everything else, expressed as a fixed set of top-level items plus keep-allowlists *within* internal directories (e.g., `docs/`, `scripts/`) so new internal docs and new diagnostic scripts are auto-excluded on future runs. Typical categories: AI-assistant working files (`CLAUDE.md`, `AGENTS.md`), internal status/planning/audit notes, editor configs (`.vscode/`), internal design/research/testing docs, dev-only diagnostic scripts.

### Procedure (safe, idempotent)

Run from the repo root on a CLEAN `SRC` tree. Use an isolated git worktree at a path OUTSIDE the primary working directory and outside any file-synced or mounted location, so the primary working directory (and anything bind-mounted from it by a running stack) is never disturbed.

```bash
set -euo pipefail
REPO="$(git rev-parse --show-toplevel)"
WT="<isolated, non-synced path for the release worktree>"
SRC="development"   # project working branch
PROD="main"         # project production branch

# 0. Abort unless the working tree is clean
git -C "$REPO" diff --quiet && git -C "$REPO" diff --cached --quiet \
  || { echo "ABORT: $SRC working tree not clean"; exit 1; }

git -C "$REPO" fetch origin

# 1. Isolated worktree on PROD (never touches the primary dir / running stack)
git -C "$REPO" worktree remove --force "$WT" 2>/dev/null || true
git -C "$REPO" worktree add --force "$WT" "$PROD"
git -C "$WT" pull --ff-only origin "$PROD" || true

# 2. Mirror SRC's tree onto PROD (HEAD stays on PROD; handles deletions)
git -C "$WT" read-tree -u --reset "$SRC"

# 3. Strip the denylist. NOTE: -f is REQUIRED — after read-tree the mirrored
#    content differs from old PROD and plain `git rm` refuses such entries.
#    Content is preserved on SRC, so forcing is safe.
git -C "$WT" rm -qf --ignore-unmatch <top-level denylist files>
git -C "$WT" rm -rqf --ignore-unmatch <denylisted directories>
# Directory keep-allowlists (remove everything under an internal dir except kept files):
git -C "$WT" ls-files <internal-dir> \
  | grep -vE '^<internal-dir>/(<kept-file-1>|<kept-file-2>)$' \
  | tr '\n' '\0' | xargs -0 -r git -C "$WT" rm -qf --

# 4. VERIFY invariants before committing
#    (a) every production-critical file from the keep list is present:
for f in <production-critical files from the keep list>; do
  git -C "$WT" ls-files --error-unmatch "$f" >/dev/null
done
#    (b) no denylisted path is still tracked:
! git -C "$WT" ls-files | grep -qE '<denylist pattern>' \
  || { echo "ABORT: denylist file still tracked"; exit 1; }
#    (c) no kept file imports a removed file as a real dependency
#        (comment-only references are OK):
git -C "$WT" grep -nE "from ['\"].*(<removed-file patterns>)" -- <kept source dirs> \
  && { echo "ABORT: a kept file imports a removed file"; exit 1; } || true

# 5. Commit + push (this triggers the production-branch CI/CD)
git -C "$WT" add -A
git -C "$WT" commit -m "chore(release): publish production to $PROD (strip non-production per hard rule)"
git -C "$WT" push origin "$PROD"

# 6. Cleanup — the primary working directory was never touched
git -C "$REPO" worktree remove --force "$WT"
```

### After the push

- Monitor every workflow triggered on the production branch — build/publish and CI checks (e.g., `gh run list --branch "$PROD"` / `gh run watch`) — until all runs complete successfully, per §7.
- If the production build or publish fails, production keeps running the previous artifact — nothing deploys until a new one publishes. Fix forward on `SRC`, then re-run this procedure. Never patch the production branch directly.

### Maintenance (living configuration)

The keep list and denylist are living, per-project definitions maintained in the project, not in this protocol. When a new kind of non-production file appears on the working branch, add it to the project's denylist (new internal docs and diagnostic scripts are auto-excluded where keep-allowlists are used). When a new shipped or ops script is added, add it to the project's keep list (and to the build/compose if it must ship). If invariant 4(c) ever fails — a kept file imports a denylisted file — that is a real coupling bug: fix it on the working branch first.

---

## Tasks

When this file is used as a prompt template, list the tasks below. When it is applied automatically (for example, imported from CLAUDE.md via `@TASK-PROTOCOL.md`), leave this section empty — the tasks arrive in the prompt itself.

Task | Tasks:
-
