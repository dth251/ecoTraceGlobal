# D5 and D4 Optimizer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Run either optimization mode in the existing simulator and show the MACC for the current feasible plan.

**Architecture:** Extend `BudgetSimulator` and preserve `useBudgetPlan` as the single source of request and result state. Render a separate chart component from the same `PlanResponse` as the summary. Use the existing planner API and `readPlanMacc` adapter.

**Tech Stack:** React, TypeScript, SVG, Vitest, Playwright, i18next.

**Spec:** [D5, D4 and A6 design](../specs/2026-12-14-d4-d5-a6-design.md).

## Global Constraints

- Preserve the current budget input, slider and equipment parameters in `MAX_REDUCTION`. Translate new labels and states in both locales.
- Use the current API and units. Width is tCO₂e/year, height is VND/tCO₂e. Negative costs extend below zero.
- Run commands below from `frontend` and commit each task by its named files.

## Review Focus

- An equipment-only period has no percentage baseline. Explain why target mode cannot run.
- Empty optional budget and the value zero produce different requests.
- A response from a prior mode never overwrites the current result.
- A valid plan can have a missing or out-of-range MACC without losing its summary.
- A zero-cost solution still appears in the table and has a discernible mark at zero.

### Task 1: D5 modes and results

**Files:** Modify `frontend/src/pages/optimizer/{BudgetSimulator.tsx,budgetInput.ts,useBudgetPlan.ts}`, `frontend/src/i18n/{vi,en}.json`, `frontend/src/test/{budget-input.test.ts,budget-simulator.test.tsx,budget-races.test.tsx}` and `frontend/e2e/optimizer-budget.spec.ts`.

**Interfaces:** `useBudgetPlan(periodId: string, request: PlanRequest | null)` returns only the current result. `parseReductionTarget(value: string): number | null` validates percentages for the request. The simulator passes the resulting `PlanResponse` to the existing result view.

- [ ] Add targeted cases: `parseReductionTarget('10,25') === 10.25`, `0`, `100.01` and excessive decimals return `null`; MIN_COST without a cap omits `budgetVnd`, whereas a cap of `0` sends `budgetVnd: 0`. Assert an equipment-only MIN_COST request is blocked with a visible reason. Assert an infeasible response leaves inputs editable and renders no prior totals. Resolve a previous-mode response after the new response and assert the current result remains.
- [ ] Run `npm test -- src/test/budget-input.test.ts src/test/budget-simulator.test.tsx src/test/budget-races.test.tsx`. Confirm failures are from the missing mode behavior.
- [ ] Add mode controls to `BudgetSimulator`, retain a separate draft per mode, and send `targetReductionPct` only in MIN_COST. Accept `0.01` through `100` with at most two decimals and comma or dot separators. Require a valid annual or projected baseline selection for MIN_COST. Show the optional cap without the budget slider. Keep the existing estimate and equipment inputs.
- [ ] In `useBudgetPlan`, normalize missing and null budget echoes while distinguishing zero. Match the explicit target echo in MIN_COST and retain existing request-key, cancellation and session guards. Use mode-specific result labels. Keep cost, reduction and payback for both feasible modes. Show the infeasible message and suggest changing the target or the cap when present, with no stale totals or chart.
- [ ] Re-run the targeted suite. Extend the existing Playwright flow with a target-mode success and an infeasible plan; run `npm run e2e -- e2e/optimizer-budget.spec.ts` with the configured E2E stack. Commit the D5 files.

### Task 2: D4 MACC in the result

**Files:** Create `frontend/src/pages/optimizer/PlanMaccChart.tsx` and `frontend/src/test/plan-macc-chart.test.tsx`. Modify `frontend/src/pages/optimizer/BudgetSimulator.tsx` and `frontend/src/i18n/{vi,en}.json`. Reuse `frontend/src/pages/optimizer/planMacc.ts` and the fixtures referenced by `docs/d4-kiem-thu.md`.

**Interfaces:** `PlanMaccChart({ plan }: { plan: PlanResponse })` renders using `readPlanMacc(plan)`. Mount it in the current result using the existing response.

- [ ] Add a chart test verifying three bars and a total of `23.13938` tonnes/year for the 100 million fixture. Assert unequal widths use each bar's cumulative interval and signed heights use the zero line. Check a zero-cost bar, out-of-range and missing MACC, and absence of bars for an infeasible response.
- [ ] Run `npm test -- src/test/plan-macc-chart.test.tsx` and verify the failure reports the missing component.
- [ ] Implement the chart with a responsive SVG and linear axes. Use `startTonnes` and `endTonnes` directly for geometry. Include zero in the vertical domain and show a zero-cost mark. Supply a localized accessible name, units and a mobile-readable table using the same rows. For `empty`, `unavailable`, `out-of-range` and `invalid`, show a localized explanation in place of the chart while preserving feasible plan totals. Leave the infeasible message to D5.
- [ ] Run `npm test -- src/test/plan-macc.test.ts src/test/plan-macc-chart.test.tsx src/test/budget-simulator.test.tsx`, `npm run lint` and `npm run build`. Verify the reference case and the table at desktop and mobile widths. Commit the D4 files.
