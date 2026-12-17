"""Run a restore drill on throwaway PostgreSQL and SQLite databases, with no application credentials."""
import os
from pathlib import Path
import secrets
import socket
import sqlite3
import subprocess
import sys
import tempfile
import unittest

from backup_db import find_tool, prune


class BackupTest(unittest.TestCase):
    def test_retention_preserves_unrelated_dumps(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            for name in ["other.dump", "ecotrace_20200101_120000.dump"]:
                (folder / name).touch()
                os.utime(folder / name, (100, 100))
            prune(folder, 14)
            self.assertEqual([p.name for p in folder.iterdir()], ["other.dump"])

    def test_restore(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            data = folder / "pgdata"
            password = secrets.token_hex(22)
            secret = folder / "password"
            secret.write_text(password, encoding="ascii")
            with socket.socket() as sock:
                sock.bind(("127.0.0.1", 0))
                port = str(sock.getsockname()[1])
            env = {k: v for k, v in os.environ.items() if not k.startswith(("PG", "DB_"))}
            env.update(PGPASSWORD=password, DB_PASSWORD=password, DB_USER="drill",
                       PGADMIN_USER="drill", PGADMIN_PASSWORD=password,
                       DB_URL=f"postgresql://127.0.0.1:{port}/postgres",
                       DATABASE_URL="sqlite:///" + (folder / "ai.db").as_posix())
            subprocess.run([find_tool("initdb"), "-D", data, "-U", "drill", "--auth=scram-sha-256",
                            "--pwfile", secret, "--no-locale", "-E", "UTF8"], check=True, env=env)
            ctl = [find_tool("pg_ctl"), "-D", data, "-w"]
            subprocess.run([*ctl, "-l", folder / "server.log", "-o", f"-p {port} -h 127.0.0.1", "start"],
                           env=env, check=True)
            try:
                subprocess.run([find_tool("psql"), "-X", "-h", "127.0.0.1", "-p", port, "-U", "drill",
                                "-d", "postgres", "-c", "CREATE TABLE demo(id int); INSERT INTO demo VALUES (1)"],
                               env=env, check=True)
                with sqlite3.connect(folder / "ai.db") as db:
                    db.executescript("CREATE TABLE demo(id int); INSERT INTO demo VALUES (42)")
                db.close()
                subprocess.run([sys.executable, Path(__file__).with_name("backup_db.py"), "--require-ai",
                                "--restore-check", "--out", tmp], env=env, check=True)
                self.assertTrue((folder / ".success").exists())
                with sqlite3.connect(next(folder.glob("*.sqlite"))) as replica:
                    self.assertEqual(replica.execute("SELECT id FROM demo").fetchone()[0], 42)
                replica.close()
            finally:
                subprocess.run([*ctl, "stop", "-m", "fast"], env=env, check=True)


if __name__ == "__main__":
    unittest.main()
