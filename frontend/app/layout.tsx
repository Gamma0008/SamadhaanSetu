import type { Metadata } from "next";
import Link from "next/link";
import "./globals.css";

export const metadata: Metadata = {
  title: "SamadhaanSetu",
  description: "Citizen -> University -> NGO/CSR marketplace",
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body>
        <header className="border-b border-gray-200 bg-white">
          <div className="mx-auto flex h-14 max-w-6xl items-center justify-between px-4">
            <span className="text-base font-semibold text-gray-900">
              SamadhaanSetu
            </span>
            <nav className="flex gap-5 text-sm text-gray-500">
              <Link href="/marketplace" className="hover:text-gray-900">
                Marketplace
              </Link>
              <Link href="/challenges" className="hover:text-gray-900">
                Challenges
              </Link>
              <Link href="/audit" className="hover:text-gray-900">
                Audit
              </Link>
            </nav>
          </div>
        </header>
        <main className="mx-auto max-w-6xl px-4 py-6">{children}</main>
      </body>
    </html>
  );
}
