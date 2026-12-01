import type { IncomingMessage, ServerResponse } from "node:http";
import { defineConfig, mergeConfig, type Plugin, type ProxyOptions } from "vite";
import baseConfig from "./vite.config";

/**
 * TEMPORARY: a second dev server (port 5274) for sharing the platform console AND every tenant through
 * ONE Cloudflare quick tunnel. Started by ..\dev-host.ps1. The normal dev server (vite.config.ts,
 * port 5273) and production builds never load this file.
 *
 * How one link serves every tenant:
 * - <link>/__tenant           redirects to <link>/?switch=1 - the real landing page's own
 *                             institution selector (InstitutionSelectorModal), already open, picks
 *                             "Platform console" or a tenant subdomain from there. There is no
 *                             separate picker page any more: the app already has one.
 * - <link>/__tenant/<name>    remember <name> ("platform" or a tenant subdomain) in a cookie for
 *                             this browser, clear the old session, and open the sign-in page - this
 *                             is the same URL the landing page's own selector already navigates to
 *                             (see lib/tenantHost.ts's buildTargetLoginUrl, the isTunnelHost case);
 * - every /api and /v1/ws call is forwarded to the local backend presenting
 *   <name>.edu360.local:8080, so the backend picks that realm exactly as it does locally.
 * A newly created tenant works at once (no restart). One browser = one choice at a time; use a
 * private/incognito window for a second tenant at the same time.
 * Delete this file when the tunnel is no longer needed. Never use it in production.
 */
const COOKIE = "edu360_tunnel_host";
const LABEL = /^[a-z0-9-]{1,63}$/;
const defaultLabel = (process.env.TUNNEL_TENANT || "platform").trim().toLowerCase();
if (!LABEL.test(defaultLabel)) {
  throw new Error(`TUNNEL_TENANT must be "platform" or a tenant subdomain, got "${defaultLabel}".`);
}

function chosenLabel(cookieHeader: string | string[] | undefined): string {
  const header = Array.isArray(cookieHeader) ? cookieHeader.join("; ") : cookieHeader ?? "";
  const match = new RegExp(`(?:^|;\\s*)${COOKIE}=([a-z0-9-]{1,63})(?:;|$)`).exec(header);
  return match ? match[1] : defaultLabel;
}

const presentAs: ProxyOptions["configure"] = (proxy) => {
  // The browser sees page and API on one origin, so this is not a cross-origin call. Drop the
  // tunnel Origin so the backend's CORS list (local dev addresses only) need not be widened.
  proxy.on("proxyReq", (proxyReq, req) => {
    proxyReq.setHeader("host", `${chosenLabel(req.headers.cookie)}.edu360.local:8080`);
    proxyReq.removeHeader("origin");
  });
  proxy.on("proxyReqWs", (proxyReq, req) => {
    proxyReq.setHeader("host", `${chosenLabel(req.headers.cookie)}.edu360.local:8080`);
    proxyReq.removeHeader("origin");
  });
};

