"use client";

import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import LanguageSwitcher from "@/components/LanguageSwitcher";

export default function Header() {
  const t = useTranslations("common");
  const th = useTranslations("home");
  const locale = useLocale();
  return (
    <header className="border-b border-gray-200 bg-white">
      <div className="mx-auto flex h-14 max-w-6xl items-center justify-between px-4">
        <span className="text-base font-semibold text-gray-900">
          {th("title")}
        </span>
        <nav className="flex items-center gap-5 text-sm text-gray-500">
          <Link href={`/${locale}/marketplace`} className="hover:text-gray-900">
            {t("marketplace")}
          </Link>
          <Link href={`/${locale}/challenges`} className="hover:text-gray-900">
            {t("challenges")}
          </Link>
          <Link href={`/${locale}/audit`} className="hover:text-gray-900">
            {t("audit")}
          </Link>
          <Link href={`/${locale}/stats`} className="hover:text-gray-900">
            {t("stats")}
          </Link>
          <LanguageSwitcher />
        </nav>
      </div>
    </header>
  );
}
