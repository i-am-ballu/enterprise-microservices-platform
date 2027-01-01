// Isolated Chrome, DevTools pipe only. Never emit request bodies, headers or page contents.
import { spawn } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { setTimeout as pause } from "node:timers/promises";
import assert from "node:assert/strict";

function position(values, completed) {
  return (
    values.length === 6 &&
    values[0] === "1000.0000" &&
    values[1] === "1000.0000" &&
    values[2] === (completed ? "1000.0000" : "700.0000") &&
    values[3] === (completed ? "0.0000" : "300.0000")
  );
}

if (process.argv[2] === "selftest") {
  const before = [
    "1000.0000",
    "1000.0000",
    "700.0000",
    "300.0000",
    "0.0000",
    "300.0000",
  ];
  assert(position(before, false));
  assert(!position(before, true));
  assert(!position(before.with(2, "Unknown"), false));
  assert(
    position(
      before.with(2, "1000.0000").with(3, "0.0000").with(5, "0.0000"),
      true,
    ),
  );
  process.exit(0);
}

process.umask(0o077);
const { password, owned, completed } = JSON.parse(readFileSync(0, "utf8"));
assert(typeof completed === "boolean" && /^[1-9]\d*$/.test(owned) && password);
const host = "http://127.0.0.1:4218";
const dir = mkdtempSync(join(tmpdir(), "sim718-"));
const chrome = spawn(
  "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
  [
    "--headless=new",
    "--incognito",
    "--no-first-run",
    "--no-default-browser-check",
    "--disable-extensions",
    "--disable-sync",
    "--disable-background-networking",
    "--remote-debugging-pipe",
    "--user-data-dir=" + dir,
    "about:blank",
  ],
  { stdio: ["ignore", "ignore", "ignore", "pipe", "pipe"] },
);
let session,
  id = 0,
  buffer = "",
  failed = false,
  step = "startup";