function page(res: ServerResponse, status: number, body: string, headers: Record<string, string> = {}) {
  res.writeHead(status, { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", ...headers });
  res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>EDU 360 · choose address</title>
<style>body{font:16px/1.5 system-ui,sans-serif;max-width:440px;margin:48px auto;padding:0 16px;color:#1d2a24;background:#f6f7f5}
h1{font-size:22px;margin:0 0 4px}p{color:#5b665f;margin:0 0 20px}a.btn,button{display:block;width:100%;box-sizing:border-box;padding:12px 16px;border-radius:10px;border:1px solid #c9d3cd;background:#fff;color:#1d2a24;font:inherit;text-align:left;text-decoration:none;cursor:pointer}
a.btn{margin-bottom:12px}button{background:#1f5c45;color:#fff;border-color:#1f5c45;text-align:center;margin-top:8px}
input{width:100%;box-sizing:border-box;padding:12px 14px;border-radius:10px;border:1px solid #c9d3cd;font:inherit}
label{display:block;font-weight:600;margin:16px 0 6px}small{color:#5b665f}.now{padding:8px 12px;background:#e7efe9;border-radius:8px;margin-bottom:20px}
@media (prefers-color-scheme:dark){body{background:#151b18;color:#e6ece8}p,small{color:#a6b2ab}a.btn{background:#1f2823;color:#e6ece8;border-color:#34413a}input{background:#1f2823;color:#e6ece8;border-color:#34413a}.now{background:#24302a}}</style>
</head><body>${body}</body></html>`);
}

/**
 * The short "opening ..." screen shown while the browser is handed to the sign-in page. It used to be a bare
 * line of text in the top-left of an empty page. Now it is centred, has a spinner, follows the light/dark
 * setting, respects reduced motion, and offers a "Continue" link (and a timed refresh) so nobody is ever
 * stuck on it, even with scripts blocked.
 */
function opening(res: ServerResponse, what: string, headers: Record<string, string> = {}) {
  res.writeHead(200, { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store", ...headers });
  res.end(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>EDU 360 · opening</title><meta http-equiv="refresh" content="4;url=/login">
<style>html,body{height:100%;margin:0}
body{display:grid;place-items:center;font:16px/1.5 system-ui,sans-serif;color:#1d2a24;background:#f6f7f5}
main{display:grid;justify-items:center;gap:16px;padding:24px;text-align:center}
.ring{width:40px;height:40px;border-radius:50%;border:4px solid #c9d3cd;border-top-color:#1f5c45;animation:spin .9s linear infinite}
h1{font-size:18px;font-weight:600;margin:0}p{margin:0;color:#5b665f;font-size:14px}a{color:#1f5c45;font-weight:600}
@keyframes spin{to{transform:rotate(360deg)}}
@media (prefers-reduced-motion:reduce){.ring{animation:none;border-top-color:#c9d3cd}}
@media (prefers-color-scheme:dark){body{background:#151b18;color:#e6ece8}.ring{border-color:#34413a;border-top-color:#7fc4a3}p{color:#a6b2ab}a{color:#7fc4a3}}</style>
</head><body><main role="status" aria-live="polite"><div class="ring" aria-hidden="true"></div>
<h1>Opening ${what}</h1><p>Taking you to sign in. <a href="/login">Continue now</a></p></main>
<script>try{sessionStorage.clear()}catch(e){}location.replace("/login")</script></body></html>`);
}

/** /__tenant picker and /__tenant/<name> switch. Runs before Vite's own pages. */
const tenantSwitch: Plugin = {
  name: "edu360-tunnel-tenant-switch",
  configureServer(server) {
    server.middlewares.use((req: IncomingMessage, res: ServerResponse, next: () => void) => {
      const url = new URL(req.url ?? "/", "http://tunnel.local");
      if (url.pathname !== "/__tenant" && !url.pathname.startsWith("/__tenant/")) return next();

      const requested = (url.pathname === "/__tenant/go" ? url.searchParams.get("name") ?? "" : url.pathname.slice("/__tenant/".length))
        .trim().toLowerCase();
      // The bare picker page used to be rendered here. The real landing page already has an
      // institution selector (InstitutionSelectorModal) with the same two choices - Platform
      // Console or a tenant subdomain - and ?switch=1 is the existing URL that opens it
      // immediately (see LandingPage.tsx's own isSwitching/selectorOpen state), so send people
      // there instead of a second, cruder picker.
      if (url.pathname === "/__tenant" || url.pathname === "/__tenant/") {
        res.writeHead(302, { Location: "/?switch=1" });
        return res.end();
      }
      if (!LABEL.test(requested)) {
        return page(res, 400, `<h1>That is not a tenant subdomain</h1><p>Use letters, digits and hyphens only, e.g. abc.</p><a class="btn" href="/?switch=1">Back</a>`);
      }
      // Remember the choice for this browser, end any session from the previous address (tokens
      // live in sessionStorage per tab), then go to sign-in.
      return opening(res, requested === "platform" ? "the platform console" : `tenant ${requested}`, {
        "Set-Cookie": `${COOKIE}=${requested}; Path=/; SameSite=Lax; Max-Age=2592000`,
      });
    });
  },
};

export default mergeConfig(baseConfig, defineConfig({
  plugins: [tenantSwitch],
  server: {
    port: 5274,
    strictPort: true,
    allowedHosts: [".trycloudflare.com"],
    proxy: {
      "/api": { target: "http://127.0.0.1:8080", configure: presentAs },
      "/v1/ws": { target: "ws://127.0.0.1:8080", ws: true, configure: presentAs },
    },
  },
}));
