"use client";

import { useLocale } from "next-intl";
import { usePathname, useRouter } from "next/navigation";

export default function LanguageSwitcher() {
  const locale = useLocale();
  const router = useRouter();
  const pathname = usePathname();

  function onChange(e: React.ChangeEvent<HTMLSelectElement>) {
    const next = e.target.value;
    try {
      localStorage.setItem("NEXT_LOCALE", next);
    } catch {
      // Private mode: cookie still persists the choice.
    }
    document.cookie = `NEXT_LOCALE=${next}; path=/; max-age=31536000`;
    const rest = pathname.replace(/^\/(en|hi|bn)/, "") || "/";
    router.push(`/${next}${rest}`);
  }

  return (
    <select
      aria-label="Language"
      value={locale}
      onChange={onChange}
      className="border border-gray-200 rounded-md px-2 py-1 text-sm bg-white text-gray-700"
    >
      <option value="en">English</option>
      <option value="hi">हिन्दी</option>
      <option value="bn">বাংলা</option>
    </select>
  );
}
