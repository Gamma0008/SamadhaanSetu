import "@testing-library/jest-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import BoardPage from "@/app/[locale]/collab/[id]/page";
import * as api from "@/lib/api";

jest.mock("@/lib/api", () => ({
  mockLogin: jest.fn(),
  getBoard: jest.fn(),
  getUsers: jest.fn(),
  createBoardTask: jest.fn(),
  moveBoardTask: jest.fn(),
}));

jest.mock("@/components/LoginSwitcher", () => ({
  __esModule: true,
  default: ({ onLogin }: { onLogin: (s: object) => void }) => (
    <button
      type="button"
      aria-label="Login as"
      onClick={() =>
        onLogin({ token: "tok", userId: "prof-01", role: "prof" })
      }
    >
      login
    </button>
  ),
  loadSession: () => null,
}));

jest.mock("next-intl", () => {
  const en = require("../messages/en.json");
  const get = (obj: Record<string, unknown>, path: string): string => {
    let cur: unknown = obj;
    for (const p of path.split(".")) {
      if (typeof cur !== "object" || cur === null) return path;
      cur = (cur as Record<string, unknown>)[p];
    }
    return typeof cur === "string" ? cur : path;
  };
  return {
    useTranslations:
      (ns: string) =>
      (key: string): string =>
        get(en[ns] as Record<string, unknown>, key),
    useLocale: () => "en",
  };
});

const TASKS = [
  {
    task_id: "t1",
    challenge_id: "c1",
    title: "Survey the site",
    status: "todo",
    assignee: "student-01",
    created_by: "prof-01",
    created_at: "2026-09-04T00:00:00+00:00",
  },
  {
    task_id: "t2",
    challenge_id: "c1",
    title: "Upload proof",
    status: "done",
    assignee: null,
    created_by: "prof-01",
    created_at: "2026-09-04T00:00:00+00:00",
  },
];

describe("collab board", () => {
  beforeEach(() => {
    (api.getBoard as jest.Mock).mockResolvedValue({
      challenge_id: "c1",
      role: "prof",
      tasks: TASKS,
    });
    (api.getUsers as jest.Mock).mockResolvedValue([
      { id: "student-01", role: "student", district: "Bokaro" },
    ]);
  });

  afterEach(() => {
    jest.clearAllMocks();
  });

  it("renders 3 columns with tasks after login", async () => {
    render(<BoardPage params={{ id: "c1" }} />);
    fireEvent.click(screen.getByLabelText("Login as"));
    expect(await screen.findByTestId("column-todo")).toBeInTheDocument();
    expect(screen.getByTestId("column-doing")).toBeInTheDocument();
    expect(screen.getByTestId("column-done")).toBeInTheDocument();
    const cards = await screen.findAllByTestId("task-card");
    expect(cards).toHaveLength(2);
    expect(api.getBoard).toHaveBeenCalledWith("c1", "tok");
  });

  it("prof sees the create form", async () => {
    render(<BoardPage params={{ id: "c1" }} />);
    fireEvent.click(screen.getByLabelText("Login as"));
    await screen.findByTestId("column-todo");
    fireEvent.click(screen.getByText("+ Add Block"));
    expect(await screen.findByPlaceholderText("Task title")).toBeInTheDocument();
  });

  it("add block creates with milestone_n", async () => {
    (api.createBoardTask as jest.Mock).mockResolvedValue({ task_id: "t9" });
    render(<BoardPage params={{ id: "c1" }} />);
    fireEvent.click(screen.getByLabelText("Login as"));
    await screen.findByTestId("column-todo");
    fireEvent.click(screen.getByText("+ Add Block"));
    fireEvent.change(await screen.findByPlaceholderText("Task title"), {
      target: { value: "Survey dust M1" },
    });
    fireEvent.change(screen.getByLabelText("Milestone"), {
      target: { value: "1" },
    });
    fireEvent.click(screen.getByText("Create"));
    await waitFor(() =>
      expect(api.createBoardTask).toHaveBeenCalledWith("c1", "tok", {
        title: "Survey dust M1",
        assignee: undefined,
        milestone_n: 1,
      }),
    );
  });

  it("csr sees view-only without the create form", async () => {
    (api.getBoard as jest.Mock).mockResolvedValue({
      challenge_id: "c1",
      role: "csr",
      tasks: TASKS,
    });
    render(<BoardPage params={{ id: "c1" }} />);
    fireEvent.click(screen.getByLabelText("Login as"));
    expect(await screen.findByText("· View only")).toBeInTheDocument();
    expect(screen.queryByPlaceholderText("Task title")).not.toBeInTheDocument();
  });
});
