import { useEffect, useRef, useState, type PointerEvent } from "react";
import { fields, privacyGroup, shareText, validated, type Bill, type Box, type Category, type Field } from "./invoice";
import { localReader, type Reading } from "./reader";
import { PDFDocument } from "pdf-lib";

const labels = { startDate: "Từ ngày", endDate: "Đến ngày", quantity: "Điện năng tiêu thụ", unit: "Đơn vị" };
const groups: Record<Category, string> = { identity: "Doanh nghiệp", tax: "Mã số thuế", amount: "Số tiền", other: "Thông tin khác" };
const button = "rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-800 hover:bg-slate-50 disabled:opacity-50";
const primary = "rounded-lg bg-emerald-800 px-4 py-2 font-bold text-white disabled:opacity-50";
const input = "mt-1 block w-full rounded-lg border border-slate-300 bg-white p-2 text-sm";

type Format = "xml" | "json" | "pdf" | "png";

// Rebuild an image of the approved projection, never draw the source canvas.
async function exportBlob(text: string, ext: Format) {
  if (ext === "xml" || ext === "json") return new Blob([text], { type: "application/" + ext });
  const image = document.createElement("canvas");
  image.width = 1100;
  image.height = 500;
  const ctx = image.getContext("2d")!;
  ctx.fillStyle = "white";
  ctx.fillRect(0, 0, image.width, image.height);
  ctx.fillStyle = "#105948";
  ctx.font = "bold 38px sans-serif";
  ctx.fillText("EcoTrace  /  Scope 2", 60, 75);
  ctx.font = "32px monospace";
  text.split("\n").forEach((line, i) => ctx.fillText(line, 60, 155 + i * 52));
  const png = await new Promise<Blob>((resolve, reject) => image.toBlob(b => b ? resolve(b) : reject()));
  if (ext === "png") return png;
  const doc = await PDFDocument.create({ updateMetadata: false });
  const photo = await doc.embedPng(await png.arrayBuffer());
  doc.addPage([550, 250]).drawImage(photo, { width: 550, height: 250 });
  return new Blob([new Uint8Array(await doc.save())], { type: "application/pdf" });
}

function save(data: Blob, ext: Format) {
  const url = URL.createObjectURL(data);
  const link = document.createElement("a");
  link.href = url;
  link.download = "ecotrace-approved." + ext;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
}

