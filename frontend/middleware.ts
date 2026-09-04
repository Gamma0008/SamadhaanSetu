import createMiddleware from "next-intl/middleware";

export default createMiddleware({
  locales: ["en", "hi", "bn"],
  defaultLocale: "en",
});

export const config = {
  matcher: ["/", "/(en|hi|bn)/:path*"],
};
