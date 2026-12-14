/**
 * Type tiện dùng cho domain, rút từ schema.d.ts.
 * Khi `npm run gen:api` đã sinh schema.d.ts, có thể thay bằng:
 *   export type Facility = components["schemas"]["FacilityResponse"];
 */

export type Role = "VIEWER" | "EDITOR" | "OWNER" | "SYSTEM_ADMIN";

export type Industry = "TEXTILE" | "STEEL" | "FURNITURE" | "OTHER";
export type NormMetric = "ELECTRICITY_KWH_PER_T" | "MATERIAL_LOSS_PCT";
export interface IndustryProfile {
  industry: Industry | null;
  norms: { metric: NormMetric; value: number | string; unit: string; note: string | null }[];
}
export interface UpdateIndustryProfileRequest {
  industry: Industry;
  norms: { metric: NormMetric; value: number; note: string | null }[];
}
export interface EffectiveNorms {
  industry: Industry | null;
  norms: Partial<
    Record<
      NormMetric,
      {
        min: number;
        typical: number;
        max: number;
        unit: string;
        origin: "ORGANIZATION" | "INDUSTRY_DEFAULT";
        source: string;
        assumption: boolean;
      }
    >
  >;
  thresholds: Record<string, number>;
}

export interface User {
  emailVerifiedAt?: string | null;
  id: string;
  email: string;
  fullName: string;
  role: Role;
  organizationId: string;
  organizationName: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  user: User;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  organizationName: string;
  taxCode?: string;
  fullName: string;
  email: string;
  password: string;
}

export interface Organization {
  id: string;
  name: string;
  taxCode: string | null;
  country: string;
  plan: string;
}

export interface Facility {
  id: string;
  name: string;
  address: string | null;
  country: string;
  gridRegion: string | null;
}

export interface CreateFacilityRequest {
  name: string;
  address?: string;
  country?: string;
}

export type PeriodStatus = "OPEN" | "LOCKED";

export interface Period {
  id: string;
  facilityId: string;
  name: string;
  startDate: string; // YYYY-MM-DD
  endDate: string; // YYYY-MM-DD
  status: PeriodStatus;
}

export interface CreatePeriodRequest {
  facilityId: string;
  name: string;
  startDate: string;
  endDate: string;
}

export interface Product {
  id: string;
  name: string;
  hsCode: string | null;
  cnCode: string | null;
  unit: string;
}

export interface CreateProductRequest {
  name: string;
  hsCode?: string;
  cnCode?: string;
  unit?: string;
}

export type Scope = 1 | 2 | 3;

export type DocType = "ELECTRICITY_BILL" | "FUEL_INVOICE" | "MATERIAL_INVOICE" | "BILL_OF_LADING" | "OTHER";

export type DocumentStatus = "PENDING_ENTRY" | "ENTERED" | "REJECTED";

export interface DocumentItem {
  id: string;
  periodId: string;
  fileName: string;
  docType: DocType;
  status: DocumentStatus;
  activityCount: number;
  uploadedAt: string;
  enteredBy: string | null;
  rejectReason?: string | null;
  /** Có bản nháp AI bóc tách đang chờ người dùng xác nhận */
  aiDraft?: boolean;
}

export interface ValidationIssue {
  field: string;
  code: string;
  message: string;
  severity: "ERROR" | "WARNING";
}

/**
 * A6: trạng thái một trường form của bản nháp AI. Chỉ "AUTO_APPROVED" được tô xanh; "NEEDS_REVIEW" và
 * "NOT_SCORED" tô vàng. Trường không có trong `fieldStatus` cũng coi là cần xem.
 */
export interface EntryFieldStatus {
  status: "AUTO_APPROVED" | "NEEDS_REVIEW" | "NOT_SCORED";
  /** Xác suất AI đọc sai trường này (0..1), null nếu chưa chấm */
  pError: number | null;
  /** Mã lý do cần xem: missing_required, arithmetic, model_uncertain, not_scored... */
  reasons: string[];
  /** Các trường AI tạo nên trường form này (vd. totalKwh <- quantity, unit) */
  aiFields: string[];
}

export interface EntryAutoApprove {
  /** false: không có mô hình hoặc bản nháp cũ -> mọi trường cần xem */
  available: boolean;
  modelVersion: string | null;
  threshold: number | null;
  targetErrorRate: number | null;
}

export interface DocumentEntry {
  documentId: string;
  docType: DocType;
  fileName?: string;
  status?: DocumentStatus;
  aiDraft?: boolean;
  data: Record<string, unknown>;
  issues: ValidationIssue[];
  activities?: Activity[];
  /** A6: chỉ có khi đang là bản nháp AI chưa nhập; theo tên trường form */
  fieldStatus?: Record<string, EntryFieldStatus>;
  autoApprove?: EntryAutoApprove;
}

export type ImportTemplateType = "ELECTRICITY" | "FUEL" | "MATERIAL" | "TRANSPORT" | "PRODUCTION";

export interface ImportRowError {
  row: number;
  column: string;
  value: string | null;
  message: string;
}

export interface ImportBatch {
  id: string;
  periodId: string;
  templateType: ImportTemplateType;
  status: "PREVIEW" | "COMMITTED" | "CANCELLED";
  totalRows: number;
  validRows: number;
  errorRows: number;
  errors?: ImportRowError[];
  createdAt: string;
  createdBy: string;
}

