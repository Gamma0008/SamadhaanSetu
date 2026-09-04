import "@testing-library/jest-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import Search from "@/components/Search";

describe("search", () => {
  beforeEach(() => {
    jest.useFakeTimers();
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it("debounces 300ms and reports lowercase query", async () => {
    const onQuery = jest.fn();
    render(<Search onQuery={onQuery} />);
    const box = screen.getByLabelText("Search problems");
    expect(box.className).toMatch("border-gray-200");
    fireEvent.change(box, { target: { value: "GUM" } });
    fireEvent.change(box, { target: { value: "Gumla" } });
    expect(onQuery).not.toHaveBeenCalled();
    jest.advanceTimersByTime(300);
    await waitFor(() => {
      expect(onQuery).toHaveBeenCalledTimes(1);
      expect(onQuery).toHaveBeenCalledWith("gumla");
    });
  });
});
