"""K5: sao lưu cơ sở dữ liệu (không cần Docker).

    python scripts/backup_db.py                       # đọc DB_URL/DB_USER/DB_PASSWORD từ backend/.env hoặc biến môi trường
    python scripts/backup_db.py --keep-days 14 --out backups
    python scripts/backup_db.py --restore-check       # thử khôi phục bản mới nhất vào CSDL tạm rồi xóa

- Backend (PostgreSQL): `pg_dump -Fc` ra `backups/ecotrace_<thời_điểm>.dump`, rồi giải nén toàn bộ bằng `pg_restore` để chắc file đọc
  được. Khôi phục: `pg_restore --clean --if-exists -d <tên_csdl> <file>.dump`.
- AI service: nếu dùng SQLite (mặc định `ai-service/data/ai_service.db`) thì chép bằng API backup của SQLite (an toàn
  cả khi service đang chạy); nếu `DATABASE_URL` là PostgreSQL thì dùng `pg_dump` như trên.
- Xóa bản sao lưu cũ hơn `--keep-days` ngày.

Lên lịch hằng ngày: Task Scheduler trên Windows (`schtasks /create /sc daily /st 02:00 /tn EcoTraceBackup
/tr "python D:\\...\\scripts\\backup_db.py"`) hoặc cron trên Linux (`0 2 * * * python3 /.../scripts/backup_db.py`).
Bản sao lưu chứa dữ liệu doanh nghiệp: không commit (thư mục backups/ đã nằm trong .gitignore), nên chép thêm ra nơi khác.
"""
import argparse
import glob
import os
import re
import shutil
import sqlite3
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path
from urllib.parse import unquote, urlparse

ROOT = Path(__file__).resolve().parent.parent


def read_env(path: Path) -> dict[str, str]:
    env = {}
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                env[k.strip()] = v.strip().strip('"').strip("'")
    return env


def find_tool(name: str) -> str:
    """pg_dump/pg_restore trong PATH, hoặc thư mục cài PostgreSQL mặc định trên Windows."""
    found = shutil.which(name)
    if found:
        return found
    candidates = sorted(glob.glob(rf"C:\Program Files\PostgreSQL\*\bin\{name}.exe"), reverse=True)
    if candidates:
        return candidates[0]
    sys.exit(f"Không tìm thấy {name}: cài PostgreSQL client hoặc thêm thư mục bin vào PATH.")


def pg_target(url: str, user: str | None, password: str | None) -> tuple[list[str], dict[str, str], str]:
    """Tham số kết nối cho pg_dump từ URL dạng jdbc:postgresql://host:port/db hoặc postgresql://user:pass@host/db."""
    u = urlparse(url.removeprefix("jdbc:").replace("postgresql+psycopg2://", "postgresql://"))
    db = u.path.lstrip("/").split("?")[0]
    args = ["-h", u.hostname or "localhost", "-p", str(u.port or 5432), "-U", user or unquote(u.username or "postgres")]
    env = {"PGPASSWORD": password if password is not None else unquote(u.password or "")}
    return args, env, db


def dump_postgres(url: str, user: str | None, password: str | None, out: Path, label: str) -> Path:
    args, env, db = pg_target(url, user, password)
    target = out / f"{label}_{datetime.now():%Y%m%d_%H%M%S}.dump"
    run_env = {**os.environ, **env}
    subprocess.run([find_tool("pg_dump"), *args, "-Fc", "--no-owner", "-f", str(target), db], check=True, env=run_env)
    listing = subprocess.run([find_tool("pg_restore"), "--list", str(target)], check=True, capture_output=True,
                             text=True, env=run_env).stdout
    tables = sum(" TABLE DATA " in line for line in listing.splitlines())
    # giải nén toàn bộ ra SQL (bỏ đi) để chắc mọi khối dữ liệu đọc được; không cần quyền gì trên máy chủ
    subprocess.run([find_tool("pg_restore"), "-f", "-", str(target)], check=True,
                   stdout=subprocess.DEVNULL, env=run_env)
    print(f"[ok] {db} -> {target.name} ({target.stat().st_size / 1024:.0f} KB, {tables} bảng)")
    return target


def backup_sqlite(path: Path, out: Path, label: str) -> Path | None:
    if not path.exists():
        print(f"[bỏ qua] không có {path}")
        return None
    target = out / f"{label}_{datetime.now():%Y%m%d_%H%M%S}.sqlite"
    with sqlite3.connect(path.resolve().as_uri() + "?mode=ro", uri=True) as src, sqlite3.connect(target) as dst:
        src.backup(dst)
    with sqlite3.connect(target) as check:
        ok = check.execute("PRAGMA integrity_check").fetchone()[0]
        tables = check.execute("SELECT count(*) FROM sqlite_master WHERE type='table'").fetchone()[0]
    if ok != "ok":
        sys.exit(f"Bản sao {target} hỏng: {ok}")
    print(f"[ok] {path.name} -> {target.name} ({target.stat().st_size / 1024:.0f} KB, {tables} bảng)")
    return target


