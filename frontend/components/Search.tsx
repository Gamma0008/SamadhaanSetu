"use client";

import { useEffect, useState } from "react";

interface Props {
  onQuery: (q: string) => void;
  placeholder?: string;
}

export default function Search({ onQuery, placeholder }: Props) {
  const [value, setValue] = useState("");

  useEffect(() => {
    const t = setTimeout(() => onQuery(value.trim().toLowerCase()), 300);
    return () => clearTimeout(t);
  }, [value, onQuery]);

  return (
    <input
      aria-label="Search problems"
      className="w-full border border-gray-200 rounded-md px-3 py-2 text-sm text-gray-900 bg-white placeholder:text-gray-400"
      placeholder={placeholder ?? "Search title or district…"}
      value={value}
      onChange={(e) => setValue(e.target.value)}
    />
  );
}
