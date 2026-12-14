"""Hợp đồng dữ liệu giữa AI service và backend Spring Boot (AiExtractionPort)."""
import re
from decimal import Decimal
from enum import Enum
from typing import Annotated, Literal, Optional
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator

from app.factors import FACTOR_SCOPE, activity_value_of_code, resolve_inventory_key


class ActivityType(str, Enum):
    ELECTRICITY = "ELECTRICITY"  # Scope 2
    FUEL = "FUEL"  # Scope 1
    MATERIAL = "MATERIAL"  # Scope 3 - nguyên liệu mua vào
    FREIGHT = "FREIGHT"  # Scope 3 - cước vận chuyển
    OTHER = "OTHER"


class TransportMode(str, Enum):
    SEA = "SEA"
    ROAD = "ROAD"
    AIR = "AIR"
    RAIL = "RAIL"


class CargoGroup(str, Enum):
    COTTON = "COTTON"
    POLYESTER = "POLYESTER"
    STEEL = "STEEL"
    STEEL_EAF = "STEEL_EAF"
    ALUMINIUM = "ALUMINIUM"
    PLASTIC = "PLASTIC"
    PAPER = "PAPER"
    MDF = "MDF"
    PLYWOOD = "PLYWOOD"
    WOOD_SAWN = "WOOD_SAWN"


class FieldConfidence(BaseModel):
    field: str
    confidence: float = Field(ge=0, le=1)


# ---------- Đầu ra thô của Gemini (response_schema) ----------
class RawExtraction(BaseModel):
    activity_type: ActivityType
    supplier: Optional[str] = None
    invoice_date: Optional[str] = Field(None, description="YYYY-MM-DD")
    invoice_series: Optional[str] = Field(None, description="Ký hiệu hóa đơn, ví dụ 1C25TAA")
    invoice_no: Optional[str] = Field(None, description="Số hóa đơn / số vận đơn, ví dụ 0004521")
    description: Optional[str] = None
    quantity: Optional[float] = None
    unit: Optional[str] = None
    unit_price: Optional[float] = Field(None, description="Đơn giá của dòng hàng chính")
    line_amount: Optional[float] = Field(None, description="Thành tiền của dòng hàng chính")
    quantity_text: Optional[str] = Field(None, description="Số lượng in nguyên văn, giữ dấu phân cách")
    unit_price_text: Optional[str] = Field(None, description="Đơn giá in nguyên văn của cùng dòng")
    line_amount_text: Optional[str] = Field(None, description="Thành tiền in nguyên văn của cùng dòng")
    amount: Optional[float] = None
    currency: Optional[str] = None
    # Vận chuyển
    origin: Optional[str] = None
    destination: Optional[str] = None
    transport_mode: Optional[TransportMode] = None
    weight_kg: Optional[float] = None
    distance_km: Optional[float] = None
    shipper_name: Optional[str] = None
    cargo_group: Optional[CargoGroup] = None
    # Nguyên liệu
    material_type: Optional[str] = None
    confidences: list[FieldConfidence] = []


# ---------- /ai/extract-invoice ----------
class ExtractedInvoice(BaseModel):
    activity_type: ActivityType
    scope: Optional[int] = None
    factor_code: Optional[str] = None
    supplier: Optional[str] = None
    invoice_date: Optional[str] = None
    invoice_series: Optional[str] = None
    invoice_no: Optional[str] = None
    description: Optional[str] = None
    quantity: Optional[float] = None
    unit: Optional[str] = None
    unit_price: Optional[float] = None
    line_amount: Optional[float] = None
    amount: Optional[float] = None
    currency: Optional[str] = None
    origin: Optional[str] = None
    destination: Optional[str] = None
    transport_mode: Optional[TransportMode] = None
    weight_kg: Optional[float] = None
    distance_km: Optional[float] = None
    shipper_name: Optional[str] = None
    cargo_group: Optional[CargoGroup] = None
    material_type: Optional[str] = None
    confidence: dict[str, float] = {}
    needs_review: bool = False
    review_fields: list[str] = []


class LineItem(BaseModel):
    """Dòng hàng theo hợp đồng của backend/frontend (AiDtos.LineItem)."""
    description: Optional[str] = None
    quantity: Optional[float] = None
    unit: Optional[str] = None
    factor_code: Optional[str] = None
    confidence: Optional[float] = None