const pending = new Map();
const paths = [];
const methods = new Map();
chrome.stdio[4].setEncoding("utf8").on("data", (chunk) => {
  buffer += chunk;
  let end;
  while ((end = buffer.indexOf("\0")) >= 0) {
    const frame = buffer.slice(0, end);
    buffer = buffer.slice(end + 1);
    try {
      const m = JSON.parse(frame);
      if (m.id !== undefined) {
        pending.get(m.id)?.(m);
        continue;
      }
      if (!session || session !== m.sessionId) continue;
      if (
        m.method === "Runtime.exceptionThrown" ||
        (m.method === "Runtime.consoleAPICalled" && m.params.type === "error")
      )
        failed = true;
      if (m.method === "Network.requestWillBeSent") {
        const r = m.params.request;
        methods.set(m.params.requestId, r.method);
        if (
          r.url.startsWith("http://127.0.0.1:18080/api/incidents") &&
          r.method !== "OPTIONS" &&
          (r.method !== "GET" ||
            !Object.keys(r.headers).some(
              (k) => k.toLowerCase() === "authorization",
            ))
        )
          failed = true;
      }
      if (m.method === "Network.loadingFailed" && !m.params.canceled)
        failed = true;
      if (m.method === "Network.responseReceived") {
        const { url, status } = m.params.response;
        const u = new URL(url);
        if (
          u.pathname.startsWith("/api/") &&
          methods.get(m.params.requestId) !== "OPTIONS"
        ) {
          if (u.origin !== "http://127.0.0.1:18080" || status !== 200)
            failed = true;
          if (u.pathname.startsWith("/api/incidents")) paths.push(u.pathname);
        }
      }
    } catch {
      failed = true;
    }
  }
});
function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const key = ++id;
    const timeout = setTimeout(() => {
      pending.delete(key);
      reject(Error());
    }, 10000);
    pending.set(key, (m) => {
      clearTimeout(timeout);
      pending.delete(key);
      if (m.error) reject(Error());
      else resolve(m.result);
    });
    chrome.stdio[3].write(
      JSON.stringify({
        id: key,
        method,
        params,
        sessionId: method === "Browser.close" ? undefined : session,
      }) + "\0",
    );
  });
}
async function js(expression) {
  const result = await send("Runtime.evaluate", {
    expression,
    returnByValue: true,
  });
  if (result.exceptionDetails) throw Error();
  return result.result.value;
}
async function wait(expr) {
  for (let i = 0; i < 100 && !failed; i++) {
    if (await js(expr)) return;
    await pause(100);
  }
  throw Error();
}
try {
  const { targetId } = await send("Target.createTarget", {
    url: "about:blank",
  });
  session = (await send("Target.attachToTarget", { targetId, flatten: true }))
    .sessionId;
  await send("Runtime.enable");
  await send("Network.enable");
  await send("Page.navigate", { url: host + "/login" });
  step = "login";
  await wait(
    'location.pathname==="/login"&&!!document.getElementById("username")',
  );
  await js(`(()=>{if(location.origin!==${JSON.stringify(host)}||location.pathname!=="/login")throw Error();
   for(const [key,value] of Object.entries(${JSON.stringify({ username: "sim.owner", password })})){
    const field=document.getElementById(key); field.value=value; field.dispatchEvent(new Event("input",{bubbles:true}));
   } document.querySelector("form").requestSubmit()})()`);
  await wait(
    'location.pathname==="/dashboard"&&!!document.querySelector("main a[href*=incidents]")',
  );
  step = "owned list";
  await js('document.querySelector("main a[href*=incidents]").click()');
  await wait('document.querySelectorAll("main .row").length===1');
  assert(
    await js(
      `document.querySelector("main .row").pathname==="/incidents/${owned}"`,
    ),
  );
  await js('document.querySelector("main .row").click()');
  step = "detail";
  await wait('document.querySelectorAll("main .grid section").length===4');
  const prefix = "/api/incidents/" + owned;
  assert.deepEqual(
    paths.sort(),
    [
      "/api/incidents",
      prefix,
      ...["audit", "discrepancy", "impact", "investigation", "evidence"].map(
        (p) => prefix + "/" + p,
      ),
    ].sort(),
  );
  assert(
    position(
      await js(
        '[...document.querySelectorAll("main .metrics strong")].map(el=>el.innerText.trim())',
      ),
      completed,
    ),
  );
  assert(
    await js(
      'document.querySelector("main h1").innerText.includes("Simulated")',
    ),
  );
  assert(
    await js(
      'document.querySelector("main .grid b").innerText.trim()==="UNKNOWN"',
    ),
  );
  assert(
    await js(
      'document.querySelectorAll("main .grid section:nth-child(3) article").length===5 && document.querySelectorAll("main .event").length===3',
    ),
  );
  assert(
    await js(
      'document.querySelector("main .grid section:nth-child(2)").textContent.includes("INCIDENT_RECORDED")',
    ),
  );
  assert(
    await js(
      completed
        ? '!document.querySelector("main aside")'
        : 'document.querySelector("main aside")?.innerText.includes("200.0000")',
    ),
  );
  step = "responsive detail";
  for (const width of [1440, 768, 390]) {
    await send("Emulation.setDeviceMetricsOverride", {
      width,
      height: 900,
      deviceScaleFactor: 1,
      mobile: width === 390,
    });
    await pause(200);
    assert(
      await js(
        "innerWidth===" +
          width +
          "&&document.documentElement.scrollWidth<=innerWidth",
      ),
    );
  }
  await js('document.querySelector(".logout").click()');
  await wait(
    'location.pathname==="/login"&&!!document.querySelector("#username")',
  );
  assert(!failed);
} catch {
  console.error("STOP isolated browser " + step);
  process.exitCode = 1;
} finally {
  await send("Browser.close").catch(() => {});
  for (let i = 0; i < 100 && chrome.exitCode === null; i++) await pause(100);
  if (chrome.exitCode === 0) rmSync(dir, { recursive: true });
  else process.exitCode = 1;
}
