import { cleanup, fireEvent, render, within } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { EntryForm } from "@/pages/documents/entry/EntryForm";
import i18n from "@/i18n";
import type { EntryFieldStatus } from "@/types/domain";

afterEach(cleanup);

const initialData = { supplierName: "Test", endDate: "2026-11-30", totalKwh: 100 };
const approved = (pError: number): EntryFieldStatus => ({ status: "AUTO_APPROVED", pError, reasons: [], aiFields: [] });
const fieldStatus = { totalKwh: approved(0.0072), supplierName: approved(0.0016), endDate: approved(0.0092) };

it("labels a mixed draft, moves focus in form order, and marks an edited AI value", async () => {
  await i18n.changeLanguage("en");
  const onSave = vi.fn();
  const view = render(<EntryForm docType="ELECTRICITY_BILL" showFieldReview initialData={initialData}
    fieldStatus={fieldStatus} onSave={onSave} />);
  const panel = within(view.container);
  expect(panel.getAllByText("AI approved")).toHaveLength(3);
  const next = panel.getByRole("button", { name: "Next field to review" });
  const yellow = Array.from(view.container.querySelectorAll<HTMLInputElement>('[data-entry-review="review"] input'));
  expect(yellow).toHaveLength(2);
  fireEvent.click(next);
  expect(yellow[0]).toHaveFocus();
  fireEvent.click(next);
  expect(yellow[1]).toHaveFocus();
  const number = view.container.querySelector<HTMLInputElement>('input[inputmode="decimal"]')!;
  fireEvent.change(number, { target: { value: "101" } });
  expect(number).toHaveAccessibleDescription("Edited");
  expect(panel.getAllByText("AI approved")).toHaveLength(2);
  fireEvent.click(panel.getByRole("button", { name: "Save" }));
  expect(onSave).toHaveBeenCalledWith(expect.objectContaining({ totalKwh: 101, supplierName: "Test" }), false);
});

it("distinguishes a legacy draft from an entry without review and shows a localized reason", async () => {
  await i18n.changeLanguage("vi");
  const view = render(<EntryForm docType="ELECTRICITY_BILL" initialData={initialData} onSave={vi.fn()} showFieldReview />);
  expect(view.getAllByText("Cần kiểm tra")).toHaveLength(5);
  view.rerender(<EntryForm docType="ELECTRICITY_BILL" initialData={initialData} onSave={vi.fn()} showFieldReview
    fieldStatus={{ ...fieldStatus, totalKwh: { status: "NEEDS_REVIEW", pError: 0.9498, reasons: ["ambiguous_number"], aiFields: [] } }} />);
  expect(view.getByText("Dấu phân cách số có thể đọc theo nhiều cách")).toBeVisible();
  view.rerender(<EntryForm docType="ELECTRICITY_BILL" initialData={initialData} onSave={vi.fn()} />);
  expect(view.queryByText("Cần kiểm tra")).not.toBeInTheDocument();
});
