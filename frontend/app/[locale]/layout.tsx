import type { Metadata } from "next";
import { NextIntlClientProvider } from "next-intl";
import { getMessages } from "next-intl/server";
import { notFound } from "next/navigation";
import Header from "@/components/Header";

export const metadata: Metadata = {
  title: "SamadhaanSetu",
  description: "Citizen -> University -> NGO/CSR marketplace",
};

const LOCALES = ["en", "hi", "bn"];

export default async function LocaleLayout({
  children,
  params: { locale },
}: {
  children: React.ReactNode;
  params: { locale: string };
}) {
  if (!LOCALES.includes(locale)) notFound();
  const messages = await getMessages();
  return (
    <NextIntlClientProvider locale={locale} messages={messages}>
      <Header />
      <main className="mx-auto max-w-6xl px-4 py-6">{children}</main>
    </NextIntlClientProvider>
  );
}
