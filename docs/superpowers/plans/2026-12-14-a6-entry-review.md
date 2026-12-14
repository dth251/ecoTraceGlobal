# A6 Entry Review Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show the review status next to each supported entry field and let users move directly to fields that need attention.

**Architecture:** `DocumentEntryPage` passes existing `/entry` review metadata to `EntryForm` for unconfirmed AI drafts. A small presentation helper attaches review names and descriptions to the four document form variants. Save and validation keep using the existing entry flow.

**Tech Stack:** React, TypeScript, i18next, Vitest, Playwright.

**Spec:** [D5, D4 and A6 design](../specs/2026-12-14-d4-d5-a6-design.md).

## Global Constraints

- Use the form field names, statuses and reason codes documented in `docs/a6-hop-dong-tu-duyet.md`. Preserve the request body and existing warning acknowledgment flow.
- Provide Vietnamese and English text. Status must be readable without color.
- Run commands below from `frontend`.

## Review Focus

- An old AI draft without `fieldStatus` still shows yellow fields.
- Confirmed documents and manual entries do not acquire yellow labels from missing metadata.
- Editing a green field invalidates its original label without changing other fields.
- Document navigation resets edited markers and focus progression.
- Unknown or missing review data is treated as yellow with a readable generic description.

### Task 1: Connect the review contract and keyboard navigation

**Files:** Modify `frontend/src/pages/documents/DocumentEntryPage.tsx`, `frontend/src/pages/documents/entry/EntryForm.tsx`, `frontend/src/pages/documents/entry/forms/{ElectricityBillForm,FuelInvoiceForm,MaterialInvoiceForm,BillOfLadingForm}.tsx` and `frontend/src/i18n/{vi,en}.json`. Create `frontend/src/pages/documents/entry/EntryFieldReview.tsx` and `frontend/src/test/entry-field-review.test.tsx`. Extend `frontend/e2e/upload-entry.spec.ts` with a fixture-backed review case.

**Interfaces:** Add `showFieldReview?: boolean` and `fieldStatus?: Record<string, EntryFieldStatus>` to `EntryFormProps`. Let each subform use `reviewFor?: (fieldName: string) => EntryFieldReviewProps | undefined`, where `EntryFieldReviewProps` supplies `inputId`, `status: 'approved' | 'review' | 'edited'` and `reasons: string[]`. A common wrapper renders the label and reason text. Use existing field components with the matching `id`, `aria-describedby` and a review marker on the focusable control.

- [ ] Turn the three `/entry` samples in the contract into targeted tests. Assert the mixed electricity draft shows e.g. `totalKwh` green and missing `startDate` yellow. Assert unscored and unknown data show yellow, a confirmed or manual entry has no statuses, and editing `totalKwh` shows “Đã chỉnh sửa” while the other green fields keep their labels. Verify keyboard activation advances focus in rendered form order, skips disabled fields and resets on document change. Check that Save sends the same values and acknowledgment arguments as before.
- [ ] Run `npm test -- src/test/entry-field-review.test.tsx`. Confirm the missing labels and navigation cause failures.
- [ ] Pass review props from `DocumentEntryPage` using its existing unconfirmed AI draft condition. Preserve document-keyed form reset behavior. Track changes against the original green values from the `onChange` snapshots. Compare equivalent empty values consistently so editing a different field does not invalidate a green label. Keep an edited marker once a scored value has changed, until a new draft or document is loaded.
- [ ] Add `EntryFieldReview` and wire the four existing subforms. Default absent or unknown field status to review only when `showFieldReview` is true. Localize known reasons and fall back to a generic explanation. Add the next-review button to `EntryForm`; use the DOM order of enabled review controls, focus after the last control visited, wrap at the end and hide the button if no eligible controls remain.
- [ ] Re-run the targeted suite and run `npm run lint` and `npm run build`. Run `npm run e2e -- e2e/upload-entry.spec.ts` with the configured E2E stack and check a mixed draft on desktop and mobile. Commit the A6 files separately from the Optimizer work.