export interface Activity {
  id: string;
  periodId: string;
  activityDate: string;
  category: string;
  subType: string | null;
  quantity: number;
  unit: string;
  scope: Scope;
  co2eKg: number | null;
  documentId: string | null;
  note: string | null;
  entryMethod?: "MANUAL" | "DOCUMENT" | "IMPORT";
}

export interface ActivityFilters {
  category?: string;
  scope?: Scope;
  month?: string;
}

export interface EmissionSummary {
  periodId: string;
  totalKg: number;
  byScope: Record<"scope1" | "scope2" | "scope3", number>;
  byMonth: { month: string; scope1: number; scope2: number; scope3: number }[];
  topSources: {
    category: string;
    label: string;
    co2eKg: number;
    scope?: number;
    subCategory?: string | null;
  }[];
  previousTotalKg: number | null;
  calculatedAt: string | null;
}

export interface ProductFootprint {
  productId: string;
  productName: string;
  directPerUnit: number;
  indirectPerUnit: number;
  precursorPerUnit: number;
  totalPerUnit: number;
  actualDataShare: number;
  allocationMethod: string;
}

export interface Recommendation {
  id: string;
  type: string;
  title: string;
  priority: number;
  reductionKgPerYear: number;
  reductionPercent: number;
  investmentVnd: number | null;
  paybackYears: number | null;
  rationale: string;
  assumptions: Record<string, number | string>;
}

export interface ScenarioRequest {
  periodId: string;
  scenario: string;
  params: Record<string, number>;
}

export interface ScenarioResult {
  baselineKg: number;
  scenarioKg: number;
  reductionKg: number;
}

export type PassportStatus = "VALID" | "REVOKED" | "SUPERSEDED";

export interface Passport extends PassportVersionMetadata {
  id: string;
  publicCode: string;
  productId: string;
  productName: string;
  periodId: string;
  periodName: string;
  totalPerUnit: number;
  status: PassportStatus;
  verificationLevel: "SELF_DECLARED" | "VERIFIED";
  issuedAt: string;
  revokedAt: string | null;
  hash: string;
}

export interface MerkleMetadata {
  algorithm: string;
  root: string;
  leafCount: number;
  scope: "REPORTING_PERIOD";
}
export interface MerkleProof {
  algorithm: string;
  root: string;
  leafCount: number;
  fileSha256: string;
  leafIndex: number;
  path: { position: "LEFT" | "RIGHT"; hash: string }[];
  status: PassportStatus;
  signatureValid: boolean;
}

export interface PublicVerification extends PassportVersionMetadata {
  issuedAt?: string;
  merkle?: MerkleMetadata | null;
  status: PassportStatus;
  signatureValid: boolean;
  companyName: string;
  productName: string;
  cnCode: string | null;
  periodName: string;
  directPerUnit: number;
  indirectPerUnit: number;
  precursorPerUnit: number;
  totalPerUnit: number;
  actualDataShare: number;
  verificationLevel: "SELF_DECLARED" | "VERIFIED";
  revokedAt: string | null;
  hash: string;
  methodologyUrl: string | null;
}

export interface ApiErrorBody {
  code: string;
  message: string;
  details?: unknown;
}
export type CheckStatus = "PASSED" | "WARNING" | "FAILED" | "SKIPPED";
export interface CheckResult {
  code: string;
  status: CheckStatus;
  message: string;
  messageEn: string;
  expected?: number | null;
  actual?: number | null;
  unit?: string | null;
  details: Record<string, unknown>;
  activityIds: string[];
  documentIds: string[];
}
export interface ReconciliationReport {
  periodId: string;
  industry?: Industry | null;
  status: CheckStatus;
  passed: number;
  warnings: number;
  failed: number;
  skipped: number;
  checks: CheckResult[];
  checkedAt: string;
}

export type ExplanationSource = "TEMPLATE" | "GEMINI" | "BACKEND";
export interface DocumentReference {
  id: string;
  role: "SHIPMENT" | "MATCHED" | "CANDIDATE" | "RELATED";
  fileName?: string;
}
export interface ExplanationItem {
  key: string;
  reason: string;
  source: ExplanationSource;
  textVi: string;
  textEn: string;
  nextVi?: string;
  nextEn?: string;
  documents: DocumentReference[];
}
export interface ExplanationGroup {
  code: string;
  status: CheckStatus;
  totalCases: number;
  items: ExplanationItem[];
}
export interface ExplainedReport {
  report: ReconciliationReport;
  explanations: ExplanationGroup[];
}
export type ReconciliationView = ReconciliationReport & { explanations?: ExplanationGroup[] };

export interface OptimizerConstraint {
  facilityId: string;
  roofAreaM2: string | null;
  budgetVnd: string | null;
  targetReductionPct: string | null;
  targetYear: number | null;
  note: string | null;
}
export type UpdateOptimizerConstraintRequest = Omit<OptimizerConstraint, "facilityId">;

export interface PassportVersionMetadata {
  versionNumber?: number;
  previousPublicCode?: string | null;
  replacementPublicCode?: string | null;
  latestPublicCode?: string | null;
}