# ---------- Đặc trưng của từng trường (A1): đầu vào cho bộ phân loại "trường đúng hay sai" ----------
class FieldFeatures(BaseModel):
    field: str
    value: Optional[str] = None  # giá trị sau chuẩn hóa, dạng chuỗi
    present: bool
    required: bool  # trường bắt buộc của loại hoạt động này
    llm_confidence: Optional[float] = None  # độ tin cậy Gemini tự báo; None nếu Gemini không báo
    rule_flags: list[str] = []  # tên các kiểm tra xác định đã gắn cờ trường này (arithmetic, price_range...)
    in_review: bool = False  # trường nằm trong review_fields
    value_kind: str = "none"  # number | date | text | enum | none
    length: int = 0
    digit_count: int = 0
    trailing_zeros: int = 0  # số chữ số 0 cuối phần nguyên (đọc thừa/thiếu số 0)
    has_fraction: bool = False
    unit_converted: bool = False  # chuẩn hóa đã đổi đơn vị (vd. MWh -> kWh)
    agreement: Optional[float] = None  # A2: tỷ lệ lần đọc lại ra cùng giá trị; None nếu không đọc lại
    distinct_values: Optional[int] = None  # A2: số giá trị khác nhau qua mọi lần đọc
    p_error: Optional[float] = None  # A4: xác suất trường bị đọc sai (đã hiệu chỉnh); None nếu chưa có mô hình
    auto_approved: Optional[bool] = None  # A5: trường xanh, tự duyệt không cần người xem


class DocumentFeatures(BaseModel):
    mime_type: str
    file_size_kb: float
    activity_type: str
    pdf_pages: Optional[int] = None
    pdf_has_text: Optional[bool] = None  # PDF có lớp chữ (hóa đơn điện tử) hay chỉ là ảnh quét
    width: Optional[int] = None
    height: Optional[int] = None
    megapixels: Optional[float] = None
    sharpness: Optional[float] = None  # phương sai Laplacian trên ảnh xám; thấp là mờ
    contrast: Optional[float] = None  # độ lệch chuẩn độ sáng, 0..255
    brightness: Optional[float] = None  # độ sáng trung bình, 0..255
    confidences_reported: int = 0
    min_llm_confidence: Optional[float] = None
    review_field_count: int = 0
    rule_flag_count: int = 0
    rereads: int = 0  # A2: số lần đọc lại


class ExtractionFeatures(BaseModel):
    version: str
    model_version: Optional[str] = None  # phiên bản mô hình A4/A5 đã chấm
    document: DocumentFeatures
    fields: list[FieldFeatures]


class FieldReview(BaseModel):
    """A6: trạng thái một trường trên màn hình nhập liệu (xanh = tự duyệt, vàng = cần người xem)."""
    status: str  # AUTO_APPROVED (xanh) | NEEDS_REVIEW (vàng) | NOT_SCORED (chưa chấm được: hiển thị như vàng)
    p_error: Optional[float] = None  # xác suất trường bị đọc sai (A4); None nếu chưa chấm
    reasons: list[str] = []  # mã lý do cần xem (missing_required, arithmetic, model_uncertain, not_scored...)


class AutoApproveInfo(BaseModel):
    """A6: mô hình tự duyệt đã dùng cho chứng từ này."""
    available: bool  # False: không có mô hình hoặc chưa chấm (chế độ mẫu) -> mọi trường là NOT_SCORED
    model_version: Optional[str] = None
    threshold: Optional[float] = None  # ngưỡng p_error để tự duyệt
    target_error_rate: Optional[float] = None  # mục tiêu tỷ lệ sai trong nhóm tự duyệt (0.01 = 1%)


