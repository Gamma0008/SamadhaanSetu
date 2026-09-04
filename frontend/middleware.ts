import createMiddleware from "next-intl/middleware";

export default createMiddleware({
  locales: ["en", "hi", "bn"],
  defaultLocale: "en",
});

export const config = {
  // Catch / (locale redirect) + /en|hi|bn/* + legacy unprefixed
  // paths like /marketplace (redirected to /en/marketplace).
  matcher: ["/", "/(en|hi|bn)/:path*", "/((?!api|_next|_vercel|.*\\..*).*)"],
};
