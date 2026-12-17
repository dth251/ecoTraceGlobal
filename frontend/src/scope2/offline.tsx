import { createRoot } from "react-dom/client";
import "@/styles/index.css";
import LocalReview from "./LocalReview";

createRoot(document.getElementById("root")!).render(<>
  <header className="mb-5 flex items-center justify-between gap-2">
    <h1 className="text-2xl font-extrabold text-emerald-900">EcoTrace</h1>
    <span className="rounded-full bg-emerald-100 px-3 py-1 text-sm font-semibold text-emerald-900">Scope 2 · Ngoại tuyến</span>
  </header>
  <LocalReview />
</>);
