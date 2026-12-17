import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { emissionsApi } from "@/api/emissions";
import { Scope2PreviewPanel } from "@/pages/documents/Scope2PreviewPanel";
import i18n from "@/i18n";

vi.mock("@/scope2/reader", () => ({
  localReader: async () => ({
    close: vi.fn(),
    read: async () => ({
      draft: { startDate: "2026-07-01", endDate: "2026-07-31", quantity: "1.25", unit: "MWh" },
      pages: [{ method: "XML", canvas: document.createElement("canvas") }],
      positions: {}, locations: [],
    }),
  }),
}));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("requires all four approved values and a separate calculation click before sending", async () => {
  await i18n.changeLanguage("vi");
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({ drawImage: vi.fn() } as unknown as CanvasRenderingContext2D);
  const preview = vi.spyOn(emissionsApi, "previewScope2").mockRejectedValue(new Error("end"));
  render(<Scope2PreviewPanel period={{ id: "period", facilityId: "site", name: "Q3", status: "OPEN",
    startDate: "2026-07-01", endDate: "2026-09-30" }} />);
  fireEvent.click(screen.getByText(/Mở hóa đơn tại máy/));
  const input = await screen.findByLabelText(/Mở hóa đơn XML/, {}, { timeout: 4000 });
  fireEvent.change(input, { target: { files: [new File(["PRIVATE"], "sensitive.xml")] } });
  const approve = await screen.findByText("Điền vào biểu mẫu Scope 2");
  const consent = screen.getByLabelText(/Tôi đã kiểm tra/);
  expect(approve).toBeDisabled();
  fireEvent.click(consent);
  fireEvent.click(screen.getByLabelText("Chia sẻ Đơn vị"));
  expect(consent).not.toBeChecked();
  fireEvent.click(consent);
  expect(approve).toBeDisabled();
  fireEvent.click(screen.getByLabelText("Chia sẻ Đơn vị"));
  fireEvent.click(consent);
  fireEvent.click(approve);
  expect(preview).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: i18n.t("scope2Preview.submit") }));
  await waitFor(() => expect(preview).toHaveBeenCalledWith("period", {
    startDate: "2026-07-01", endDate: "2026-07-31", quantity: 1.25, unit: "MWh",
  }));
});