class ExtractionResponse(BaseModel):
    status: str = "OK"  # OK | NEEDS_REVIEW
    mock: bool = False
    data: ExtractedInvoice
    # --- Trường tương thích với backend/frontend (AiDtos.ExtractionResponse), được điền từ `data` ---
    doc_type: Optional[str] = None  # ELECTRICITY_BILL | FUEL_INVOICE | MATERIAL_INVOICE | BILL_OF_LADING | OTHER
    supplier_name: Optional[str] = None
    invoice_no: Optional[str] = None
    invoice_date: Optional[str] = None
    total_amount: Optional[float] = None
    currency: Optional[str] = None
    lines: list[LineItem] = []
    overall_confidence: Optional[float] = None  # 0..1; không vượt 0.79 khi còn trường cần xem lại
    # A6: trạng thái từng trường (theo tên trường trong `data`) và thông tin mô hình tự duyệt
    field_status: dict[str, FieldReview] = {}
    auto_approve: Optional[AutoApproveInfo] = None
    # Đặc trưng nội bộ để train bộ phân loại: lưu vào CSDL và bộ eval, không trả qua API
    features: Optional[ExtractionFeatures] = Field(None, exclude=True)


# ---------- /ai/classify-activity ----------
class ClassifyRequest(BaseModel):
    description: str
    unit: Optional[str] = None
    activity_type: Optional[ActivityType] = None


class FactorCandidate(BaseModel):
    code: str
    backend_code: Optional[str]
    category: str
    unit: str
    description: str


class FactorMatch(BaseModel):
    catalog_version: str
    retrieved_codes: list[str]
    candidates: list[FactorCandidate]
    retrieval: str
    reranker: str
    recommended_code: Optional[str] = None
    needs_review: bool = False
    reason: Optional[str] = None
    fallback_stages: list[str] = Field(default_factory=list)


class LlmFactorRanking(BaseModel):
    codes: list[str]
    needs_review: bool


class ClassifyResponse(BaseModel):
    activity_type: ActivityType
    scope: Optional[int]
    factor_code: Optional[str]
    method: str  # RULE | LLM | NONE
    # Tương thích backend/frontend (AiDtos.ClassifyResponse)
    confidence: Optional[float] = None
    reasoning: Optional[str] = None
    factor_match: Optional[FactorMatch] = None


# ---------- /ai/match-shipments ----------
class _ShipmentMatchInput(BaseModel):
    model_config = ConfigDict(extra="forbid")


class ShipmentCandidate(_ShipmentMatchInput):
    material_id: UUID
    seller_name: Optional[str] = Field(max_length=256)
    material_group: Optional[CargoGroup]


class ShipmentCandidates(_ShipmentMatchInput):
    shipment_id: UUID
    shipper_name: Optional[str] = Field(max_length=256)
    cargo_group: Optional[CargoGroup]
    candidates: list[ShipmentCandidate] = Field(min_length=1, max_length=32)

    @model_validator(mode="after")
    def validate_material_ids(self):
        if len({candidate.material_id for candidate in self.candidates}) != len(self.candidates):
            raise ValueError("material_id must be unique within each shipment")
        return self


class ShipmentMatchRequest(_ShipmentMatchInput):
    shipments: list[ShipmentCandidates] = Field(max_length=32)

    @model_validator(mode="after")
    def validate_shipment_ids(self):
        if len({row.shipment_id for row in self.shipments}) != len(self.shipments):
            raise ValueError("shipment_id must be unique")
        return self


class MatchEvidence(str, Enum):
    MATCH = "MATCH"
    UNKNOWN = "UNKNOWN"
    DIFFERENT = "DIFFERENT"


class ShipmentComparison(BaseModel):
    material_id: UUID
    party: MatchEvidence
    cargo: MatchEvidence


class ShipmentComparisons(BaseModel):
    shipment_id: UUID
    comparisons: list[ShipmentComparison]


class ShipmentMatchResponse(BaseModel):
    shipments: list[ShipmentComparisons]


# ---------- /ai/plan ----------
PLANNER_MAX_MAGNITUDE = 10**18
PlannerCode = Literal["BIOMASS_BOILER", "LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR"]
PlannerPool = Literal["GRID", "DIESEL"]
PlannerMode = Literal["MAX_REDUCTION", "MIN_COST"]
PlannerStatus = Literal["OPTIMAL", "FEASIBLE", "INFEASIBLE"]
PlannerNonNegative = Annotated[int, Field(ge=0, le=PLANNER_MAX_MAGNITUDE)]
PlannerPositive = Annotated[int, Field(gt=0, le=PLANNER_MAX_MAGNITUDE)]
PlannerLots = Annotated[int, Field(ge=1, le=1_000_000)]


