"use client";

import { useTranslations } from "next-intl";
import { mockLogin } from "@/lib/api";

const MOCK_USERS = [
  { id: "prof-01", role: "prof" },
  { id: "student-01", role: "student" },
  { id: "csr-01", role: "csr" },
  { id: "citizen-01", role: "citizen" },
];

export function loadSession(): { token: string; userId: string; role: string } | null {
  try {
    const raw = localStorage.getItem("collab_session");
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export default function LoginSwitcher({
  onLogin,
}: {
  onLogin: (s: { token: string; userId: string; role: string }) => void;
}) {
  const tc = useTranslations("collab");

  async function loginAs(userId: string, role: string) {
    const res = await mockLogin(userId, role);
    const session = { token: res.token, userId: res.user_id, role: res.role };
    try {
      localStorage.setItem("collab_session", JSON.stringify(session));
    } catch {
      // Private mode: session lasts for the tab.
    }
    onLogin(session);
  }

  return (
    <label className="flex items-center gap-2 text-sm text-gray-500">
      {tc("loginAs")}
      <select
        aria-label="Login as"
        className="border border-gray-200 rounded-md px-2 py-1 text-sm bg-white text-gray-700"
        defaultValue=""
        onChange={(e) => {
          const found = MOCK_USERS.find((u) => u.id === e.target.value);
          if (found) loginAs(found.id, found.role);
        }}
      >
        <option value="" disabled>
          —
        </option>
        {MOCK_USERS.map((u) => (
          <option key={u.id} value={u.id}>
            {u.id} ({u.role})
          </option>
        ))}
      </select>
    </label>
  );
}
