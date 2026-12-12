// Hạng mục hoạt động khớp enum ActivityCategory của backend, kèm loại con có hệ số phát thải
export const ACTIVITY_CATEGORIES: Record<string, { units: string[]; subTypes: string[] }> = {
  ELECTRICITY: { units: ["kWh", "MWh"], subTypes: ["GRID"] },
  PURCHASED_STEAM: { units: ["kg", "t"], subTypes: ["OIL_BOILER"] },
  STATIONARY_FUEL: { units: ["litre", "kg", "m3"], subTypes: ["DIESEL", "PETROL", "LPG", "NATGAS", "COAL"] },
  MOBILE_FUEL: { units: ["litre"], subTypes: ["DIESEL", "PETROL"] },
  PURCHASED_MATERIAL: { units: ["kg", "t"], subTypes: ["STEEL", "STEEL_EAF", "ALUMINIUM", "ALUMINIUM_RECYCLED", "PLASTIC", "PAPER", "COTTON", "COTTON_FIBRE", "COTTON_YARN", "POLYESTER", "POLYESTER_RECYCLED", "WOOD_SAWN", "PLYWOOD", "MDF", "GENERIC"] },
  UPSTREAM_TRANSPORT: { units: ["tkm"], subTypes: ["ROAD", "SEA", "RAIL", "AIR"] },
  DOWNSTREAM_TRANSPORT: { units: ["tkm"], subTypes: ["SEA", "ROAD", "RAIL", "AIR"] },
};

export const UNITS_BY_CATEGORY: Record<string, string[]> = Object.fromEntries(
  Object.entries(ACTIVITY_CATEGORIES).map(([k, v]) => [k, v.units]),
);

export const PRODUCT_UNITS = ["t", "kg", "pcs", "m2", "m3"] as const;

const LABELS: Record<string, { vi: string; en: string }> = {
  t: { vi: "tấn", en: "tonne" },
  kg: { vi: "kg", en: "kg" },
  pcs: { vi: "chiếc", en: "piece" },
  m2: { vi: "m²", en: "m²" },
  m3: { vi: "m³", en: "m³" },
  litre: { vi: "lít", en: "litre" },
  kWh: { vi: "kWh", en: "kWh" },
  MWh: { vi: "MWh", en: "MWh" },
  tkm: { vi: "tấn·km", en: "tonne·km" },
};

export function unitLabel(unit: string, lang = "vi"): string {
  const entry = LABELS[unit];
  if (!entry) return unit;
  return lang.startsWith("en") ? entry.en : entry.vi;
}
