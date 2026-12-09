from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

BASE_DIR = Path(__file__).resolve().parent.parent
ENV_FILE = BASE_DIR / ".env"
DEFAULT_DATA_DIR = BASE_DIR / "data"


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=ENV_FILE, extra="ignore")

    gemini_api_key: str = ""
    gemini_model: str = "gemini-2.5-flash"
    gemini_embedding_model: str = "gemini-embedding-001"
    mock_mode: bool = False
    max_file_mb: int = 10
    review_threshold: float = 0.7
    # A2: đọc lại để đo độ nhất quán. off | flagged (chỉ chứng từ đã bị gắn cờ, tiết kiệm chi phí) | all
    reread_mode: str = "flagged"
    reread_count: int = 2  # số lần đọc thêm ngoài lần chính
    reread_temperature: float = 0.7  # cao hơn lần chính (0,1) để lộ chỗ mô hình không chắc
    cache_enabled: bool = True
    # Ngưỡng cấp hộ chiếu xanh (đề xuất cho demo, chưa phải quy định chính thức, chỉnh qua biến môi trường)
    passport_min_actual_share: float = 0.8
    passport_min_score: int = 85
    passport_allocation_tolerance_pct: float = 1.0
    database_url: str = f"sqlite:///{DEFAULT_DATA_DIR.as_posix()}/ai_service.db"
    # K5: log và chi phí. Giá USD / 1 triệu token theo bảng giá công bố của gemini-2.5-flash và gemini-embedding-001
    # (kiểm tra lại tại https://ai.google.dev/gemini-api/docs/pricing khi đổi model)
    log_format: str = "text"  # text | json
    log_level: str = "INFO"
    gemini_input_price_per_mtok: float = 0.30
    gemini_output_price_per_mtok: float = 2.50  # gồm cả token suy nghĩ
    gemini_embed_price_per_mtok: float = 0.15
    gemini_daily_budget_usd: float = 0.0  # > 0: log cảnh báo khi chi phí trong ngày (UTC) vượt mức này


settings = Settings()
