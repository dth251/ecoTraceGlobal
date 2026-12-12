import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { emissionsApi } from "@/api/emissions";
import i18n from "@/i18n";
import { Scope2PreviewPanel } from "@/pages/documents/Scope2PreviewPanel";

const preview = vi.spyOn(emissionsApi, "previewScope2");
const period = { id: "period-1", facilityId: "site-1", status: "OPEN" as const,
  name: "Q3", startDate: "2026-07-01", endDate: "2026-09-30" };
const approved = { startDate: "2026-07-01", endDate: "2026-07-31", quantity: 1.125, unit: "MWh" };

function choose(values: object) {
  const content = JSON.stringify(values);
  const file = new File([content], "approved.json", { type: "application/json" });
  Object.defineProperty(file, "text", { value: async () => content });
  fireEvent.change(screen.getByLabelText(i18n.t("scope2Preview.approvedFile")), { target: { files: [file] } });
}

beforeEach(async () => {
  await i18n.changeLanguage("vi");
  preview.mockReset().mockRejectedValue(new Error("end of request"));
  render(<Scope2PreviewPanel period={period} />);
});
afterEach(cleanup);

it("loads approved data locally and submits the reviewed decimal quantity", async () => {
  choose(approved);
  await screen.findByDisplayValue("1,125");
  expect(preview).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: i18n.t("scope2Preview.submit") }));
  await waitFor(() => expect(preview).toHaveBeenCalledWith(period.id, approved));
});

it("rejects documents containing additional fields before any request", async () => {
  choose({ ...approved, taxCode: "synthetic-private" });
  expect(await screen.findByRole("alert")).toHaveTextContent(i18n.t("scope2Preview.invalidFile"));
  expect(preview).not.toHaveBeenCalled();
});
