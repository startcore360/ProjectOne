import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ExamHallTicketPanel } from "./ExamHallTicketPanel";

describe("ExamHallTicketPanel", () => {
  it("shows one hall ticket status per exam, with the reason only when it is held", () => {
    render(
      <ExamHallTicketPanel
        status="ready"
        onRetry={vi.fn()}
        papers={[
          {
            item_key: "1",
            exam_cycle_id: "a",
            exam_name: "Half yearly",
            subject_name: "Maths",
            hall_ticket_status: "HELD",
            hall_ticket_note: "Some fees are overdue.",
          },
          {
            item_key: "2",
            exam_cycle_id: "a",
            exam_name: "Half yearly",
            subject_name: "Science",
            hall_ticket_status: "HELD",
            hall_ticket_note: "Some fees are overdue.",
          },
          {
            item_key: "3",
            exam_cycle_id: "b",
            exam_name: "Annual",
            hall_ticket_status: "RELEASED",
          },
          {
            item_key: "4",
            exam_cycle_id: "c",
            exam_name: "Unit test",
            hall_ticket_status: "NOT_MADE",
          },
          { item_key: "5", exam_cycle_id: "d", exam_name: "Term", hall_ticket_status: "READY" },
        ]}
      />,
    );
    expect(screen.getByText("Hall ticket held")).toBeInTheDocument();
    expect(screen.getAllByText("Some fees are overdue.")).toHaveLength(1);
    expect(screen.getByText("Hall ticket released by the Principal")).toBeInTheDocument();
    expect(screen.getByText("Hall ticket not made yet")).toBeInTheDocument();
    expect(screen.getByText("Hall ticket ready")).toBeInTheDocument();
  });

  it("still lists a paper that has no hall ticket fields", () => {
    render(
      <ExamHallTicketPanel
        status="ready"
        onRetry={vi.fn()}
        papers={[{ exam_name: "Old exam", subject_name: "Maths" }]}
      />,
    );
    expect(screen.getByText("Maths")).toBeInTheDocument();
    expect(screen.queryByText(/^Hall ticket /)).not.toBeInTheDocument();
  });

  it("has an empty state", () => {
    render(<ExamHallTicketPanel status="ready" onRetry={vi.fn()} papers={[]} />);
    expect(screen.getByText("No exams coming up")).toBeInTheDocument();
  });
});
