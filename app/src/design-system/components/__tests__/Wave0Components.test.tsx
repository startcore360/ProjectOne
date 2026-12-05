import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import {
  Badge,
  Breadcrumb,
  Drawer,
  EmptyState,
  FileInput,
  FormField,
  FormModal,
  Kpi,
  MetricCard,
  PageHeader,
  RadioGroup,
  Spinner,
  Status,
  StatusBadge,
  Switch,
  Tooltip,
} from "..";
import { Badge as LegacyBadge } from "../../../components/ui/Badge";
import { Spinner as LegacySpinner } from "../../../components/ui/Spinner";
import { EmptyState as LegacyEmptyState } from "../../../components/feedback/EmptyState";
import { ErrorState as LegacyErrorState } from "../../../components/feedback/ErrorState";
import { PageHeader as LegacyPageHeader } from "../../../components/layout/PageHeader";
import { ErrorState } from "../ErrorState";

describe("single source for shared primitives", () => {
  it("legacy paths re-export the design-system components (same identity)", () => {
    expect(LegacyBadge).toBe(Badge);
    expect(LegacySpinner).toBe(Spinner);
    expect(LegacyEmptyState).toBe(EmptyState);
    expect(LegacyErrorState).toBe(ErrorState);
    expect(LegacyPageHeader).toBe(PageHeader);
    expect(Kpi).toBe(MetricCard);
    expect(Status).toBe(StatusBadge);
  });
});

