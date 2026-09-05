"use client";

// Fully client-side (token from localStorage, dnd-kit drag): never prerender.
export const dynamic = "force-dynamic";

import { DndContext, useDraggable, useDroppable, type DragEndEvent } from "@dnd-kit/core";
import { useLocale, useTranslations } from "next-intl";
import { useCallback, useEffect, useRef, useState } from "react";
import LoginSwitcher, { loadSession } from "@/components/LoginSwitcher";
import {
  API,
  createBoardTask,
  getBoard,
  getUsers,
  moveBoardTask,
  type BoardTask,
  type CollabUser,
} from "@/lib/api";

const COLUMNS = [
  { key: "todo", labelKey: "todo" },
  { key: "doing", labelKey: "doing" },
  { key: "done", labelKey: "done" },
] as const;

type Session = { token: string; userId: string; role: string };

function Card({ task, mine }: { task: BoardTask; mine: boolean }) {
  const { attributes, listeners, setNodeRef, transform } = useDraggable({
    id: task.task_id,
  });
  return (
    <div
      ref={setNodeRef}
      {...attributes}
      {...listeners}
      data-testid="task-card"
      className={`border rounded-md p-3 bg-white text-sm text-gray-900 ${
        mine ? "border-gray-900" : "border-gray-200"
      }`}
      style={
        transform
          ? { transform: `translate(${transform.x}px, ${transform.y}px)` }
          : undefined
      }
    >
      <div className="font-medium">{task.title}</div>
      <div className="mt-1 flex items-center gap-2">
        {task.milestone_n != null && (
          <span className="text-xs border border-gray-200 px-1 rounded text-gray-700">
            M{task.milestone_n}
          </span>
        )}
        <span className="text-xs text-gray-500">
          {task.assignee ?? "unassigned"} · {task.created_by ?? ""}
        </span>
      </div>
    </div>
  );
}

function Column({
  id,
  title,
  tasks,
  session,
}: {
  id: string;
  title: string;
  tasks: BoardTask[];
  session: Session;
}) {
  const { setNodeRef, isOver } = useDroppable({ id });
  return (
    <div
      className={`border rounded-md bg-white ${isOver ? "border-gray-900" : "border-gray-200"}`}
    >
      <div className="border-b border-gray-200 bg-gray-50 px-3 py-2 text-sm font-semibold text-gray-900 flex justify-between">
        <span>{title}</span>
        <span className="text-xs bg-white border border-gray-200 px-1.5 rounded text-gray-700">
          {tasks.length}
        </span>
      </div>
      <div ref={setNodeRef} data-testid={`column-${id}`} className="p-2 space-y-2 min-h-[80px]">
        {tasks.map((t) => (
          <Card key={t.task_id} task={t} mine={t.assignee === session.userId} />
        ))}
      </div>
    </div>
  );
}