function Review({ reading, cancel, approve }: {
  reading: Reading; cancel: () => void; approve?: (bill: Bill) => void;
}) {
  const [draft, setDraft] = useState(reading.draft);
  const [page, setPage] = useState(0);
  const [visible, setVisible] = useState<Category[]>([]);
  const [extra, setExtra] = useState<(Box & { page: number })[]>([]);
  const [removed, setRemoved] = useState<number[]>([]);
  const [selected, setSelected] = useState<Field[]>([...fields]);
  const [format, setFormat] = useState<Format>("json");
  const [output, setOutput] = useState<Blob>();
  const [failed, setFailed] = useState(false);
  const [confirmed, setConfirmed] = useState(false);
  const [focus, setFocus] = useState<number>();
  const [drag, setDrag] = useState<Box>();
  const canvas = useRef<HTMLCanvasElement>(null);
  const origin = useRef<{ x: number; y: number }>();
  const current = reading.pages[page];
  const bill = validated(draft);
  const preview = bill && selected.length ? shareText(bill, selected, format === "xml" ? "xml" : "json") : "";
  useEffect(() => {
    let active = true;
    setOutput(undefined);
    setFailed(false);
    if (preview) void exportBlob(preview, format).then(blob => {
      if (active) setOutput(blob);
    }, () => { if (active) setFailed(true); });
    return () => { active = false; };
  }, [preview, format]);
  const masks = reading.locations.flatMap(({ line, page: p }, index) => {
    const group = privacyGroup(line.text);
    return group && p === page && !visible.includes(group) && !removed.includes(index)
      ? [{ index, group, box: line.box }] : [];
  });

  useEffect(() => {
    const ctx = canvas.current!.getContext("2d")!;
    ctx.drawImage(current.canvas, 0, 0);
    ctx.fillStyle = "#10242b";
    for (const { box } of masks) ctx.fillRect(0, box.y - 4, current.canvas.width, box.h * 1.2 + 8);
    for (const b of extra) if (b.page === page) ctx.fillRect(b.x, b.y, b.w, b.h);
    if (drag) ctx.fillRect(drag.x, drag.y, drag.w, drag.h);
    const location = focus == null ? undefined : reading.locations[focus];
    if (location?.page === page) {
      const b = location.line.box;
      ctx.strokeStyle = "#008765";
      ctx.lineWidth = 4;
      ctx.strokeRect(b.x - 5, b.y - 5, b.w + 10, b.h + 10);
    }
  }, [current, masks, extra, page, drag, focus, reading]);

  function point(event: PointerEvent<HTMLCanvasElement>) {
    const rect = event.currentTarget.getBoundingClientRect();
    return { x: (event.clientX - rect.left) * current.canvas.width / rect.width,
      y: (event.clientY - rect.top) * current.canvas.height / rect.height };
  }
  function rectangle(event: PointerEvent<HTMLCanvasElement>) {
    const start = origin.current!;
    const end = point(event);
    return { x: Math.min(start.x, end.x), y: Math.min(start.y, end.y),
      w: Math.abs(end.x - start.x), h: Math.abs(end.y - start.y) };
  }
  function edit(field: Field, value: string) {
    setConfirmed(false);
    setDraft({ ...draft, [field]: value });
  }
  function highlight(field: Field) {
    const i = reading.positions[field];
    setFocus(i);
    if (i != null) setPage(reading.locations[i].page);
  }

  return <div className="grid gap-5 lg:grid-cols-[1.2fr_1fr]">
    <div className="min-w-0">
      <div className="mb-2 flex flex-wrap items-center gap-2">
        <strong>{current.method} · Trang {page + 1}/{reading.pages.length}</strong>
        {reading.pages.length > 1 && <>
          <button className={button} disabled={!page} onClick={() => setPage(page - 1)}>Trước</button>
          <button className={button} disabled={page + 1 === reading.pages.length} onClick={() => setPage(page + 1)}>Sau</button>
        </>}
      </div>
      <p className="text-sm">Chọn nhóm cần che trên màn hình. Kéo trên ảnh để che thêm. Tự nhận diện có thể bỏ sót thông tin.</p>
      <div className="my-3 flex flex-wrap gap-x-4 gap-y-2 text-sm">
        {(Object.keys(groups) as Category[]).map(key => <label key={key}>
          <input type="checkbox" checked={!visible.includes(key)} onChange={e => {
            setVisible(e.target.checked ? visible.filter(v => v !== key) : [...visible, key]);
            setRemoved([]);
          }} /> {groups[key]}
        </label>)}
      </div>
      <div className="max-h-[62vh] overflow-auto rounded-xl border bg-slate-100 p-1">
        <canvas aria-label="Chứng từ tại máy" ref={canvas} width={current.canvas.width} height={current.canvas.height}
          className="w-full cursor-crosshair touch-none" onPointerDown={e => {
            e.currentTarget.setPointerCapture(e.pointerId);
            origin.current = point(e);
          }} onPointerMove={e => { if (origin.current) setDrag(rectangle(e)); }}
          onPointerCancel={() => { origin.current = undefined; setDrag(undefined); }}
          onPointerUp={e => {
            if (!origin.current) return;
            const b = rectangle(e);
            if (b.w > 2 && b.h > 2) setExtra([...extra, { ...b, page }]);
            origin.current = undefined;
            setDrag(undefined);
          }} />
      </div>
      <div className="mt-2 flex flex-wrap gap-2">
        <button className={button} disabled={!extra.length} onClick={() => setExtra(extra.slice(0, -1))}>Hoàn tác vùng vẽ ({extra.length})</button>
        <button className={button} onClick={() => { setExtra([]); setRemoved([]); setVisible([]); }}>Che mặc định</button>
      </div>
      <details className="mt-2 text-sm"><summary>Chỉnh {masks.length} vùng tự nhận diện</summary>
        {masks.map(m => <button key={m.index} className={button} onClick={() => setRemoved([...removed, m.index])}>
          Bỏ che dòng {m.index + 1} · {groups[m.group]}
        </button>)}
      </details>
    </div>
    <div className="min-w-0 space-y-3">
      <h3 className="font-bold">Đối chiếu và chọn trường chia sẻ</h3>
      <p className="text-sm">Chọn ô để tìm vị trí trên chứng từ. Kiểm tra dấu thập phân và điện năng tiêu thụ, tránh dùng chỉ số công tơ.</p>
      <div className="grid grid-cols-2 gap-3">
        {fields.map(field => {
          const i = reading.positions[field];
          const p = i == null ? undefined : reading.locations[i].page;
          return <div key={field}>
            <label className="text-sm font-semibold">
              <input type="checkbox" aria-label={"Chia sẻ " + labels[field]} checked={selected.includes(field)} onChange={e => {
                setConfirmed(false);
                setSelected(e.target.checked ? [...selected, field] : selected.filter(k => field !== k));
              }} /> {labels[field]}
            </label>
            {field === "unit" ? <select aria-label={labels[field]} className={input} value={draft.unit}
              onFocus={() => highlight(field)} onChange={e => edit(field, e.target.value)}>
              <option value="">Chọn đơn vị</option><option>kWh</option><option>MWh</option>
            </select> : <input aria-label={labels[field]} className={input} value={draft[field]}
              type={field === "quantity" ? "text" : "date"} onFocus={() => highlight(field)}
              onChange={e => edit(field, e.target.value)} />}
            <span className="text-xs text-amber-800">{draft[field] !== reading.draft[field] ? "Đã sửa" :
              p == null ? "Thiếu hoặc chưa rõ" : !draft[field] ? "Hai lần OCR khác nhau, cần nhập tay" :
              reading.pages[p].method + " · tr. " + (p + 1) + " · cần duyệt"}</span>
          </div>;
        })}
      </div>
      <div className="rounded-xl bg-slate-50 p-3">
        <div className="flex items-center justify-between gap-2"><strong>Xem trước bản xuất</strong>
          <select aria-label="Định dạng" value={format} onChange={e => {
            setFormat(e.target.value as Format); setConfirmed(false);
          }}><option value="json">JSON</option><option value="xml">XML</option>
            <option value="png">PNG</option><option value="pdf">PDF</option></select>
        </div>
        <pre className="my-2 whitespace-pre-wrap break-all text-xs">{preview || "Kiểm tra kỳ, lượng điện dương, đơn vị và trường đã chọn."}</pre>
        {bill && selected.length === fields.length && <p className="mb-2 text-sm" data-testid="offline-result">
          Tính thử tại máy · {Number((bill.quantity * (bill.unit === "MWh" ? 1000 : 1) * 0.6592).toFixed(6))} kg CO₂e
          <br />Hệ số giả lập S2-SAMPLE v1 · 0,6592 kg CO₂e/kWh · docs/scope2-web.md
        </p>}
        <p className="text-xs">Bản xuất chỉ có các trường trên. Ảnh, mã QR, lớp chữ và tên tệp gốc luôn được loại bỏ. Chọn đủ bốn trường để tính trên web.</p>
      </div>
      <label className="block text-sm font-semibold">
        <input type="checkbox" disabled={!preview} checked={confirmed} onChange={e => setConfirmed(e.target.checked)} /> Tôi đã kiểm tra và duyệt bản xuất
      </label>
      <div className="flex flex-wrap gap-2">
        {approve && <button className={primary} disabled={!confirmed || !bill || selected.length !== fields.length}
          onClick={() => bill && approve(bill)}>Điền vào biểu mẫu Scope 2</button>}
        <button className={button} disabled={!confirmed || !output} onClick={() => output && save(output, format)}>Tải bản đã duyệt</button>
        {failed && <p role="alert">Không tạo được bản xuất. Hãy thử định dạng JSON.</p>}
        <button className={button} onClick={cancel}>Hủy và xóa bản xem</button>
      </div>
    </div>
  </div>;
}