describe("Drawer", () => {
  it("renders a labelled dialog, closes on Escape and on the close button", () => {
    const onClose = vi.fn();
    render(
      <Drawer isOpen onClose={onClose} title="Student details" description="Read-only summary." footer={<button>Done</button>}>
        <p>Body</p>
      </Drawer>,
    );
    const dialog = screen.getByRole("dialog", { name: "Student details" });
    expect(dialog).toHaveAccessibleDescription("Read-only summary.");
    expect(dialog).toHaveClass("eds-drawer--right");
    fireEvent.keyDown(document, { key: "Escape" });
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it("renders nothing when closed", () => {
    render(<Drawer isOpen={false} onClose={vi.fn()} title="Hidden"><p>Body</p></Drawer>);
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });
});

describe("Breadcrumb", () => {
  it("links earlier levels and marks the last as the current page", () => {
    render(
      <MemoryRouter>
        <Breadcrumb items={[{ label: "Admin", to: "/admin" }, { label: "Staff", to: "/admin/staff" }, { label: "Asha" }]} />
      </MemoryRouter>,
    );
    expect(screen.getByRole("navigation", { name: "Breadcrumb" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Admin" })).toHaveAttribute("href", "/admin");
    expect(screen.getByText("Asha")).toHaveAttribute("aria-current", "page");
    expect(screen.queryByRole("link", { name: "Asha" })).not.toBeInTheDocument();
  });
});

describe("Tooltip", () => {
  it("shows on focus, describes the trigger, and hides on Escape", () => {
    render(<Tooltip content="Locked for this term"><button>Edit</button></Tooltip>);
    const trigger = screen.getByRole("button", { name: "Edit" });
    fireEvent.focus(trigger);
    expect(screen.getByRole("tooltip")).toHaveTextContent("Locked for this term");
    expect(trigger).toHaveAccessibleDescription("Locked for this term");
    fireEvent.keyDown(document, { key: "Escape" });
    expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
  });

  it("waits for the hover delay", () => {
    vi.useFakeTimers();
    try {
      render(<Tooltip content="Hint" delay={200}><button>Info</button></Tooltip>);
      fireEvent.mouseEnter(screen.getByRole("button", { name: "Info" }).parentElement!);
      expect(screen.queryByRole("tooltip")).not.toBeInTheDocument();
      act(() => { vi.advanceTimersByTime(200); });
      expect(screen.getByRole("tooltip")).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });
});

describe("RadioGroup", () => {
  it("selects an option and shows the error state", () => {
    const onChange = vi.fn();
    render(
      <RadioGroup
        name="mode"
        label="Attendance mode"
        value="DAILY"
        onChange={onChange}
        error="Pick one"
        options={[{ value: "DAILY", label: "Daily" }, { value: "PERIOD", label: "Per period" }, { value: "OFF", label: "Off", disabled: true }]}
      />,
    );
    const group = screen.getByRole("radiogroup", { name: /Attendance mode/ });
    expect(group).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByRole("radio", { name: "Daily" })).toBeChecked();
    expect(screen.getByRole("radio", { name: "Off" })).toBeDisabled();
    fireEvent.click(screen.getByRole("radio", { name: "Per period" }));
    expect(onChange).toHaveBeenCalledWith("PERIOD");
    expect(screen.getByRole("alert")).toHaveTextContent("Pick one");
  });
});

describe("Switch", () => {
  it("toggles, and blocks clicks while busy", () => {
    const onChange = vi.fn();
    const { rerender } = render(<Switch id="sms" label="Send SMS" checked={false} onChange={onChange} />);
    const control = screen.getByRole("switch", { name: "Send SMS" });
    expect(control).toHaveAttribute("aria-checked", "false");
    fireEvent.click(control);
    expect(onChange).toHaveBeenCalledWith(true);
    rerender(<Switch id="sms" label="Send SMS" checked onChange={onChange} busy />);
    expect(screen.getByRole("switch", { name: "Send SMS" })).toBeDisabled();
    expect(screen.getByRole("switch", { name: "Send SMS" })).toHaveAttribute("aria-busy", "true");
  });
});

describe("FormField", () => {
  it("wires label, hint and error to a custom control", () => {
    render(
      <FormField id="code" label="Code" hint="Two letters" error="Required" required>
        {(control) => <input {...control} />}
      </FormField>,
    );
    const input = screen.getByLabelText(/Code/);
    expect(input).toHaveAttribute("aria-invalid", "true");
    expect(input).toHaveAccessibleDescription(/Required/);
    expect(input).toHaveAccessibleDescription(/Two letters/);
    expect(input).toBeRequired();
  });
});

describe("FileInput", () => {
  it("passes chosen files and rejects files over the size limit", () => {
    const onChange = vi.fn();
    render(<FileInput id="doc" label="Upload document" onChange={onChange} maxSizeBytes={1024} />);
    const input = screen.getByLabelText(/Upload document/) as HTMLInputElement;

    const small = new File(["a"], "ok.pdf", { type: "application/pdf" });
    fireEvent.change(input, { target: { files: [small] } });
    expect(onChange).toHaveBeenLastCalledWith([small]);
    expect(screen.getByText("ok.pdf")).toBeInTheDocument();

    const big = new File([new Uint8Array(2048)], "big.pdf", { type: "application/pdf" });
    fireEvent.change(input, { target: { files: [big] } });
    expect(onChange).toHaveBeenLastCalledWith([]);
    expect(screen.getByRole("alert")).toHaveTextContent("big.pdf is larger than 1 KB.");
  });
});

describe("FormModal", () => {
  it("submits through the footer button, shows busy while saving, and keeps the dialog open on error", async () => {
    let finish: () => void = () => {};
    const onSubmit = vi.fn(() => new Promise<void>((resolve) => { finish = resolve; }));
    const onClose = vi.fn();
    const { rerender } = render(
      <FormModal isOpen onClose={onClose} title="Add department" description="Saved for this institution." onSubmit={onSubmit}>
        <input aria-label="Name" />
      </FormModal>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(screen.getByRole("button", { name: "Save" })).toHaveAttribute("aria-busy", "true"));
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).not.toHaveBeenCalled();
    await act(async () => { finish(); });
    await waitFor(() => expect(screen.getByRole("button", { name: "Save" })).not.toHaveAttribute("aria-busy"));

    rerender(
      <FormModal isOpen onClose={onClose} title="Add department" description="Saved for this institution." onSubmit={onSubmit} error="Code already used.">
        <input aria-label="Name" />
      </FormModal>,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("Code already used.");
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});
