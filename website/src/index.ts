const APK_MIME = "application/vnd.android.package-archive";
const TEXT_ENCODER = new TextEncoder();

function timingSafeEqualString(a: string, b: string): boolean {
  const bytesA = TEXT_ENCODER.encode(a);
  const bytesB = TEXT_ENCODER.encode(b);
  if (bytesA.byteLength !== bytesB.byteLength) {
    return false;
  }
  return crypto.subtle.timingSafeEqual(bytesA, bytesB);
}

export default {
  async fetch(request: Request, env: Env, _ctx: ExecutionContext): Promise<Response> {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method Not Allowed", { status: 405 });
    }

    const url = new URL(request.url);
    const pathname = url.pathname;

    // 1. Public APK download endpoints (standardized international naming)
    const publicDirectPath = `/download/${env.PUBLIC_APK_FILENAME}`;
    if (pathname === "/download/latest" || pathname === publicDirectPath) {
      const assetUrl = new URL(`/assets/${env.PUBLIC_APK_FILENAME}`, url.origin);
      const assetRes = await env.ASSETS.fetch(new Request(assetUrl.toString(), request));
      if (!assetRes.ok) {
        console.error(JSON.stringify({ event: "public_apk_missing", status: assetRes.status }));
        return new Response("Release artifact unavailable", { status: 503 });
      }
      const headers = new Headers(assetRes.headers);
      headers.set("Content-Type", APK_MIME);
      headers.set("Content-Disposition", `attachment; filename="${env.PUBLIC_APK_FILENAME}"`);
      headers.set("X-Content-Type-Options", "nosniff");
      headers.set("Cache-Control", "public, max-age=3600");

      console.log(JSON.stringify({ event: "public_apk_download", version: env.APP_VERSION, path: pathname }));
      return new Response(request.method === "HEAD" ? null : assetRes.body, {
        status: 200,
        headers,
      });
    }

    // 2. Public SHA-256 checksums file (public APK only)
    if (pathname === "/download/checksums.txt") {
      return env.ASSETS.fetch(request);
    }

    // 3. Unlisted hidden personal APK download & self-update metadata endpoints (constant-time secret verification)
    if (pathname.startsWith("/dl/personal/")) {
      const rest = pathname.slice("/dl/personal/".length);
      const isMeta = rest.endsWith("/meta");
      const providedKey = isMeta ? rest.slice(0, -"/meta".length) : rest;
      const expectedKey = env.PERSONAL_DOWNLOAD_KEY?.trim();
      if (!providedKey || providedKey.includes("/") || !expectedKey || !timingSafeEqualString(providedKey, expectedKey)) {
        return new Response("Not Found", { status: 404 });
      }

      if (isMeta) {
        const metaJson = await env.CUPOLA_RELEASES.get("personal-meta", "text");
        if (!metaJson) {
          console.error(JSON.stringify({ event: "personal_meta_missing" }));
          return new Response("Not Found", { status: 404 });
        }
        return new Response(request.method === "HEAD" ? null : metaJson, {
          status: 200,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "X-Robots-Tag": "noindex, nofollow, noarchive",
            "Cache-Control": "private, no-store",
            "X-Content-Type-Options": "nosniff",
          },
        });
      }

      const stream = await env.CUPOLA_RELEASES.get("personal-apk", "stream");
      if (!stream) {
        console.error(JSON.stringify({ event: "personal_apk_missing" }));
        return new Response("Not Found", { status: 404 });
      }

      const headers = new Headers({
        "Content-Type": APK_MIME,
        "Content-Disposition": `attachment; filename="${env.PERSONAL_APK_FILENAME}"`,
        "X-Robots-Tag": "noindex, nofollow, noarchive",
        "Cache-Control": "private, no-store",
        "X-Content-Type-Options": "nosniff",
      });

      console.log(JSON.stringify({ event: "personal_apk_download", version: env.APP_VERSION }));
      return new Response(request.method === "HEAD" ? null : stream, {
        status: 200,
        headers,
      });
    }

    // 4. Static showcase site & screenshots
    return env.ASSETS.fetch(request);
  },
} satisfies ExportedHandler<Env>;