export default function BoardPage({ params }: { params: { id: string } }) {
  const tc = useTranslations("collab");
  const locale = useLocale();
  const [session, setSession] = useState<Session | null>(null);
  const [tasks, setTasks] = useState<BoardTask[]>([]);
  const [users, setUsers] = useState<CollabUser[]>([]);
  const [role, setRole] = useState<string>("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [title, setTitle] = useState("");
  const [assignee, setAssignee] = useState("");
  const [milestoneN, setMilestoneN] = useState("");
  const [showAdd, setShowAdd] = useState(false);

  const load = useCallback(
    async (s: Session) => {
      setLoading(true);
      setError(null);
      try {
        const board = await getBoard(params.id, s.token);
        setTasks(board.tasks);
        setRole(board.role);
        try {
          setUsers(await getUsers(s.token));
        } catch {
          setUsers([]);
        }
      } catch (e) {
        setError(e instanceof Error ? e.message : tc("forbidden"));
      } finally {
        setLoading(false);
      }
    },
    [params.id, tc],
  );

  useEffect(() => {
    const saved = loadSession();
    if (saved) {
      setSession(saved);
      load(saved);
    }
  }, [load]);

  const loadRef = useRef(load);
  loadRef.current = load;

  useEffect(() => {
    let ws: WebSocket | null = null;
    try {
      const base = API ?? "http://localhost:8000";
      ws = new WebSocket(
        `${base.replace(/^http/, "ws")}/ws?channel=collab:${params.id}`,
      );
    } catch {
      return;
    }
    ws.onmessage = () => {
      const s = loadSession();
      if (s) loadRef.current(s);
    };
    return () => {
      try {
        ws?.close();
      } catch {
        // Already closed: ignore.
      }
    };
  }, [params.id]);

  async function onDragEnd(ev: DragEndEvent) {
    if (!session || !ev.over) return;
    const task = tasks.find((t) => t.task_id === ev.active.id);
    const next = String(ev.over.id);
    if (!task || task.status === next) return;
    const inTarget = tasks.filter((t) => t.status === next);
    const position =
      Math.max(0, ...inTarget.map((t) => t.position ?? 0)) + 1000;
    setTasks((ts) =>
      ts.map((t) =>
        t.task_id === task.task_id ? { ...t, status: next, position } : t,
      ),
    );
    try {
      await moveBoardTask(task.task_id, session.token, next, position);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Move failed");
      load(session);
    }
  }

  async function create() {
    if (!session || !title.trim()) return;
    const n = milestoneN ? Number(milestoneN) : undefined;
    try {
      await createBoardTask(params.id, session.token, {
        title: title.trim(),
        assignee: assignee.trim() || undefined,
        milestone_n: n && [1, 2, 3].includes(n) ? n : undefined,
      });
      setTitle("");
      setAssignee("");
      setMilestoneN("");
      setShowAdd(false);
      load(session);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Create failed");
    }
  }

  const canEdit = role === "prof" || role === "student";

  return (
    <div>
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold text-gray-900">
          {tc("board")} · {params.id.slice(0, 8)}
        </h1>
        <LoginSwitcher
          onLogin={(s) => {
            setSession(s);
            load(s);
          }}
        />
      </div>
      <p className="mt-1 text-sm text-gray-500">
        {role ? <span>{role}</span> : null}
        {role === "csr" ? <span>· {tc("viewOnly")}</span> : null}
        {role === "csr" ? (
          <span className="ml-2 rounded-md bg-gray-900 px-3 py-1 text-xs text-white">
            {tc("claimCta")}
          </span>
        ) : null}
      </p>

      {error && <p className="mt-4 text-sm text-gray-500">{error}</p>}
      {loading && <p className="mt-4 text-sm text-gray-500">…</p>}

      {session && canEdit && (
        <div className="mt-4">
          <button
            type="button"
            onClick={() => setShowAdd(true)}
            className="bg-[#111827] text-white px-3 py-1.5 rounded-md text-sm"
          >
            + Add Block
          </button>
        </div>
      )}

      {showAdd && (
        <div className="mt-4 border border-gray-200 rounded-md bg-white p-4 space-y-2">
          <input
            aria-label={tc("taskTitle")}
            className="w-full border border-gray-200 rounded-md px-3 py-2 text-sm bg-white"
            placeholder={tc("taskTitle")}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
          <div className="flex gap-2">
            <select
              aria-label={tc("assignee")}
              className="w-full border border-gray-200 rounded-md px-3 py-2 text-sm bg-white text-gray-700"
              value={assignee}
              onChange={(e) => setAssignee(e.target.value)}
            >
              <option value="">{tc("assignee")}</option>
              {users.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.id} ({u.role})
                </option>
              ))}
            </select>
            <select
              aria-label="Milestone"
              className="border border-gray-200 rounded-md px-2 py-2 text-sm bg-white text-gray-700"
              value={milestoneN}
              onChange={(e) => setMilestoneN(e.target.value)}
            >
              <option value="">M–</option>
              <option value="1">M1</option>
              <option value="2">M2</option>
              <option value="3">M3</option>
            </select>
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={create}
              className="rounded-md bg-gray-900 px-4 py-2 text-sm text-white"
            >
              {tc("create")}
            </button>
            <button
              type="button"
              onClick={() => setShowAdd(false)}
              className="rounded-md border border-gray-200 bg-white px-4 py-2 text-sm text-gray-700"
            >
              ✕
            </button>
          </div>
        </div>
      )}

      {session && (
        <DndContext onDragEnd={onDragEnd}>
          <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-3">
            {COLUMNS.map((c) => (
              <Column
                key={c.key}
                id={c.key}
                title={tc(c.labelKey)}
                tasks={tasks.filter((t) => t.status === c.key)}
                session={session}
              />
            ))}
          </div>
        </DndContext>
      )}
      {!session && !loading && (
        <p className="mt-6 text-sm text-gray-500">{tc("loginAs")} ↑</p>
      )}
      {session && !loading && tasks.length === 0 && !error && (
        <p className="mt-4 text-sm text-gray-500">{tc("noTasks")}</p>
      )}
      <p className="mt-4 text-sm text-gray-500">
        <a
          className="underline"
          href={`/${locale}/marketplace/${params.id}`}
        >
          ← {params.id.slice(0, 8)}
        </a>
      </p>
    </div>
  );
}
