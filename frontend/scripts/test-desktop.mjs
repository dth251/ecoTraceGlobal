import { spawn } from "node:child_process";
import { once } from "node:events";
import { createInterface } from "node:readline";

const app = spawn("../desktop/out/Smoke.exe", ["--test"], { windowsHide: true });
try {
  const output = createInterface({ input: app.stdout });
  const [url] = await once(output, "line");
  if (!/^http:\/\/127\.0\.0\.1:\d+\/offline\.html$/.test(url)) throw Error("Invalid loopback address");
  process.env.ECO_OFFLINE_URL = url;
  await import("./test-scope2.mjs");
} finally {
  app.stdin.end("\n");
}
