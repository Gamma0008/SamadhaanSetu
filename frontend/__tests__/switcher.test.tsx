import "@testing-library/jest-dom";
import { fireEvent, render, screen } from "@testing-library/react";
import LanguageSwitcher from "@/components/LanguageSwitcher";

const push = jest.fn();

jest.mock("next-intl", () => ({
  useLocale: () => "en",
}));

jest.mock("next/navigation", () => ({
  useRouter: () => ({ push }),
  usePathname: () => "/en/marketplace",
}));

describe("language switcher", () => {
  beforeEach(() => {
    push.mockClear();
  });

  it("renders 3 locale options with English selected", () => {
    render(<LanguageSwitcher />);
    const select = screen.getByLabelText("Language");
    expect(select).toHaveValue("en");
    const options = screen.getAllByRole("option");
    expect(options.map((o) => (o as HTMLOptionElement).value)).toEqual([
      "en",
      "hi",
      "bn",
    ]);
  });

  it("pushes the locale-prefixed path and persists the choice", () => {
    render(<LanguageSwitcher />);
    fireEvent.change(screen.getByLabelText("Language"), {
      target: { value: "hi" },
    });
    expect(push).toHaveBeenCalledWith("/hi/marketplace");
    expect(localStorage.getItem("NEXT_LOCALE")).toBe("hi");
    expect(document.cookie).toContain("NEXT_LOCALE=hi");
  });
});