class _PlannerPayload(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class PlannerOption(_PlannerPayload):
    code: PlannerCode
    pool: PlannerPool
    limit: PlannerLots
    cost_milli_vnd: PlannerNonNegative
    reduction_micro_kg: PlannerPositive

    @model_validator(mode="after")
    def validate_pool(self):
        expected_pool = "DIESEL" if self.code == "BIOMASS_BOILER" else "GRID"
        if self.pool != expected_pool:
            raise ValueError(f"{self.code} must use the {expected_pool} pool")
        return self


class PlannerRequest(_PlannerPayload):
    mode: PlannerMode
    budget_milli_vnd: PlannerNonNegative | None = None
    caps_micro_kg: dict[PlannerPool, PlannerNonNegative] | None = None
    target_micro_kg: PlannerPositive | None = None
    options: list[PlannerOption] = Field(min_length=1, max_length=4)

    @model_validator(mode="after")
    def validate_problem(self):
        if self.caps_micro_kg is not None and self.caps_micro_kg.keys() != {"GRID", "DIESEL"}:
            raise ValueError("caps_micro_kg must contain GRID and DIESEL")
        if self.mode == "MAX_REDUCTION":
            if self.budget_milli_vnd is None:
                raise ValueError("MAX_REDUCTION requires a budget")
            if self.target_micro_kg is not None:
                raise ValueError("MAX_REDUCTION cannot constrain the reduction target")
        elif self.caps_micro_kg is None or self.target_micro_kg is None:
            raise ValueError("MIN_COST requires both caps and a reduction target")

        if len({option.code for option in self.options}) != len(self.options):
            raise ValueError("Option codes must be unique")
        total_cost = sum(option.limit * option.cost_milli_vnd for option in self.options)
        total_reduction = sum(option.limit * option.reduction_micro_kg for option in self.options)
        if max(total_cost, total_reduction) > PLANNER_MAX_MAGNITUDE:
            raise ValueError("Combined cost or reduction exceeds the solver range")
        return self


class PlannerSelection(_PlannerPayload):
    code: PlannerCode
    lots: PlannerLots


class PlannerResponse(_PlannerPayload):
    status: PlannerStatus
    selection: list[PlannerSelection]


# ---------- /ai/optimize ----------
class EmissionSource(BaseModel):
    factor_code: str
    activity_type: ActivityType
    scope: int
    co2e_kg: float
    quantity: Optional[float] = None
    unit: Optional[str] = None


class MonthlyPoint(BaseModel):
    month: str  # YYYY-MM
    co2e_kg: float


class OptimizeRequest(BaseModel):
    period: Optional[str] = None
    language: str = "vi"  # vi | en
    max_suggestions: int = Field(5, ge=1, le=10)
    sources: list[EmissionSource] = []
    monthly_trend: list[MonthlyPoint] = []
    # Dạng đầu vào của backend (AiDtos.OptimizeRequest): {mã hoặc nhóm: kg CO2e}; dùng khi không có `sources`
    inventory_summary: Optional[dict[str, float]] = None

    @model_validator(mode="after")
    def _sources_from_inventory(self):
        if not self.sources and self.inventory_summary:
            merged: dict[str, float] = {}
            for key, kg in self.inventory_summary.items():
                code = resolve_inventory_key(key) or key.strip().upper()
                merged[code] = merged.get(code, 0.0) + float(kg)
            self.sources = [
                EmissionSource(factor_code=code, activity_type=ActivityType(activity_value_of_code(code)),
                               scope=FACTOR_SCOPE.get(code, 3), co2e_kg=kg)
                for code, kg in merged.items() if kg > 0
            ]
        return self


class Suggestion(BaseModel):
    id: str
    title: str
    category: str  # ENERGY | FUEL | MATERIAL | LOGISTICS
    priority: str  # HIGH | MEDIUM | LOW
    estimated_reduction_kg: float
    estimated_reduction_pct: float
    estimated_cost_usd: float
    rationale: str
    evidence: str
    steps: list[str]
    # Tương thích backend/frontend (AiDtos.SuggestionItem)
    description: Optional[str] = None
    target_factor_code: Optional[str] = None
    reduction_potential_pct: Optional[float] = None
    difficulty: Optional[str] = None  # thấp | trung bình | cao (vi) / low | medium | high (en)


class OptimizeResponse(BaseModel):
    mock: bool = False
    total_co2e_kg: float
    suggestions: list[Suggestion]
    summary: str = ""


# ---------- Đầu ra thô của Gemini cho phần tối ưu ----------
class LlmSuggestionText(BaseModel):
    id: str
    title: str
    rationale: str
    steps: list[str]


class LlmOptimizeOutput(BaseModel):
    items: list[LlmSuggestionText]


class LlmClassify(BaseModel):
    activity_type: ActivityType
    factor_code: Optional[str] = None


# ---------- Schemas cho CSDL Lịch sử & Phản hồi AI ----------
class AuditFeedbackRequest(BaseModel):
    extraction_id: Optional[str] = None
    is_correct: bool = True
    rating: Optional[int] = Field(None, ge=1, le=5)
    corrections: Optional[dict] = None
    notes: Optional[str] = None


class AuditFeedbackResponse(BaseModel):
    status: str = "SAVED"
    feedback_id: str
    message: str


class ExtractionLogItem(BaseModel):
    id: str
    file_hash: str
    file_name: Optional[str] = None
    mime_type: str
    file_size: int
    activity_type: Optional[str] = None
    vendor: Optional[str] = None
    quantity: Optional[float] = None
    unit: Optional[str] = None
    total_amount: Optional[float] = None
    currency: Optional[str] = None
    status: str
    is_mock: bool
    is_cached: bool
    execution_time_ms: float
    confidence_score: Optional[float] = None
    created_at: str


class HistoryStatsResponse(BaseModel):
    total_extractions: int
    total_cached: int
    cache_hit_rate_pct: float
    needs_review_count: int
    average_latency_ms: float
    total_feedbacks: int
    positive_feedback_rate_pct: float


# ---------- /ai/estimate: ước tính CO2e cho cả lô chứng từ đã bóc tách ----------
class EstimateItem(BaseModel):
    name: str  # định danh do client đặt (vd. id chứng từ), được trả lại nguyên vẹn để đối chiếu
    data: ExtractedInvoice  # chính là khối `data` của /ai/extract-invoice


class EstimateRequest(BaseModel):
    items: list[EstimateItem]
    language: str = "vi"  # vi | en
    max_suggestions: int = Field(5, ge=1, le=10)


class EstimateDocument(BaseModel):
    name: str
    activity_type: ActivityType
    scope: Optional[int] = None
    factor_code: Optional[str] = None
    co2e_kg: Optional[float] = None
    status: str  # CALCULATED | MISSING_DATA | UNIT_MISMATCH | NO_FACTOR
    formula: Optional[str] = None
    note: Optional[str] = None
    factor_value: Optional[float] = None
    factor_unit: Optional[str] = None
    factor_source: Optional[str] = None
    distance_km_used: Optional[float] = None
    needs_review: bool = False
    review_fields: list[str] = []


class EstimateResponse(BaseModel):
    total_co2e_kg: float
    by_scope: dict[str, float]  # "1" | "2" | "3" -> kg CO2e
    by_factor: dict[str, float]
    documents: list[EstimateDocument]
    calculated: int
    optimization: OptimizeResponse
    disclaimer: str


# ---------- Điều kiện cấp hộ chiếu xanh ----------

class ReadinessSnapshot(BaseModel):
    """Ảnh chụp dữ liệu của kỳ + sản phẩm do backend dựng. Trường None nghĩa là backend chưa có dữ liệu, tính là chưa đạt."""
    period_locked: Optional[bool] = None
    documents_pending: Optional[int] = None
    documents_rejected: Optional[int] = None
    activities_total: Optional[int] = None
    activities_without_factor: Optional[int] = None
    months_expected: Optional[int] = None
    months_covered: Optional[int] = None  # số tháng có đủ dữ liệu Scope 1 và 2
    precursors_required: Optional[bool] = None
    precursors_covered: Optional[bool] = None
    actual_data_share: Optional[float] = None  # 0..1
    unconfirmed_ai_records: Optional[int] = None
    records_without_source: Optional[int] = None
    production_output_present: Optional[bool] = None
    allocation_method: Optional[str] = None
    allocation_error_pct: Optional[float] = None
    unresolved_anomalies: Optional[int] = None
    cross_check_failed: Optional[int] = None  # số kiểm tra đối chiếu chéo FAILED (backend module reconciliation)
    cross_check_warnings: Optional[int] = None  # số kiểm tra WARNING: không chặn, chỉ nêu trong thông báo
    stage: str = "ISSUED"  # PRE_ISSUE: chưa cấp nên chưa có chữ ký; ISSUED: hộ chiếu đã cấp, phải có chữ ký hợp lệ
    signature_valid: Optional[bool] = None
    revoked: bool = False
    verification: Optional[str] = None  # SELF_DECLARED | VERIFIED
    verifier_name: Optional[str] = None
    language: str = "vi"


class ReadinessCheck(BaseModel):
    code: str
    title: str
    status: str  # PASSED | FAILED
    message: str
    action: str = ""
    weight: int
    earned: float


class ReadinessReason(BaseModel):
    code: str
    title: str
    message: str
    action: str


class PassportReadiness(BaseModel):
    decision: str  # ISSUED | PROVISIONAL | NOT_ISSUED
    can_issue: bool
    score: int
    min_score: int
    checks: list[ReadinessCheck]
    blockers: list[str]
    reasons: list[ReadinessReason]
    overall_assessment: str
    source: str  # AI | RULES
    mock: bool = False


# --- M2: phát hiện bất thường theo tháng ---

class AnomalyActivity(BaseModel):
    id: str
    category: str  # ELECTRICITY | STATIONARY_FUEL | PURCHASED_MATERIAL | ... (hạng mục của backend)
    sub_category: Optional[str] = None
    quantity: float
    unit: str  # backend gửi đơn vị chuẩn của hạng mục (kWh, litre, kg, tkm) khi quy đổi được
    date: str  # YYYY-MM-DD


class AnomalyProduction(BaseModel):
    period_start: str
    period_end: str
    tonnes: float


class AnomalyRequest(BaseModel):
    period_start: str  # chỉ báo bất thường trong kỳ này; dữ liệu trước kỳ dùng làm mốc so sánh
    period_end: str
    activities: list[AnomalyActivity]
    production: list[AnomalyProduction] = []
    language: str = "vi"


class Anomaly(BaseModel):
    type: str  # SPIKE | DROP | INTENSITY | NEAR_DUPLICATE | UNUSUAL_MONTH
    severity: str = "WARNING"  # bất thường thống kê chỉ cảnh báo, người dùng xác nhận
    series: str  # vd. ELECTRICITY/kWh
    month: Optional[str] = None  # YYYY-MM
    value: Optional[float] = None
    baseline: Optional[float] = None  # trung vị các tháng/kỳ khác
    score: Optional[float] = None  # độ lệch chuẩn hóa (robust z) hoặc điểm Isolation Forest
    hint: Optional[str] = None  # vd. EXTRA_ZERO, MISSING_ZERO, UNIT_1000
    activity_ids: list[str] = []
    message: str
    message_en: str


class AnomalyResponse(BaseModel):
    anomalies: list[Anomaly]
    months_analyzed: int
    series_analyzed: int
    methods: list[str]  # phương pháp đã chạy được với lượng dữ liệu hiện có


PlanNarrativeLayout = Literal["OUTCOME_FIRST", "ACTIONS_FIRST"]
PlanNarrativeFocus = Literal["MAIN_REDUCTION", "PAYBACK", "ROOF_USE", "UNSPENT", "NONE"]
_PLAN_FOCUS_ORDER: tuple[PlanNarrativeFocus, ...] = (
    "MAIN_REDUCTION", "PAYBACK", "ROOF_USE", "UNSPENT", "NONE",
)


class ExplainPlanRequest(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    mode: Literal["MAX_REDUCTION", "MIN_COST"]
    basis: Literal["INVENTORY", "PROJECT_MONTHS", "EQUIPMENT_ONLY"]
    status: Literal["OPTIMAL", "FEASIBLE"]
    target_state: Literal["NONE", "MET", "MISSED"]
    assumption: bool
    focus_choices: list[PlanNarrativeFocus] = Field(min_length=1, max_length=4)

    @model_validator(mode="after")
    def validate_context(self):
        if self.basis == "EQUIPMENT_ONLY" and (self.mode != "MAX_REDUCTION" or self.target_state != "NONE"):
            raise ValueError("equipment-only plans require MAX_REDUCTION and no target")
        if self.mode == "MIN_COST" and self.target_state != "MET":
            raise ValueError("minimum-cost plans must meet the target")
        if "NONE" in self.focus_choices and len(self.focus_choices) != 1:
            raise ValueError("NONE must be the only choice")
        ordered = [focus for focus in _PLAN_FOCUS_ORDER if focus in self.focus_choices]
        if self.focus_choices != ordered:
            raise ValueError("focus choices must be unique and in contract order")
        return self


class PlanNarrativeChoice(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    layout: PlanNarrativeLayout
    focus: PlanNarrativeFocus


class ExplainPlanResponse(PlanNarrativeChoice):
    source: Literal["GEMINI", "TEMPLATE", "FALLBACK"]


ExplanationCode = Literal["MASS_BALANCE", "ENERGY_INTENSITY", "SHIPMENT_MATCH", "PERIOD_CONTINUITY"]
ExplanationStatus = Literal["PASSED", "WARNING", "FAILED", "SKIPPED"]
ExplanationReason = Literal[
    "MASS", "ENERGY", "CONTEXT_MATCH", "NUMERIC_MATCH", "NO_ELIGIBLE_CANDIDATE",
    "ALREADY_USED", "TOO_MANY_CANDIDATES", "EVIDENCE_UNAVAILABLE",
    "CONFLICTING_EVIDENCE", "AMBIGUOUS", "CONTINUOUS", "MONTH_REVIEW", "DUPLICATES", "SKIPPED",
]
ExplanationAction = Literal[
    "DONE", "CHECK_MATERIAL", "CHECK_OUTPUT", "CHECK_ELECTRICITY", "CHECK_WEIGHT_DATE",
    "CHECK_ALLOCATION", "COMPARE_PARTIES", "RETRY_COMPARE", "CHECK_CARGO",
    "CHECK_MISSING", "CHECK_METERS", "CHECK_DUPLICATES", "CHECK_SOURCE",
    "INPUT_MASS", "INPUT_ENERGY", "INPUT_SHIPMENT", "INPUT_PERIOD",
]
ExplanationDocumentId = Annotated[str, Field(pattern=r"^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$")]

_B7_MATCH_REASONS = {"CONTEXT_MATCH", "NUMERIC_MATCH"}
_B7_CANDIDATE_MINIMUMS = {
    "NO_ELIGIBLE_CANDIDATE": 0,
    "ALREADY_USED": 1,
    "TOO_MANY_CANDIDATES": 33,
    "EVIDENCE_UNAVAILABLE": 1,
    "CONFLICTING_EVIDENCE": 1,
    "AMBIGUOUS": 2,
}
_B7_CONTINUITY_REASONS = {"PASSED": "CONTINUOUS", "WARNING": "MONTH_REVIEW", "FAILED": "DUPLICATES"}
_B7_DECIMAL = r"(0|[1-9][0-9]{0,19})(\.[0-9]{1,12})?"
_B7_COUNT = r"0|[1-9][0-9]{0,9}"
_B7_MONTH = r"(?!0000)[0-9]{4}-(0[1-9]|1[0-2])"


class _B7Model(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class _ExplanationIdentity(_B7Model):
    key: str = Field(pattern=r"^(MASS_BALANCE|ENERGY_INTENSITY|SHIPMENT_MATCH|PERIOD_CONTINUITY):[0-4]$")
    code: ExplanationCode
    status: ExplanationStatus
    reason: ExplanationReason
    document_ids: list[ExplanationDocumentId] = Field(max_length=6)


class ExplanationItemInput(_ExplanationIdentity):
    facts: dict[str, str]

    @model_validator(mode="after")
    def validate_evidence(self):
        if len(set(self.document_ids)) != len(self.document_ids):
            raise ValueError("duplicate document ID")
        if self.status == "SKIPPED":
            if self.reason != "SKIPPED" or self.facts or self.document_ids:
                raise ValueError("SKIPPED evidence must be empty")
            return self
        if self.code == "MASS_BALANCE":
            if self.reason != "MASS":
                raise ValueError("reason does not match mass check")
            self._validate_facts(actual_kg=_B7_DECIMAL, expected_kg=_B7_DECIMAL, deviation_pct="-?" + _B7_DECIMAL)
        elif self.code == "ENERGY_INTENSITY":
            if self.reason != "ENERGY":
                raise ValueError("reason does not match energy check")
            self._validate_facts(actual_kwh_t=_B7_DECIMAL, norm_min=_B7_DECIMAL, norm_max=_B7_DECIMAL)
            if Decimal(self.facts["norm_min"]) > Decimal(self.facts["norm_max"]):
                raise ValueError("inverted energy norm")
        elif self.code == "SHIPMENT_MATCH":
            self._validate_shipment()
        else:
            self._validate_continuity()
        return self

    def _validate_facts(self, **patterns: str) -> None:
        if self.facts.keys() != patterns.keys():
            raise ValueError("unexpected fact keys")
        for field, pattern in patterns.items():
            if re.fullmatch(pattern, self.facts[field]) is None:
                raise ValueError("invalid fact format")

    def _validate_shipment(self) -> None:
        if self.status == "PASSED" and self.reason in _B7_MATCH_REASONS:
            self._validate_facts(weight_deviation_pct=_B7_DECIMAL, days_apart=_B7_COUNT)
            return
        if self.status != "WARNING" or self.reason not in _B7_CANDIDATE_MINIMUMS:
            raise ValueError("reason does not match shipment status")
        self._validate_facts(candidate_count=_B7_COUNT)
        count = int(self.facts["candidate_count"])
        if count < _B7_CANDIDATE_MINIMUMS[self.reason] or (
            self.reason == "NO_ELIGIBLE_CANDIDATE" and count != 0
        ):
            raise ValueError("candidate count does not match reason")

    def _validate_continuity(self) -> None:
        if self.reason != _B7_CONTINUITY_REASONS[self.status]:
            raise ValueError("reason does not match continuity status")
        month_list = rf"(?:{_B7_MONTH}(?:, {_B7_MONTH}){{0,2}})?"
        self._validate_facts(
            months_checked=_B7_COUNT, duplicate_groups=_B7_COUNT,
            missing_count=_B7_COUNT, multiple_count=_B7_COUNT, missing=month_list, multiple=month_list,
        )
        for field in ("missing", "multiple"):
            months = self.facts[field].split(", ") if self.facts[field] else []
            if len(months) != min(int(self.facts[f"{field}_count"]), 3):
                raise ValueError("month list does not match count")
        has_duplicates = int(self.facts["duplicate_groups"]) > 0
        has_month_gaps = bool(self.facts["missing"] or self.facts["multiple"])
        expected = "FAILED" if has_duplicates else "WARNING" if has_month_gaps else "PASSED"
        if self.status != expected:
            raise ValueError("continuity evidence does not match status")


class ExplainReconciliationRequest(_B7Model):
    items: list[ExplanationItemInput] = Field(min_length=1, max_length=8)

    @model_validator(mode="after")
    def validate_item_keys(self):
        counts: dict[str, int] = {}
        statuses: dict[str, str] = {}
        for item in self.items:
            offset = counts.get(item.code, 0)
            limit = 5 if item.code == "SHIPMENT_MATCH" and item.status != "SKIPPED" else 1
            if (item.key != f"{item.code}:{offset}" or offset >= limit
                    or statuses.setdefault(item.code, item.status) != item.status):
                raise ValueError("invalid explanation sequence")
            counts[item.code] = offset + 1
        return self


class RenderedExplanation(_ExplanationIdentity):
    source: Literal["TEMPLATE", "GEMINI"]
    action: ExplanationAction
    text_vi: str = Field(min_length=1, max_length=400)
    text_en: str = Field(min_length=1, max_length=400)
    next_vi: str = Field(min_length=1, max_length=240)
    next_en: str = Field(min_length=1, max_length=240)


class BackendExplanation(_ExplanationIdentity):
    source: Literal["BACKEND"] = "BACKEND"


class ExplainReconciliationResponse(_B7Model):
    items: list[Annotated[RenderedExplanation | BackendExplanation, Field(discriminator="source")]]


class _ExplanationChoice(_B7Model):
    slot: str
    action: ExplanationAction


class ExplanationChoices(_B7Model):
    items: list[_ExplanationChoice] = Field(min_length=1, max_length=8)