export default function LocalReview({ approve }: { approve?: (bill: Bill) => void }) {
  const [reader, setReader] = useState<Awaited<ReturnType<typeof localReader>>>();
  const [reading, setReading] = useState<Reading>();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const request = useRef(0);
  useEffect(() => {
    let active = true;
    const ready = localReader();
    ready.then(value => {
      if (active) setReader(value);
    }).catch(() => setError("Không khởi động được bộ đọc. Kiểm tra tài nguyên OCR rồi mở lại."));
    return () => { active = false; void ready.then(r => r.close(), () => {}); };
  }, []);

  async function open(file: File) {
    const id = ++request.current;
    setBusy(true); setError("");
    try {
      const result = await reader!.read(file);
      if (id === request.current) setReading(result);
    } catch {
      if (id === request.current) setError("Không đọc được tệp này. Dùng XML, PDF không khóa (tối đa 5 trang) hoặc ảnh rõ, tối đa 15 MB.");
    } finally {
      if (id === request.current) setBusy(false);
    }
  }
  return <section className="space-y-3 rounded-xl border border-emerald-200 bg-white p-4 text-slate-800">
    <h2 className="text-lg font-bold">Đọc hóa đơn điện tại máy</h2>
    <p className="text-sm">Tệp gốc chỉ được đọc trong bộ nhớ của trình duyệt. Bạn có thể ngắt mạng sau khi bộ đọc sẵn sàng.</p>
    {error && <p role="alert" className="text-red-700">{error}</p>}
    {reading ? <Review reading={reading} cancel={() => setReading(undefined)} approve={approve} /> :
      busy ? <p role="status">Đang đọc tại máy…</p> : reader ?
        <label className="block font-semibold">Mở hóa đơn XML, PDF hoặc ảnh
          <input className={input} type="file" accept=".xml,.pdf,.jpeg,.jpg,.png,.webp" onChange={e => {
            const file = e.target.files?.[0]; e.target.value = ""; if (file) void open(file);
          }} />
        </label> : !error && <p role="status">Đang chuẩn bị bộ đọc tiếng Việt và tiếng Anh…</p>}
  </section>;
}
