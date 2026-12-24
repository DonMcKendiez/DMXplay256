/**
 * DMXplay Branded Auth Reverse-Proxy Worker (Cloudflare Workers)
 * Route: auth.dmxplay.site/*
 *
 * Forwards Firebase Auth popup/action handlers (`/__/auth/*` and `/__/firebase/*`)
 * so Google Sign-In displays `auth.dmxplay.site` instead of `*.firebaseapp.com`.
 *
 * No secrets required. Deploy via Cloudflare Dashboard -> Workers & Pages.
 */

const FIREBASE_AUTH_ORIGIN = "https://gen-lang-client-0963903017.firebaseapp.com";
const BRANDED_HOST = "auth.dmxplay.site";

export default {
  async fetch(request) {
    const incomingUrl = new URL(request.url);

    // Friendly landing page if someone visits https://auth.dmxplay.site/ directly
    if (incomingUrl.pathname === "/" || incomingUrl.pathname === "/health") {
      return new Response(
        JSON.stringify({
          ok: true,
          service: "DMXplay Branded Auth Proxy",
          domain: BRANDED_HOST,
          portal: "https://www.dmxplay.site/"
        }),
        {
          status: 200,
          headers: { "content-type": "application/json; charset=utf-8" }
        }
      );
    }

    // Only proxy Firebase Auth & hosting helper paths
    const allowedPrefix =
      incomingUrl.pathname.startsWith("/__/auth/") ||
      incomingUrl.pathname.startsWith("/__/firebase/");

    if (!allowedPrefix) {
      return Response.redirect("https://www.dmxplay.site/", 302);
    }

    const targetUrl = new URL(incomingUrl.pathname + incomingUrl.search, FIREBASE_AUTH_ORIGIN);
    const headers = new Headers(request.headers);
    headers.set("Host", new URL(FIREBASE_AUTH_ORIGIN).host);
    headers.set("X-Forwarded-Host", BRANDED_HOST);
    headers.set("X-Forwarded-Proto", "https");

    const init = {
      method: request.method,
      headers,
      redirect: "manual"
    };
    if (request.method !== "GET" && request.method !== "HEAD") {
      init.body = request.body;
    }

    const upstream = await fetch(targetUrl.toString(), init);
    const respHeaders = new Headers(upstream.headers);

    // Rewrite redirects back to auth.dmxplay.site when targeting firebaseapp.com
    const location = respHeaders.get("location");
    if (location && location.includes("gen-lang-client-0963903017.firebaseapp.com")) {
      respHeaders.set(
        "location",
        location.replace(/gen-lang-client-0963903017\.firebaseapp\.com/gi, BRANDED_HOST)
      );
    }

    // Strip frame/domain restrictions that conflict with proxied domain
    respHeaders.set("Cache-Control", respHeaders.get("Cache-Control") || "no-store");

    return new Response(upstream.body, {
      status: upstream.status,
      statusText: upstream.statusText,
      headers: respHeaders
    });
  }
};