def prune(out: Path, keep_days: int) -> None:
    cutoff = time.time() - keep_days * 86400
    for f in out.iterdir():
        if (re.fullmatch(r"ecotrace(?:_ai)?_\d{8}_\d{6}\.(?:dump|sqlite)", f.name)
                and f.is_file() and not f.is_symlink() and f.stat().st_mtime < cutoff):
            f.unlink()
            print(f"[xóa] {f.name} (cũ hơn {keep_days} ngày)")


def restore_check(dump: Path, url: str, user: str | None, password: str | None) -> None:
    """Khôi phục thử vào một CSDL tạm để chắc bản sao lưu dùng được, rồi xóa CSDL tạm.

    Cần tài khoản có quyền CREATEDB (PGADMIN_USER/PGADMIN_PASSWORD); tài khoản của ứng dụng thường không có.
    """
    args, env, _ = pg_target(url, user, password)
    run_env = {**os.environ, **env}
    tmp = f"ecotrace_restore_check_{int(time.time())}"
    psql = find_tool("psql")
    created = subprocess.run([psql, *args, "-d", "postgres", "-c", f"CREATE DATABASE {tmp}"], env=run_env,
                             capture_output=True, text=True)
    if created.returncode != 0:
        sys.exit(f"Không tạo được CSDL tạm để khôi phục thử: {created.stderr.strip()}\n"
                 "Đặt PGADMIN_USER/PGADMIN_PASSWORD là tài khoản có quyền CREATEDB.")
    try:
        subprocess.run([find_tool("pg_restore"), *args, "--exit-on-error", "--no-owner", "-d", tmp, str(dump)], check=True,
                       env=run_env, capture_output=True)
        count = subprocess.run([psql, *args, "-d", tmp, "-tAc",
                                "SELECT count(*) FROM information_schema.tables WHERE table_schema='public'"],
                               check=True, env=run_env, capture_output=True, text=True).stdout.strip()
        if int(count) < 1:
            sys.exit("Khôi phục thử không tìm thấy bảng trong schema public.")
        print(f"[ok] khôi phục thử {dump.name}: {count} bảng")
    finally:
        subprocess.run([psql, *args, "-d", "postgres", "-c", f"DROP DATABASE IF EXISTS {tmp}"], env=run_env,
                       capture_output=True, check=True)


def main():
    # console Windows/Task Scheduler thường là cp1252: in tiếng Việt không được thì đừng làm hỏng cả lần sao lưu
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--out", default=str(ROOT / "backups"))
    ap.add_argument("--keep-days", type=int, default=14)
    ap.add_argument("--skip-ai", action="store_true", help="không sao lưu CSDL của AI service")
    ap.add_argument("--require-ai", action="store_true", help="báo lỗi nếu thiếu SQLite")
    ap.add_argument("--restore-check", action="store_true", help="khôi phục thử bản backend vừa tạo vào CSDL tạm")
    args = ap.parse_args()
    if args.keep_days < 1 or (args.skip_ai and args.require_ai):
        ap.error("Kiểm tra số ngày lưu và chế độ AI.")
    os.umask(0o077)

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    benv = {**read_env(ROOT / "backend" / ".env"), **os.environ}
    url = benv.get("DB_URL", "jdbc:postgresql://localhost:5432/ecotrace")
    user, password = benv.get("DB_USER"), benv.get("DB_PASSWORD")
    dump = dump_postgres(url, user, password, out, "ecotrace")
    if args.restore_check:
        restore_check(dump, url, benv.get("PGADMIN_USER", user), benv.get("PGADMIN_PASSWORD", password))

    if not args.skip_ai:
        aenv = {**read_env(ROOT / "ai-service" / ".env"), **os.environ}
        ai_url = aenv.get("DATABASE_URL", "")
        if ai_url.startswith("postgres"):
            dump_postgres(ai_url, None, None, out, "ecotrace_ai")
        else:
            path = Path(ai_url.removeprefix("sqlite:///")) if ai_url else ROOT / "ai-service" / "data" / "ai_service.db"
            if backup_sqlite(path, out, "ecotrace_ai") is None and args.require_ai:
                sys.exit("Thiếu CSDL AI, chưa hoàn tất sao lưu.")
    prune(out, args.keep_days)
    (out / ".success").touch()


if __name__ == "__main__":
    main()
